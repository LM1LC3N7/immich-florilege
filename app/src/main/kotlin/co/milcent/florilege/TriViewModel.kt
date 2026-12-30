package co.milcent.florilege

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.FaceReader
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.faces.ModelFaceReader
import co.milcent.florilege.immich.Cleaning
import co.milcent.florilege.immich.Clutter
import co.milcent.florilege.immich.Connection
import co.milcent.florilege.immich.ConnectionProblem
import co.milcent.florilege.immich.Film
import co.milcent.florilege.immich.ImmichApi
import co.milcent.florilege.immich.ImmichException
import co.milcent.florilege.immich.Order
import co.milcent.florilege.immich.Pace
import co.milcent.florilege.immich.Selection
import co.milcent.florilege.immich.Server
import co.milcent.florilege.immich.SharedAlbum
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.YearMonth

class TriViewModel(
    application: Application,
    private val connections: Connections,
    private val faces: () -> FaceReader,
    private val gallery: Gallery = PhoneGallery(application),
    private val access: Access = PhoneAccessRights(application),
    private val away: Away = PhoneAway(application),
    private val charging: Charging = PhoneCharging(application),
) : AndroidViewModel(application) {
    /** The one Android calls. */
    constructor(application: Application) : this(application, ConnectionStore(application), ::ModelFaceReader)

    /** One write at a time, away from the screen, and not cut short when the app closes. */
    private val writer = CoroutineScope(Dispatchers.IO.limitedParallelism(1))
    private val journal = Journal()
    private val options = application.getSharedPreferences("options", Context.MODE_PRIVATE)
    private val sums = SortedSums(File(application.filesDir, "sorted-sums.txt"))
    private val library = Library(options, gallery, sums)
    private val visits = Visits(options)

    private val mutableState = MutableStateFlow(emptyState())
    val state: StateFlow<UiState> = mutableState.asStateFlow()

    private val waiting = WaitingScenes(application, mutableState, options, writer, journal)
    private val answers =
        Answers(application, writer, journal) { isWritten ->
            if (state.value.notSaved == isWritten) mutableState.update { it.copy(notSaved = !isWritten) }
        }

    /** Photos that the cleaning looked at and left. */
    private val cleared by lazy {
        Clutter.entries.associateWith { PhotoLog(File(application.filesDir, "cleared-${it.name.lowercase()}.log")) }
    }

    /** Not when Android started the app by itself, to get the next visit ready. */
    private val visible = MutableStateFlow(!charging.isOn.value)
    private var leftAt: Long? = null

    /** What can be taken back, the last one at the end. */
    private val doneSeries = ArrayDeque<List<Advice>>()

    /** The last one, for the person who closed the app a little early. */
    private val lastDone = WaitingStore(application, installedAt(application), "last-done")
    private var isLastRead = false
    private var seriesInARow = 0

    private val asking = Asking(viewModelScope, mutableState, gallery, access, library)
    private val updates = Updates(application, viewModelScope, mutableState, options, access, asking, journal)
    private val albums = Albums(viewModelScope, mutableState, options, library, journal)
    private val phone =
        PhoneMoves(
            viewModelScope,
            mutableState,
            options,
            gallery,
            library,
            answers,
            asking,
            journal,
            awake = { visible.first { it } },
            refresh = ::refresh,
        )
    private val backup: Backup = Backup(viewModelScope, mutableState, options, answers, journal, ::refresh)
    private val family = FamilyScores(viewModelScope, mutableState, options, library, journal)
    private val sending =
        Sending(
            viewModelScope,
            mutableState,
            library,
            answers,
            phone,
            journal,
            awake = { visible.first { it } },
            refresh = ::refresh,
            onSignedOut = ::signedOut,
            onRefused = ::refused,
            onSent = { backup.save() },
        )
    private val signIn =
        SignIn(
            viewModelScope,
            mutableState,
            options,
            connections,
            access,
            asking,
            journal,
            underWay = { listOfNotNull(analysis.job, home.job, sending.job) },
            onDone = { connection, isOther ->
                if (isOther) forget()
                if (library.isLocal) leavePhone()
                start(connection)
            },
            onFailure = ::resume,
        )

    var pictures: Pictures? = null
        private set

    private val tidying =
        Tidying(
            viewModelScope,
            awake = { visible.first { it } },
            isTaken = ::isTaken,
            cleared = { cleared.getValue(it) },
        ) {
            journal.log("Cleaning stopped", it)
            if (it is ImmichException && it.status == 401) signedOut()
        }

    private val ahead: Ahead =
        Ahead(
            viewModelScope,
            state,
            charging,
            visible,
            cleaning = { if (state.value.trash && !library.isLocal) cleaning() else null },
            ::isTaken,
            cleared = { cleared.getValue(it) },
            analyse = {
                val now = state.value
                if (now.connectionLost || (now.finished && analysis.isOld)) {
                    mutableState.update { it.copy(finished = false, connectionLost = false) }
                    analysis.start()
                }
            },
            postpone = { charging.plan(needsNetwork = !library.isLocal, isLater = true) },
            onEnd = {
                val prepared = Prepared(System.currentTimeMillis(), state.value.waiting.size)
                options.edit {
                    putLong(Stored.PREPARED_AT, prepared.at)
                    putInt(Stored.PREPARED, prepared.series)
                }
                mutableState.update { it.copy(prepared = prepared) }
            },
            journal,
        )

    /**
     * Spares the battery: nothing is done out of sight after the first series, nor long before it is needed, unless the
     * phone charges.
     */
    private val pace =
        object : Pace {
            override suspend fun awake() {
                do {
                    combine(visible, away.isOn, ahead.isSearching) { isVisible, goesOn, isAhead ->
                        isVisible || goesOn || isAhead
                    }.first { it }
                } while (!visible.value && ahead.isSearching.value && !ahead.rest())
                // One thing at a time: the cleaning needs the memory and the network.
                // Left open behind, it waits for the person.
                combine(tidying.state, ahead.isSearching) { tidy, isAhead -> tidy == null || isAhead }.first { it }
            }

            override suspend fun hungry() {
                combine(state, ahead.isSearching) { state, isAhead ->
                    state.waiting.size < state.seriesSize * if (isAhead) Ahead.PAGES else 2
                }.first { it }
            }
        }

    private val memories =
        Memories(viewModelScope, mutableState, options, isOut = {
            isWaiting(it) || answers.isSpare(it)
        }) { journal.log("No memory", it) }
    private val home =
        HomeFacts(
            viewModelScope,
            mutableState,
            options,
            library,
            answers,
            journal,
            memories,
            backup,
            family,
            awake = { visible.first { it } },
            ::refresh,
        )
    private val analysis =
        Analysis(
            application,
            viewModelScope,
            writer,
            mutableState,
            options,
            library,
            answers,
            waiting,
            journal,
            pace,
            faces,
            pictures = { pictures },
            refresh = ::refresh,
            onSignedOut = {
                sending.cancel()
                signedOut()
            },
            onAlbumGone = {
                viewModelScope.launch {
                    select(null)
                    mutableState.update { it.copy(albumGone = true) }
                }
            },
        )

    init {
        updates.follow()
        viewModelScope.launch {
            tidying.state.collect { tidy ->
                mutableState.update { it.copy(tidy = tidy) }
                tidy?.month?.takeIf { tidy.isOver }?.let(::monthOver)
            }
        }
        memories.follow()
        viewModelScope.launch { away.isOn.collect { on -> mutableState.update { it.copy(goesOn = on) } } }
        viewModelScope.launch { searchAway() }
        if (visible.value) updates.check()
        val connection = connections.load()
        if (connection != null) {
            start(connection)
        } else if (library.isLocal) {
            startPhone()
        } else if (connections.address != null) {
            mutableState.update { it.copy(problem = expired()).at(connections.address) }
        }
        // Once it is known whose photos these are.
        ahead.follow()
    }

    /**
     * The first series of all takes minutes in a large library: nobody has to stay in front of the phone. The next ones get
     * ready while the person sorts, so this never comes again.
     */
    private suspend fun searchAway() {
        var isOn = false
        combine(state, visible) { state, isVisible -> isFirstSearch(state) to isVisible }
            .distinctUntilChanged()
            .collect { (isFirst, isVisible) ->
                if (isFirst) {
                    isOn = true
                    // Android only lets it start while the app is on screen.
                    if (isVisible) away.start()
                } else if (isOn) {
                    isOn = false
                    val now = state.value
                    val isDone = now.signedIn && now.selection == null && (now.finished || now.waiting.isNotEmpty())
                    if (isDone) options.edit { putBoolean(Stored.SEARCHED, true) }
                    // Even when the app is closed right now: nothing else would stop it, and the next work would wait for that.
                    withContext(NonCancellable) {
                        // On disk before Android puts the app to sleep.
                        written()
                        away.stop(tell = isDone && now.waiting.isNotEmpty() && !isVisible)
                    }
                }
            }
    }

    private fun isFirstSearch(state: UiState) =
        state.signedIn && state.answered == 0 && state.selection == null && !state.finished &&
            state.waiting.size < state.seriesSize && (!state.isLocal || state.phone.canRead) &&
            !options.getBoolean(Stored.SEARCHED, false)

    private fun expired() = if (connections.isExpired) ConnectionProblem.SIGNED_OUT else ConnectionProblem.SIGN_IN_AGAIN

    fun signIn(
        address: String,
        email: String,
        password: String,
        withTrash: Boolean = false,
    ) = signIn.withPassword(address, email, password, withTrash)

    /** For who would rather make the key. [apiKey] is empty when the one in use was given more rights in Immich. */
    fun signInWithKey(
        address: String,
        apiKey: String,
        withTrash: Boolean = false,
    ) = signIn.withKey(address, apiKey, withTrash, library.link)

    fun findServer(address: String) = signIn.find(address)

    /** To type another address. */
    fun forgetServer() = mutableState.update { it.copy(server = null, problem = null) }

    fun signInWithSso(
        address: String,
        withTrash: Boolean = false,
    ) = signIn.withSso(address, withTrash)

    fun ssoShown(hasBrowser: Boolean) = signIn.ssoShown(hasBrowser)

    /** What the browser gave back; null when the person closed it. */
    fun ssoAnswered(answer: String?) = signIn.ssoAnswered(answer)

    private fun resume() {
        if (pictures == null || (library.link == null && !library.isLocal)) return
        analysis.start()
        sending.send()
    }

    private fun start(connection: Connection) {
        library.link = connection
        val api = connection.api()
        open(
            connection.userName,
            options.getBoolean(Stored.TRASH, false) && connection.canTrash,
            ServerFrames(api),
            api,
        )
        viewModelScope.launch {
            val canReach = withContext(Dispatchers.IO) { access.canReach(connection.origin) }
            if (!canReach && library.link == connection) ask(Ask.NETWORK, ::retry)
        }
    }

    /** Without Immich: the photos of this phone, which has a trash of its own. */
    fun usePhone() {
        if (gallery.canRead) {
            options.edit {
                putBoolean(Stored.LOCAL, true)
                // Chosen for Immich, another time.
                remove(Stored.TRASH)
            }
            startPhone()
        } else {
            ask(Ask.PHOTOS, ::usePhone)
        }
    }

    private fun startPhone() {
        library.link = null
        open("", options.getBoolean(Stored.TRASH, true), PhoneFrames(gallery), api = null)
        if (gallery.canRead) mutableState.update { it.copy(trashDays = PHONE_TRASH_DAYS) }
    }

    /** What was sorted counts for ever; the photos have other names in Immich, which knows them by their content. */
    private fun leavePhone() {
        analysis.cancel()
        home.cancel()
        sending.cancel()
        phone.cancel()
        sending.cancelRemoved()
        phone.leave()
        doneSeries.clear()
        answers.save(answers.session.settled())
        options.edit {
            remove(Stored.LOCAL)
            remove(Stored.SELECTION)
            remove(Stored.DONE_ALBUMS)
            remove(Stored.LISTED_AT)
        }
        waiting.clear()
        waiting.newSelection()
        mutableState.update {
            it.copy(
                waiting = emptyList(),
                later = emptyList(),
                changes = emptyMap(),
                selection = null,
            )
        }
    }

    fun linkImmich() = mutableState.update { it.copy(asksImmich = true, problem = null, address = null, server = null) }

    fun forgetImmich() = mutableState.update { it.copy(asksImmich = false, problem = null) }

    fun followLeftovers(toTrash: Boolean) = sending.followLeftovers(toTrash)

    /** The person is told why first; [then] comes once Android agreed. */
    fun ask(
        what: Ask,
        then: (() -> Unit)? = null,
    ) = asking.ask(what, then)

    fun forgetAsk() = asking.forget()

    /** Android has answered, or the person is back from its settings. */
    fun asked(isAnswer: Boolean = true) = asking.asked(isAnswer)

    fun allowPhone() = phone.allow()

    fun answerPhone() = phone.answer()

    private fun open(
        userName: String,
        withTrash: Boolean,
        frames: Frames,
        api: ImmichApi?,
    ) {
        pictures = Pictures(frames)
        val found = waiting.found
        val last = lastSeries()
        doneSeries.clear()
        if (last.isNotEmpty()) doneSeries += last
        tidying.close()
        memories.close()
        mutableState.value =
            emptyState().copy(
                update = state.value.update,
                trash = withTrash,
                signedIn = true,
                // On its way since the app was opened.
                visitor = state.value.visitor,
                userName = userName,
                address = if (library.isLocal) null else library.link?.origin,
                canGoBack = last.isNotEmpty(),
                asking = state.value.asking,
            )
        // Found last time: there is something to do at once.
        val ready = if (found.next.isEmpty() && found.later.isEmpty()) waiting.load() else found

        fun List<Advice>.left() = filterNot(answers::isDone)
        refresh { it.copy(waiting = ready.next.left(), later = ready.later.left(), changes = ready.changes) }
        home.read(api, canTrash = library.link?.canTrash == true)
        analysis.start()
        sending.send()
    }

    /** What was accepted last, today, and still counts. */
    private fun lastSeries(): List<Advice> {
        val last = doneSeries.lastOrNull() ?: if (isLastRead) emptyList() else lastDone.load().next
        isLastRead = true
        val today = LocalDate.now().toEpochDay()
        val answered =
            answers.session.answers
                .filter { it.day == today }
                .mapTo(HashSet()) { it.photos.toSet() }
        return if (last.all { scene -> scene.photos.mapTo(HashSet()) { it.id } in answered }) last else emptyList()
    }

    private fun saveLast() {
        val last = Found(doneSeries.lastOrNull().orEmpty())
        writer.launch {
            try {
                lastDone.save(last)
            } catch (e: IOException) {
                journal.log("Last series not saved", e)
            }
        }
    }

    fun setTrash(on: Boolean) {
        if (on && !library.isLocal && library.link?.canTrash != true) {
            mutableState.update { it.copy(asksTrash = true, problem = null).at(library.link?.origin) }
            return
        }
        options.edit { putBoolean(Stored.TRASH, on) }
        mutableState.update { it.copy(trash = on) }
        if (on) sending.send()
    }

    fun forgetTrash() = mutableState.update { it.copy(asksTrash = false, renewsKey = false, problem = null) }

    /** The same account, with a key that may do what this version needs. */
    fun renewKey() =
        mutableState.update { it.copy(asksTrash = true, renewsKey = true, problem = null).at(library.link?.origin) }

    fun showFamily() = family.show()

    fun joinFamily(album: SharedAlbum) = family.join(album)

    fun leaveFamily() = family.leave()

    fun stayInFamily() = family.stay()

    /** The answers of the trial are done for real too. */
    fun applyTrial() {
        if (!state.value.trash) return
        answers.save(answers.session.copy(answers = answers.session.answers.map { it.copy(real = true) }))
        refresh { it }
        sending.send()
    }

    fun setPhone(on: Boolean) = phone.set(on)

    fun sortPhone(asked: Boolean = false) = phone.sort(asked)

    /** The activity has it: it must not be started twice. */
    fun phoneAsked() = phone.asked()

    fun phoneAnswered(isDone: Boolean) = phone.answered(isDone)

    /** The key was removed in Immich. */
    private fun signedOut() {
        phone.cancel()
        backup.cancel()
        family.cancel()
        analysis.cancel()
        sending.cancelRemoved()
        home.cancel()
        tidying.close()
        memories.close()
        // The address is kept, which few people know, and whose photos these are: what was sorted is theirs.
        connections.expire()
        library.link = null
        pictures = null
        mutableState.value =
            emptyState().copy(
                update = state.value.update,
                problem = ConnectionProblem.SIGNED_OUT,
                address = connections.address,
                server = connections.address?.let { Server(it) },
            )
    }

    private fun refused() {
        val refused = library.link ?: return
        val lesser = refused.copy(canTrash = false)
        library.link = lesser
        connections.save(lesser)
        mutableState.update { it.copy(trash = false, trashTrouble = TrashTrouble.REFUSED) }
    }

    /** [asked]: the person wants an answer now. */
    fun checkUpdate(asked: Boolean = false) = updates.check(asked)

    /** Downloads, checks and installs; Android then closes the app. */
    fun update() = updates.install()

    fun setCheckUpdates(on: Boolean) = updates.setCheck(on)

    fun retry() {
        if (library.isLocal) startPhone() else connections.load()?.let(::start)
    }

    /** Null for the whole library. */
    fun select(selection: Selection?) {
        if (selection == state.value.selection) return
        albums.left()
        analysis.cancel()
        options.edit {
            if (selection ==
                null
            ) {
                remove(Stored.SELECTION)
            } else {
                putString(Stored.SELECTION, Json.encodeToString(selection))
            }
        }
        waiting.newSelection()
        analysis.forgetSelection()
        // Going back would mix the two.
        doneSeries.clear()
        saveLast()
        mutableState.update {
            it.copy(
                selection = selection,
                waiting = emptyList(),
                later = emptyList(),
                changes = emptyMap(),
                finished = false,
                albumGone = false,
            )
        }
        retry()
    }

    fun showAlbums() = albums.show()

    fun seeMemory(id: String) = memories.see(id)

    fun leaveMemory() = memories.leave()

    fun hideMemory(
        id: String,
        isHidden: Boolean,
    ) = memories.hide(id, isHidden)

    /** Of the saved connection, never of what is being typed. */
    val origin: String? get() = library.link?.origin

    private fun isWaiting(id: String) = state.value.run { waiting.any { it.holds(id) } || later.any { it.holds(id) } }

    private fun Advice.holds(id: String) = photos.any { it.id == id }

    fun onStart() {
        visible.value = true
        away.seen()
        charging.held?.let { journal.note("Charging: not started, Android says $it") }
        charging.stop()
        mutableState.update { it.copy(canTell = access.canTell, prepares = prepares()) }
        // A short detour through another app is not another opening.
        if (leftAt.let { it == null || SystemClock.elapsedRealtime() - it > VISIT_REST }) welcome(visits.opened())
        // The phone may have been left on the home screen since yesterday.
        if (LocalDate.now() != state.value.today) refresh { it }
        // The server may be right again.
        sending.send()
        // The person may be back from the settings of Android.
        asked(isAnswer = false)
        phone.look()
        updates.checkAgain()
        family.comeBack()
    }

    /** Once all that was answered is on disk. */
    internal suspend fun written() = withContext(writer.coroutineContext) {}

    fun onStop() {
        visible.value = false
        leftAt = SystemClock.elapsedRealtime()
        pictures?.forgetScreen()
        backup.hurry()
        family.tell()
        if (state.value.signedIn && prepares()) charging.plan(needsNetwork = !library.isLocal)
    }

    /** Never without the notification that tells it, and that stops it. */
    private fun prepares() = access.canTell && options.getBoolean(Stored.PREPARES, false)

    fun setPrepares(on: Boolean) {
        if (on && !access.canTell) return ask(Ask.CHARGE) { setPrepares(true) }
        options.edit {
            putBoolean(Stored.PREPARES, on)
            putBoolean(Stored.CHARGE_TOLD, true)
        }
        mutableState.update { it.copy(prepares = on, chargeTold = true) }
    }

    /** Nobody would look for it in the options. */
    fun offerCharge() {
        if (!state.value.offersCharge) return
        options.edit { putBoolean(Stored.CHARGE_TOLD, true) }
        mutableState.update { it.copy(chargeTold = true) }
        ask(Ask.CHARGE) { setPrepares(true) }
    }

    private fun prepared() =
        options
            .getLong(
                Stored.PREPARED_AT,
                0,
            ).takeIf { it > 0 }
            ?.let { Prepared(it, options.getInt(Stored.PREPARED, 0)) }

    private fun emptyState() =
        UiState(
            alwaysExplain = options.getBoolean(Stored.ALWAYS_EXPLAIN, false),
            wantsTrash = options.getBoolean(Stored.TRASH, true),
            visits = visits.isOn,
            met = visits.met(),
            seriesSize = options.getInt(Stored.SERIES_SIZE, SERIES_SIZES[1]),
            checkUpdates =
                if (BuildConfig.UPDATE_URL.isEmpty()) {
                    null
                } else {
                    options.getBoolean(
                        Stored.CHECK_UPDATES,
                        true,
                    )
                },
            way =
                when {
                    options.getBoolean(Stored.BY_KEY, false) -> Way.KEY
                    options.getBoolean(Stored.BY_SSO, false) -> Way.SSO
                    else -> Way.PASSWORD
                },
            phone = library.phoneState(),
            family = library.familyState(options),
            goesOn = away.isOn.value,
            canTell = access.canTell,
            prepares = prepares(),
            prepared = prepared(),
            chargeTold = options.getBoolean(Stored.CHARGE_TOLD, false),
            selection = options.selection(),
            memories = MemoryState(hidden = options.hiddenMemories()),
            isLocal = library.isLocal,
            order = Order.entries.firstOrNull { it.name == options.getString(Stored.ORDER, null) } ?: Order.SURPRISE,
        )

    fun setSeriesSize(size: Int) {
        options.edit { putInt(Stored.SERIES_SIZE, size) }
        mutableState.update { it.copy(seriesSize = size) }
    }

    fun setOrder(order: Order) {
        if (order == state.value.order) return
        options.edit { putString(Stored.ORDER, order.name) }
        // The next ones must follow the new order; what the person corrected is their work, and stays.
        val kept = waiting.found.corrected()
        options.edit { remove(Stored.COPIES_AT) }
        mutableState.update { it.copy(waiting = kept.next, later = kept.later, changes = kept.changes) }
        waiting.save()
        if (state.value.selection != null) {
            waiting.saveCorrected()
        }
        retry()
    }

    fun setAlwaysExplain(on: Boolean) {
        options.edit { putBoolean(Stored.ALWAYS_EXPLAIN, on) }
        mutableState.update { it.copy(alwaysExplain = on) }
    }

    /** The one that was not seen yet comes first. */
    private fun welcome(visitor: Visitor?) {
        if (visitor != null) mutableState.update { it.copy(visitor = it.visitor ?: visitor) }
    }

    fun setVisits(on: Boolean) {
        visits.isOn = on
        mutableState.update { it.copy(visits = on, visitor = null) }
    }

    fun meet(visitor: Visitor) {
        visits.meet(visitor)
        mutableState.update { it.copy(met = visits.met()) }
    }

    fun tell(mishap: Mishap) = mutableState.update { it.copy(mishap = mishap) }

    fun forgetMishap() = mutableState.update { it.copy(mishap = null) }

    fun visitorGone() = mutableState.update { it.copy(visitor = null) }

    fun change(
        scene: Advice,
        kept: Set<String>,
    ) {
        mutableState.update { it.copy(changes = it.changes + (scene.key to kept)) }
        waiting.save()
    }

    /** OK for the whole series on screen. */
    fun accept(series: List<Advice>) {
        val now = state.value
        // Those still there: a second touch counts for nothing, and a scene removed meanwhile does not block the others.
        val waitingKeys = now.waiting.mapTo(HashSet()) { it.key }
        val shown = series.filter { it.key in waitingKeys }
        journal.note("OK for ${series.size}, ${shown.size} there, ${now.waiting.size} waiting")
        if (shown.isEmpty()) return
        val today = LocalDate.now().toEpochDay()
        val given = shown.map { SavedAnswer(it, now.kept(it), opened = it.key in now.changes, today, now.trash) }
        answers.add(given)
        shown.filter { it.isCopies }.forEach { analysis.keptCopies(now.kept(it)) }
        doneSeries += shown
        if (doneSeries.size > UNDO) doneSeries.removeFirst()
        saveLast()
        val keys = shown.mapTo(HashSet()) { it.key }
        refresh {
            it.copy(
                waiting = it.waiting.filter { scene -> scene.key !in keys },
                canGoBack = true,
                albumGone = false,
                tellsLater = false,
            )
        }
        welcome(visits.sorted())
        mutableState.update { it.copy(reward = reward(now, it, shown).copy(trophies = emptySet())) }
        celebrate(now)
        bringBack()
        waiting.save()
        sending.send()
    }

    private fun reward(
        before: UiState,
        after: UiState,
        series: List<Advice>,
    ): Reward {
        // Among the best of each scene, the one with the highest score.
        val best =
            series
                .filter { it.best.id in before.kept(it) }
                .maxByOrNull { it.details[it.best.id]?.score ?: 0.0 }
                ?.best
        val gained = gained(before, after, ++seriesInARow, best)
        // Every version of the photos was kept: they were only looked at.
        return if (gained.photos >
            0
        ) {
            gained
        } else {
            gained.copy(photos = series.sumOf { it.photos.size }, isLookedOver = true)
        }
    }

    private fun gained(
        before: UiState,
        after: UiState,
        run: Int,
        best: Photo?,
    ) = Reward(
        run = run,
        photos = after.sorted - before.sorted,
        spareBytes = after.spareBytes - before.spareBytes,
        best = best,
        sorted = after.sorted,
        goal = reached(before.sorted, after.sorted),
        trophies = after.trophies - before.trophies,
    )

    /** What was won since [before] has a screen of its own. Not for what comes from another phone: it was told there. */
    private fun celebrate(before: UiState) = mutableState.update { it.celebrating(before) }

    fun prizeSeen() = mutableState.update { it.prizeSeen() }

    fun rewardSeen() = mutableState.update { it.copy(reward = null) }

    /** Other scenes than those on screen, which are put aside, and the photos added since the last listing. */
    fun renew() {
        val isFirst = state.value.waiting.isNotEmpty() && !options.getBoolean(Stored.LATER_TOLD, false)
        if (isFirst) options.edit { putBoolean(Stored.LATER_TOLD, true) }
        mutableState.update { it.renewed().copy(tellsLater = isFirst, albumGone = false) }
        waiting.save()
        // Not at each touch: listing a large library takes a while, and would never reach the end.
        if (state.value.finished || analysis.isOld) {
            mutableState.update { it.copy(finished = false) }
            retry()
        }
    }

    private fun bringBack() = mutableState.update { it.broughtBack() }

    fun goBack() {
        val series = doneSeries.removeLastOrNull() ?: return
        saveLast()
        answers.save(answers.session.without(series.map { scene -> scene.photos.mapTo(HashSet()) { it.id } }))
        refresh { it.copy(waiting = series + it.waiting, canGoBack = doneSeries.isNotEmpty(), reward = null) }
        waiting.save()
        sending.send()
    }

    fun tidy(clutter: Clutter) {
        if (state.value.trash) tidying.open(clutter, cleaning() ?: return)
    }

    private fun cleaning(): Cleaning? {
        val source = library.source() ?: return null
        return Cleaning(source, pictures ?: return null, films = { id -> film(id)?.let(::FilmStills) })
    }

    /** Answered, or about to be. */
    private fun isTaken(
        clutter: Clutter,
        id: String,
    ) = when (clutter) {
        // Kept for another reason, a heavy video is still heavy, and may have other takes.
        Clutter.VIDEO_LARGE, Clutter.VIDEO_ALIKE -> answers.isSpare(id)

        else -> id in answers || isWaiting(id)
    }

    fun showMonths() = albums.showMonths()

    /** All that is left of [month]; once it was gone through, all of it again. */
    fun tidyMonth(month: YearMonth) {
        val source = library.source() ?: return
        val pictures = pictures ?: return
        if (!state.value.trash) return
        val again = month.key in state.value.monthsDone
        tidying.open(Clutter.MONTH, Cleaning(source, pictures, month), month, again)
    }

    private fun monthOver(month: YearMonth) {
        if (month.key in answers.session.months) return
        val before = state.value
        answers.save(answers.session.withMonth(month.key, LocalDate.now().toEpochDay()))
        refresh { it }
        celebrate(before)
        // Nothing may have gone to the trash: the sending would not tell it.
        backup.save()
    }

    /** Null for the photos of the phone alone. */
    fun film(id: String): Film? = library.link?.takeIf { !library.isLocal }?.let { Film(it.api(), id) }

    /** The names of the albums where this photo is; null when they are not known, as for those of the phone. */
    suspend fun albumsOf(id: String): List<String>? {
        val link = library.link?.takeIf { !library.isLocal } ?: return null
        return try {
            withContext(Dispatchers.IO) { link.api().albumNames(id) }
        } catch (e: IOException) {
            journal.log("Albums of a photo", e)
            null
        }
    }

    fun leaveTidy() = tidying.close()

    fun keepTidy(id: String) = tidying.toggle(id)

    /**
     * OK for the page of the cleaning, or for one set of videos: each photo, or each video in all its versions, is an answer of its own. One that fails does not
     * hold the others.
     */
    fun acceptTidy(page: List<Photo>) {
        val before = state.value
        val tidy = before.tidy ?: return
        val clutter = tidy.clutter
        val (photos, kept) = tidying.accept(page) ?: return
        journal.note("Cleaning $clutter: ${photos.size} seen, ${kept.size} kept")
        val today = LocalDate.now().toEpochDay()
        val given =
            if (clutter == Clutter.VIDEO_COPIES) {
                tidy.scenes.filter { photos.containsAll(it.photos) }.map { scene ->
                    val stays = scene.photos.mapNotNullTo(HashSet()) { film -> film.id.takeIf { it in kept } }
                    SavedAnswer(scene, stays, opened = true, today, real = true).copy(clutter = clutter.name)
                }
            } else {
                // Where all is kept, what stays is no answer: the photos can still be compared, see [Tidying.accept].
                val answered = if (clutter.isKept) photos.filter { it.id !in kept } else photos
                answered.map { SavedAnswer(it, it.id in kept, clutter, today) }
            }
        if (given.isNotEmpty()) answers.add(given)
        refresh { it }
        val best = if (clutter.isVideo || clutter == Clutter.MONTH) photos.firstOrNull { it.id in kept } else null
        val gained = gained(before, state.value, run = 1, best).copy(isFilm = clutter.isVideo)
        val reward = if (clutter.isKept) gained.copy(photos = photos.size, isLookedOver = true) else gained
        val ofPage = tidying.won(reward)
        val after = tidying.state.value
        // As after a series of photos. At the end, all of it is told together.
        val shown =
            ofPage?.copy(run = after?.won?.run ?: 1, trophies = emptySet())?.takeIf { after?.isOver == false }
        mutableState.update { it.copy(reward = shown) }
        celebrate(before)
        sending.send()
    }

    fun backTidy() {
        val tidy = state.value.tidy ?: return
        val page = tidying.goBack() ?: return
        val sets =
            if (tidy.clutter == Clutter.VIDEO_COPIES) {
                tidy.copy(found = page, sets = page.size).scenes.map { scene ->
                    scene.photos.mapTo(HashSet()) { it.id }
                }
            } else {
                page.map { setOf(it.id) }
            }
        answers.save(answers.session.without(sets))
        refresh { it.copy(reward = null) }
        sending.send()
    }

    fun showRemoved() = sending.showRemoved()

    fun recover(id: String) = sending.recover(id)

    /** Kept until the app is closed: the person may go back without sending, then send. */
    private var crash: String? = null

    @Throws(IOException::class)
    suspend fun report(): Intent {
        val now = answers.session
        return withContext(Dispatchers.IO) {
            val file = Crash.file(getApplication())
            if (file.exists()) crash = file.readText()
            Report
                .intent(getApplication(), Report.of(getApplication(), now, journal, analysis.inVain, crash))
                .also { file.delete() }
        }
    }

    fun signOut() {
        analysis.cancel()
        home.cancel()
        sending.cancel()
        sending.cancelRemoved()
        phone.cancel()
        tidying.close()
        memories.close()
        connections.clear()
        options.edit {
            remove(Stored.LOCAL)
            remove(Stored.TRASH)
            remove(Stored.PHONE)
            remove(Stored.CONFIRMED)
            remove(Stored.MANAGE_TOLD)
            remove(Stored.SELECTION)
            remove(Stored.DONE_ALBUMS)
        }
        forget()
        library.link = null
        pictures = null
        mutableState.value = emptyState().copy(update = state.value.update)
    }

    /** What was sorted belongs to one account. */
    private fun forget() {
        // First: it still needs the answers.
        backup.forget()
        family.cancel()
        family.forget()
        phone.forget()
        answers.forget()
        memories.forget()
        options.edit {
            remove(Stored.EARLIER)
            remove(Stored.DONE_ALBUMS)
            remove(Stored.SEARCHED)
            remove(Stored.COPIES_AT)
        }
        seriesInARow = 0
        doneSeries.clear()
        mutableState.update { it.copy(waiting = emptyList(), later = emptyList(), changes = emptyMap()) }
        writer.launch {
            answers.clear()
            waiting.clear()
            lastDone.clear()
            sums.clear()
            library.leftovers.clear()
            cleared.values.forEach { it.clear() }
            analysis.clear()
        }
    }

    /** The figures of the answers changed. */
    private fun refresh(change: (UiState) -> UiState) {
        val today = LocalDate.now()
        val day = today.toEpochDay()
        val now = answers.session
        // Once won, it stays won.
        if (day !in now.wins && Challenge.of(day, now, state.value.trash).isWon) answers.save(now.withWin(day))
        mutableState.update {
            val session = answers.session
            // On the phone, those that Android was not asked for yet are still there.
            val left = if (library.isLocal) session.phone.count { (_, toTrash) -> toTrash } else 0
            change(it)
                .with(session, options.getInt(Stored.EARLIER, 0), today)
                .copy(trashed = session.trashed - left)
        }
    }

    companion object {
        /** Enough answers to judge the engine. */
        const val GOAL = 200

        /** Few enough to be looked over in a moment. */
        val SERIES_SIZES = listOf(5, 10, 20)

        /** Scenes that can be validated while the others are being looked for. */
        const val ENOUGH = 3

        /** Series that can be taken back one after the other. */
        private const val UNDO = 20

        /** How long Android keeps what is in its trash. */
        private const val PHONE_TRASH_DAYS = 30

        /** Away for this long, it is another opening for the visitors. */
        private const val VISIT_REST = 30 * 60_000L
    }
}
