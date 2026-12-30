package co.milcent.florilege

import android.content.SharedPreferences
import android.graphics.Bitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.core.content.edit
import co.milcent.florilege.engine.Advice
import co.milcent.florilege.immich.Connection
import co.milcent.florilege.immich.ConnectionFailure
import co.milcent.florilege.immich.ConnectionProblem
import co.milcent.florilege.immich.Connector
import co.milcent.florilege.immich.Door
import co.milcent.florilege.immich.Order
import co.milcent.florilege.immich.Selection
import co.milcent.florilege.immich.Server
import co.milcent.florilege.immich.ServerAddress
import co.milcent.florilege.immich.decode
import co.milcent.florilege.immich.toBytes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import java.io.IOException
import java.time.LocalDate
import kotlin.random.Random

/**
 * What [TriViewModel] does on the phone, as far as a page can: the person signs in, sorts, comes back later. What is not kept
 * goes to the trash of Immich by the code of the phone ([Sending]), once the person has turned it on.
 */
internal class Model(
    private val scope: CoroutineScope,
    /** Where the page comes from. */
    private val site: String,
    private val worker: (Request) -> Unit,
) {
    private val kept = SharedPreferences("florilege")
    private val visits = Visits(kept)

    /** Where Immich answers: the small server that gave the page passes on what is for it, or the person told another one. */
    private var origin = if (asksAddress) kept.getString(ADDRESS, null).orEmpty() else site
    private val mutableState = MutableStateFlow(emptyState())
    val state: StateFlow<UiState> = mutableState.asStateFlow()

    /** What the trial is for. */
    val times = MutableStateFlow(Times())

    /**
     * This page among those open on Florilège in this browser: the last one opened is the only one that may write.
     * Said before the answers are read below: from then on, the others leave them alone.
     */
    private val page = Random.nextInt().toString().also { kept.putString(PAGE, it) }
    private val journal = Journal()
    private val library = Library()
    private val visible = MutableStateFlow(true)
    private val answers =
        Answers(kept, ::isHere) { isWritten -> mutableState.update { it.copy(notSaved = !isWritten) } }
    private val memories = Memories(scope, mutableState, kept, ::isOut) { journal.log("No memory", it) }
    private val home =
        HomeFacts(
            scope,
            mutableState,
            kept,
            library,
            answers,
            journal,
            memories,
            Backup(),
            FamilyScores(),
            awake = { visible.first { it } },
            refresh = ::refresh,
        )
    private val sending =
        Sending(
            scope,
            mutableState,
            library,
            answers,
            PhoneMoves(),
            journal,
            awake = { visible.first { it } },
            refresh = ::refresh,
            onSignedOut = ::signedOut,
            onRefused = ::refused,
            onSent = {},
        )
    private val doneSeries = ArrayDeque<List<Advice>>()
    private var seriesInARow = 0

    /** Which search the news are of. */
    private var number = 0
    private val tiles = LinkedHashMap<String, Bitmap>()

    val actions =
        Actions(
            findServer = ::findServer,
            forgetServer = ::forgetServer,
            signIn = { _, email, password, withTrash ->
                signIn(Way.PASSWORD, withTrash) { connect(origin, email, password, it) }
            },
            signInWithKey = { _, key, withTrash ->
                // Empty when the one in use was given more rights in Immich.
                val given = key.ifBlank { library.link?.apiKey.orEmpty() }
                signIn(Way.KEY, withTrash) { connect(origin, given, it) }
            },
            signInWithSso = { _, _ -> notYet() },
            accept = ::accept,
            change = { scene, chosen -> mutableState.update { it.copy(changes = it.changes + (scene.key to chosen)) } },
            goBack = ::goBack,
            renew = ::renew,
            rewardSeen = { mutableState.update { it.copy(reward = null) } },
            prizeSeen = { mutableState.update { it.prizeSeen() } },
            retry = ::search,
            signOut = ::signOut,
            share = { notYet() },
            askHelp = { notYet() },
            reportProblem = { notYet() },
            setAlwaysExplain = { on ->
                kept.edit { putBoolean(EXPLAIN, on) }
                mutableState.update { it.copy(alwaysExplain = on) }
            },
            setVisits = { on ->
                visits.isOn = on
                mutableState.update { it.copy(visits = on, visitor = null) }
            },
            // The browser stops a page out of sight.
            setPrepares = {},
            offerCharge = {},
            meet = { visitor ->
                visits.meet(visitor)
                mutableState.update { it.copy(met = visits.met()) }
            },
            visitorGone = { mutableState.update { it.copy(visitor = null) } },
            forgetMishap = { mutableState.update { it.copy(mishap = null) } },
            setSeriesSize = { size ->
                kept.edit { putInt(SERIES_SIZE, size) }
                mutableState.update { it.copy(seriesSize = size) }
                pace()
            },
            setOrder = ::setOrder,
            update = {},
            setCheckUpdates = { notYet() },
            searchUpdate = { notYet() },
            setTrash = ::setTrash,
            forgetTrash = { mutableState.update { it.copy(asksTrash = false, problem = null) } },
            applyTrial = ::applyTrial,
            tidy = { notYet() },
            leaveTidy = {},
            keepTidy = {},
            acceptTidy = {},
            backTidy = {},
            showMonths = {},
            tidyMonth = {},
            films = Films(),
            albumsOf = ::albumsOf,
            showRemoved = { sending.showRemoved() },
            recover = { id -> here { sending.recover(id) } },
            select = ::select,
            showAlbums = ::showAlbums,
            setPhone = { notYet() },
            allowPhone = { notYet() },
            managePhone = { notYet() },
            tellReady = { notYet() },
            allow = { notYet() },
            forgetAsk = {},
            usePhone = { notYet() },
            linkImmich = { notYet() },
            forgetImmich = {},
            followLeftovers = { notYet() },
            askPhone = { notYet() },
            seeMemory = { memories.see(it) },
            leaveMemory = { memories.leave() },
            hideMemory = { id, isHidden -> memories.hide(id, isHidden) },
            openInImmich = { openPage("$origin/photos/$it") },
            renewKey = { notYet() },
            showFamily = { notYet() },
            joinFamily = { notYet() },
            leaveFamily = { notYet() },
            stayInFamily = { notYet() },
            picture = ::picture,
        )

    /** Asked once, not for each picture that is missing. */
    private var toldClosed = false

    init {
        Door.onClosed = ::closed
        Door.canChange = ::isHere
        listenElsewhere { if (!isHere()) sending.cancel() }
        listenVisible {
            visible.value = it
            if (it) here { sending.send() }
        }
        memories.follow()
        val connection = connection()
        // Who began when this page could only look goes on like that, until they turn the trash on.
        if (connection != null && kept.getString(Stored.TRASH, null) == null) kept.putBoolean(Stored.TRASH, false)
        if (connection != null) open(connection) else scope.launch { lookAtServer() }
    }

    /** Only on a page that is not beside Immich. */
    private fun findServer(address: String) =
        here {
            if (state.value.signingIn) return@here
            if (address.trim().startsWith("http://", ignoreCase = true)) return@here tell(ONLY_HTTPS.said())
            mutableState.update { it.copy(signingIn = true, address = address, problem = null) }
            scope.launch {
                try {
                    val found = connector().find(address).copy(hasSso = false)
                    origin = found.address
                    kept.putString(ADDRESS, origin)
                    mutableState.update { it.copy(address = origin, server = found) }
                } catch (e: ConnectionFailure) {
                    mutableState.update { it.copy(problem = e.problem) }
                } finally {
                    mutableState.update { it.copy(signingIn = false) }
                }
            }
        }

    private fun forgetServer() {
        if (!asksAddress) return tell(ONLY_THIS_ONE.said())
        mutableState.update { it.copy(server = null, problem = null) }
    }

    private fun isHere() = kept.getString(PAGE, null) == page

    /** Two pages would each write over the answers of the other one: this one stops, and says so when it is touched. */
    private fun here(action: () -> Unit) {
        if (isHere()) return action()
        sending.cancel()
        if (confirm(ELSEWHERE.said())) reload()
    }

    private fun connection(): Connection? {
        val key = kept.getString(KEY, null) ?: return null
        val user = kept.getString(USER, null) ?: return null
        val name = kept.getString(NAME, null).orEmpty()
        return Connection(origin, key, user, name, kept.getBoolean(CAN_TRASH, false))
    }

    /** Which ways in this Immich has. */
    private suspend fun lookAtServer() {
        if (origin.isEmpty()) return
        try {
            val found = connector().find(origin)
            mutableState.update { it.copy(server = found.copy(hasSso = false)) }
        } catch (e: ConnectionFailure) {
            mutableState.update { it.copy(problem = e.problem) }
        }
    }

    private fun connector() = Connector("Florilège - web - ${installation()}")

    /** Tells the keys of two browsers apart, in the settings of Immich. */
    private fun installation(): String =
        kept.getString(INSTALLATION, null)
            ?: Random.nextInt(0x1000, 0x10000).toString(16).also { kept.edit { putString(INSTALLATION, it) } }

    private fun signIn(
        way: Way,
        withTrash: Boolean,
        connect: suspend Connector.(canTrash: Boolean) -> Connection,
    ) = here {
        if (state.value.signingIn) return@here
        // As in the app: a password in clear only ever goes around the home.
        if (origin.startsWith("http://") && !ServerAddress.isHome(host(origin))) return@here tell(NOT_IN_CLEAR.said())
        val canTrash = !asksAddress && (withTrash || state.value.asksTrash)
        mutableState.update { it.copy(signingIn = true, problem = null, missingRights = emptyList()) }
        scope.launch {
            // The key is about to be replaced: a refusal in the meantime would look like a key removed by somebody.
            sending.job?.cancelAndJoin()
            home.job?.cancelAndJoin()
            try {
                val connection = connector().connect(canTrash)
                // Found again by the same person, and by nobody else.
                if (connection.userId != kept.getString(USER, connection.userId)) forget()
                kept.edit {
                    putString(KEY, connection.apiKey)
                    putString(USER, connection.userId)
                    putString(NAME, connection.userName)
                    putBoolean(CAN_TRASH, connection.canTrash)
                    putBoolean(Stored.TRASH, canTrash)
                    putBoolean(Stored.BY_KEY, way == Way.KEY)
                }
                mutableState.update { it.copy(signingIn = false) }
                open(connection)
            } catch (e: ConnectionFailure) {
                journal.log("Sign in failed: ${e.problem}", e.cause)
                mutableState.update { it.copy(signingIn = false, problem = e.problem, missingRights = e.missing) }
                // The key in use still works.
                if (library.link != null) {
                    search()
                    sending.send()
                }
            }
        }
    }

    /** What was sorted belongs to one account. */
    private fun forget() {
        answers.save(Session(rules = answers.session.rules))
        kept.edit {
            remove(Stored.EARLIER)
            remove(LAST)
        }
        memories.forget()
        doneSeries.clear()
        seriesInARow = 0
        mutableState.update { it.copy(waiting = emptyList(), later = emptyList(), changes = emptyMap()) }
    }

    private fun open(connection: Connection) {
        library.link = connection
        val last = lastSeries()
        doneSeries.clear()
        if (last.isNotEmpty()) doneSeries += last
        refresh {
            it.copy(
                signedIn = true,
                userName = connection.userName,
                address = origin,
                server = Server(origin, hasSso = false),
                way = way(),
                trash = kept.getBoolean(Stored.TRASH, false) && connection.canTrash,
                asksTrash = false,
                trashTrouble = null,
                problem = null,
                canGoBack = last.isNotEmpty(),
            )
        }
        welcome(visits.opened())
        search()
        home.read(connection.api(), connection.canTrash)
        sending.send()
    }

    private fun way() = if (kept.getBoolean(Stored.BY_KEY, false)) Way.KEY else Way.PASSWORD

    /** What was accepted last, today, and still counts: a browser closes a page without asking anybody. */
    private fun lastSeries(): List<Advice> {
        val last = doneSeries.lastOrNull() ?: kept.read(LAST, SCENES).orEmpty().map { it.toAdvice() }
        val today = LocalDate.now().toEpochDay()
        val answered =
            answers.session.answers
                .filter { it.day == today }
                .mapTo(HashSet()) { it.photos.toSet() }
        return if (last.all { scene -> scene.photos.mapTo(HashSet()) { it.id } in answered }) last else emptyList()
    }

    private fun saveLast() {
        kept.putString(LAST, WIRE.encodeToString(SCENES, doneSeries.lastOrNull().orEmpty().map(::WaitingScene)))
    }

    private fun setTrash(on: Boolean) =
        here {
            if (on && library.link?.canTrash != true) {
                mutableState.update { it.copy(asksTrash = true, problem = null) }
                scope.launch { lookAtServer() }
            } else {
                kept.putBoolean(Stored.TRASH, on)
                mutableState.update { it.copy(trash = on) }
                if (on) sending.send()
            }
        }

    /** The answers of the trial are done for real too. */
    private fun applyTrial() =
        here {
            if (!state.value.trash) return@here
            val session = answers.session
            answers.save(session.copy(answers = session.answers.map { it.copy(real = true) }))
            refresh { it }
            sending.send()
        }

    /** The key was removed in Immich. Whose photos these are stays known: what was sorted is theirs. */
    private fun signedOut() {
        sending.cancel()
        sending.cancelRemoved()
        home.cancel()
        memories.close()
        library.link = null
        kept.remove(KEY)
        mutableState.update {
            it.copy(signedIn = false, asksTrash = false, problem = ConnectionProblem.SIGNED_OUT)
        }
        scope.launch { lookAtServer() }
    }

    /** The key may no longer change anything. */
    private fun refused() {
        library.link = library.link?.copy(canTrash = false)
        kept.putBoolean(CAN_TRASH, false)
        mutableState.update { it.copy(trash = false, trashTrouble = TrashTrouble.REFUSED) }
    }

    private fun search() {
        val now = state.value
        toldClosed = false
        mutableState.update { it.copy(finished = false, connectionLost = false, lookedInVain = 0) }
        val link = library.link ?: return
        val shown = (now.waiting + now.later).flatMap { scene -> scene.photos.map { it.id } }
        val answered = answers.session.answered + shown
        number++
        worker(Request.Search(number, origin, link.apiKey, link.userId, now.order, now.selection, answered))
    }

    fun on(news: News) {
        when (news) {
            is News.Found -> {
                if (news.number != number) return
                times.value = news.times
                mutableState.update {
                    val scenes = news.scenes.map { scene -> scene.toAdvice() }
                    it.copy(
                        looked = news.looked,
                        lookedInVain = if (scenes.isEmpty()) it.lookedInVain + news.looked - it.looked else 0,
                        waiting = it.waiting + scenes,
                    )
                }
                pace()
            }

            is News.Finished -> {
                if (news.number != number) return
                times.value = news.times
                mutableState.update { it.copy(finished = true).broughtBack() }
            }

            News.Slow -> {
                tell(SLOW.said())
            }

            News.Closed -> {
                closed()
            }

            is News.Lost -> {
                // A key being replaced is refused too.
                if (news.number != number || state.value.signingIn) return
                if (news.isRefused) signedOut() else mutableState.update { it.copy(connectionLost = true) }
            }
        }
    }

    /** Two series ahead, as on the phone. */
    private fun pace() = worker(Request.Rest(state.value.run { waiting.size < 2 * seriesSize }))

    private fun accept(series: List<Advice>) = here { acceptHere(series) }

    private fun acceptHere(series: List<Advice>) {
        val now = state.value
        val waitingKeys = now.waiting.mapTo(HashSet()) { it.key }
        val shown = series.filter { it.key in waitingKeys }
        if (shown.isEmpty()) return
        val today = LocalDate.now().toEpochDay()
        answers.add(shown.map { SavedAnswer(it, now.kept(it), opened = it.key in now.changes, today, now.trash) })
        worker(Request.Answered(shown.flatMapTo(HashSet()) { scene -> scene.photos.map { it.id } }))
        doneSeries += shown
        if (doneSeries.size > UNDO) doneSeries.removeFirst()
        saveLast()
        val keys = shown.mapTo(HashSet()) { it.key }
        refresh {
            it.copy(
                waiting =
                    it.waiting.filter { scene ->
                        scene.key !in keys
                    },
                canGoBack = true,
                tellsLater = false,
            )
        }
        welcome(visits.sorted())
        mutableState.update {
            val reward = reward(now, it, shown)
            it.copy(reward = reward.copy(trophies = emptySet())).celebrating(now).broughtBack()
        }
        pace()
        sending.send()
    }

    private fun reward(
        before: UiState,
        after: UiState,
        series: List<Advice>,
    ): Reward {
        seriesInARow++
        return Reward(
            run = seriesInARow,
            photos = after.sorted - before.sorted,
            spareBytes = after.spareBytes - before.spareBytes,
            best =
                series
                    .filter { it.best.id in before.kept(it) }
                    .maxByOrNull { it.details[it.best.id]?.score ?: 0.0 }
                    ?.best,
            sorted = after.sorted,
            goal = reached(before.sorted, after.sorted),
            trophies = after.trophies - before.trophies,
        )
    }

    private fun goBack() = here { goBackHere() }

    private fun goBackHere() {
        val series = doneSeries.removeLastOrNull() ?: return
        saveLast()
        answers.save(answers.session.without(series.map { scene -> scene.photos.mapTo(HashSet()) { it.id } }))
        refresh { it.copy(waiting = series + it.waiting, canGoBack = doneSeries.isNotEmpty(), reward = null) }
        pace()
        sending.send()
    }

    private fun renew() {
        mutableState.update { it.renewed() }
        if (state.value.finished) search() else pace()
    }

    private fun setOrder(order: Order) {
        if (order == state.value.order) return
        kept.edit { putString(ORDER, order.name) }
        // What the person corrected is their work, and stays.
        mutableState.update {
            it.copy(
                order = order,
                waiting = it.waiting.filter { scene -> scene.key in it.changes },
                later = it.later.filter { scene -> scene.key in it.changes },
            )
        }
        search()
    }

    private fun select(selection: Selection?) {
        if (selection == state.value.selection) return
        doneSeries.clear()
        saveLast()
        mutableState.update {
            it.copy(
                selection = selection,
                waiting = emptyList(),
                later = emptyList(),
                changes = emptyMap(),
                canGoBack = false,
            )
        }
        search()
    }

    /** Null when they cannot be had now. */
    private suspend fun albumsOf(id: String): List<String>? =
        try {
            library.link?.api()?.albumNames(id)
        } catch (_: IOException) {
            null
        }

    private fun showAlbums() {
        val api = library.link?.api() ?: return
        mutableState.update { it.copy(albumsLost = false) }
        scope.launch {
            try {
                val albums = api.albums().filter { it.assetCount > 1 }.sortedByDescending { it.endDate.orEmpty() }
                mutableState.update { it.copy(albums = albums) }
                val years = api.years()
                mutableState.update { it.copy(years = years) }
            } catch (_: IOException) {
                mutableState.update { it.copy(albumsLost = it.albums == null) }
            }
        }
    }

    private fun signOut() =
        here {
            sending.cancel()
            kept.edit {
                listOf(
                    KEY,
                    USER,
                    NAME,
                    CAN_TRASH,
                    LAST,
                    CHANGES,
                    Answers.SESSION,
                    Stored.TRASH,
                    Stored.BY_KEY,
                    Stored.HIDDEN_MEMORIES,
                    Stored.EARLIER,
                ).forEach(::remove)
            }
            // The worker has the key too: the page starts again from nothing.
            reload()
        }

    /** What was sorted is kept already; what the person corrected on the series in front of them must be too. */
    private fun closed() {
        if (toldClosed) return
        toldClosed = true
        if (!confirm(CLOSED.said())) return
        kept.putString(CHANGES, WIRE.encodeToString(CORRECTIONS, state.value.changes))
        reload()
    }

    /** Null when it cannot be had now: the screen asks again. */
    private suspend fun picture(
        id: String,
        large: Boolean,
    ): Bitmap? {
        val name = "$id-$large"
        tiles.remove(name)?.let { return it.also { tile -> tiles[name] = tile } }
        val api = library.link?.api() ?: return null
        val points =
            try {
                // As on Android: a tile has more points than the thumbnail, and half the preview is enough for it.
                decode(api.preview(id), isHalf = !large)
            } catch (_: IOException) {
                null
            } ?: return null
        val info = ImageInfo(points.width, points.height, ColorType.RGBA_8888, ColorAlphaType.OPAQUE)
        val image = Image.makeRaster(info, points.bytes.toBytes(), points.width * 4)
        val bitmap = Bitmap(image.toComposeImageBitmap())
        tiles[name] = bitmap
        if (tiles.size > TILES) tiles.remove(tiles.keys.first())
        return bitmap
    }

    private fun refresh(change: (UiState) -> UiState) {
        val today = LocalDate.now()
        val day = today.toEpochDay()
        val now = answers.session
        // Once won, it stays won.
        if (day !in now.wins && Challenge.of(day, now, hasTrash = false).isWon) answers.save(now.withWin(day))
        mutableState.update {
            val session = answers.session
            change(it).with(session, kept.getInt(Stored.EARLIER, 0), today).copy(trashed = session.trashed)
        }
    }

    /** Still to be sorted, or not kept: no memory to show. */
    private fun isOut(id: String): Boolean {
        val now = state.value
        return (now.waiting + now.later).any { scene -> scene.photos.any { it.id == id } } ||
            answers.session.scenes.any { id in it.spare }
    }

    private fun welcome(visitor: Visitor?) {
        if (visitor != null) mutableState.update { it.copy(visitor = it.visitor ?: visitor) }
    }

    private fun emptyState() =
        UiState(
            // Beside Immich there is no address to ask. Until it answers, the login is there already.
            server = Server(origin, hasSso = false).takeUnless { origin.isEmpty() },
            address = origin.ifEmpty { null },
            wantsTrash = !asksAddress && kept.getBoolean(Stored.TRASH, true),
            // Never proposed: a page does not see the photos of the phone.
            phone = PhoneState(on = false),
            way = way(),
            memories = MemoryState(hidden = kept.hiddenMemories()),
            changes = kept.read(CHANGES, CORRECTIONS).orEmpty().also { kept.edit { remove(CHANGES) } },
            alwaysExplain = kept.getBoolean(EXPLAIN, false),
            visits = visits.isOn,
            met = visits.met(),
            seriesSize = kept.getInt(SERIES_SIZE, TriViewModel.SERIES_SIZES[1]),
            order = Order.entries.firstOrNull { it.name == kept.getString(ORDER, null) } ?: Order.SURPRISE,
        )

    /** A touch always shows something, and the person must know what this page does not do. */
    private fun notYet() = tell(NOT_YET.said())

    private companion object {
        const val ADDRESS = "address"
        const val KEY = "key"
        const val USER = "user"
        const val NAME = "name"
        const val INSTALLATION = "installation"
        const val PAGE = "page"
        const val CAN_TRASH = "canTrash"

        /** The last OK: see [lastSeries]. */
        const val LAST = "lastDone"
        const val EXPLAIN = "alwaysExplain"
        const val SERIES_SIZE = "seriesSize"
        const val ORDER = "order"
        const val CHANGES = "changes"
        val CORRECTIONS = MapSerializer(String.serializer(), SetSerializer(String.serializer()))
        val SCENES = ListSerializer(WaitingScene.serializer())
        const val UNDO = 20

        val CLOSED =
            "The login of your home has ended. Open the page again? What you sorted is kept." to
                "La connexion à votre maison a expiré. Rouvrir la page ? Votre tri est gardé."
        val SLOW =
            "This browser slows this page down: a first set may take minutes. In the settings of this site, look for " +
                "“JIT”, allow it, then open the page again. On Android, the Florilège app does without it." to
                "Ce navigateur ralentit cette page : la première série peut prendre des minutes. Dans les " +
                "réglages de ce site, cherchez « JIT », autorisez-le, puis rouvrez la page. Sur Android, " +
                "l’application Florilège n’en a pas besoin."
        val NOT_YET =
            "This web version is a trial: it does not do this yet. Nothing was changed." to
                "Cette version web est un essai : elle ne fait pas encore cela. Rien n’a été changé."
        val ELSEWHERE =
            "Florilège is open in another tab or window, and goes on there. Go on here instead?" to
                "Florilège est ouvert dans un autre onglet ou une autre fenêtre, et continue là-bas. " +
                "Continuer plutôt ici ?"
        val NOT_IN_CLEAR =
            "This address is not protected (http) and is not one of your home: signing in here is not safe." to
                "Cette adresse n’est pas protégée (http) et n’est pas celle de chez vous : s’y connecter n’est pas sûr."
        val ONLY_THIS_ONE =
            "This page only knows the Immich that it was installed with." to
                "Cette page ne connaît que l’Immich avec lequel elle a été installée."

        /** Decoded pictures at once: 3 MB each, 11 for those seen in full. */
        const val TILES = 24
    }
}

/** In place of the list of what to clean. */
internal fun noTidyYet() = NO_TIDY.said()

/** In place of what the phone says: there the key is encrypted. */
internal fun keyPrivacy() = KEY_PRIVACY.said()

private val KEY_PRIVACY =
    "The key is kept in this browser, not encrypted: avoid a shared computer. " +
        "You can delete it in Immich at any time." to
        "La clé est gardée dans ce navigateur, sans être chiffrée : évitez un ordinateur partagé. " +
        "Vous pouvez la supprimer dans Immich à tout moment."

private val NO_TIDY =
    "The web version does not clean yet. The Florilège app does, on an Android phone." to
        "La version web ne fait pas encore le ménage. L’application Florilège le fait, sur un téléphone Android."

private fun host(origin: String): String = js("new URL(origin).hostname")

private fun tell(text: String): Unit = js("{ alert(text); }")

private fun confirm(text: String): Boolean = js("window.confirm(text)")

private fun reload(): Unit = js("{ location.reload(); }")

/** Another page wrote something that this browser keeps. */
private fun listenElsewhere(onChange: () -> Unit): Unit = js("{ addEventListener('storage', () => onChange()); }")

private fun listenVisible(onChange: (Boolean) -> Unit): Unit =
    js("{ document.addEventListener('visibilitychange', () => onChange(!document.hidden)); }")
