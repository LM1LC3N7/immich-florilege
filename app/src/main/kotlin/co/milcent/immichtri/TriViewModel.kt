package co.milcent.immichtri

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import co.milcent.immichtri.engine.Advice
import co.milcent.immichtri.engine.Confidence
import co.milcent.immichtri.engine.Evaluation
import co.milcent.immichtri.engine.FaceReader
import co.milcent.immichtri.engine.Photo
import co.milcent.immichtri.engine.Score
import co.milcent.immichtri.faces.ModelFaceReader
import co.milcent.immichtri.immich.Cleaning
import co.milcent.immichtri.immich.Clutter
import co.milcent.immichtri.immich.Compared
import co.milcent.immichtri.immich.Connection
import co.milcent.immichtri.immich.ConnectionFailure
import co.milcent.immichtri.immich.ConnectionProblem
import co.milcent.immichtri.immich.Connector
import co.milcent.immichtri.immich.Credential
import co.milcent.immichtri.immich.Decision
import co.milcent.immichtri.immich.ImmichApi
import co.milcent.immichtri.immich.ImmichException
import co.milcent.immichtri.immich.LibraryCount
import co.milcent.immichtri.immich.Order
import co.milcent.immichtri.immich.Pace
import co.milcent.immichtri.immich.Simulation
import co.milcent.immichtri.immich.Trash
import co.milcent.immichtri.immich.TrashOffException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.LocalDate

data class UiState(
    val signedIn: Boolean = false,
    val signingIn: Boolean = false,
    val problem: ConnectionProblem? = null,
    /** Rights that the key given by the person lacks. */
    val missingRights: List<String> = emptyList(),
    /** The last connection was made with a key. */
    val byKey: Boolean = false,
    /** Known from an earlier connection. */
    val address: String? = null,
    val userName: String = "",
    val library: LibraryCount? = null,
    /** An old photo for the home screen. */
    val memory: Photo? = null,
    /** Photos of the validated scenes, and those among them that were not kept. */
    val sorted: Int = 0,
    val spare: Int = 0,
    val spareBytes: Long = 0,
    val today: LocalDate = LocalDate.now(),
    /** Photos sorted on each of the last seven days, [today] at the end. */
    val week: List<Int> = emptyList(),
    /** Days in a row with some sorting. */
    val run: Int = 0,
    val trophies: Set<Trophy> = emptySet(),
    /** What the last OK brought, until it was seen. */
    val reward: Reward? = null,
    /** Scenes where the proposal was kept as it is. */
    val agreed: Int = 0,
    /** Scenes ready to be shown, the current one first. */
    val waiting: List<Advice> = emptyList(),
    /** Put aside: they come back once there is nothing else. */
    val later: List<Advice> = emptyList(),
    val answered: Int = 0,
    /** What the person changed, by first photo of the scene; the others keep the proposal. */
    val changes: Map<String, Set<String>> = emptyMap(),
    /** Scenes validated in one go. */
    val seriesSize: Int = TriViewModel.SERIES_SIZES[1],
    val canGoBack: Boolean = false,
    val finished: Boolean = false,
    val connectionLost: Boolean = false,
    /** The phone refused to keep the last answers. */
    val notSaved: Boolean = false,
    val scores: Map<Confidence, Score> = emptyMap(),
    val order: Order = Order.RECENT,
    /** A newer version of the app, and what is being done with it. */
    val update: Update? = null,
    /** Option: look for updates; null when this build has none. */
    val checkUpdates: Boolean? = null,
    /** The last look for updates, when the person asked for it. */
    val updateSearch: UpdateSearch? = null,
    /** Option: what is not kept goes to the trash of Immich, else this is only a trial. */
    val trash: Boolean = false,
    /** Days in the trash; null until the server tells it. */
    val trashDays: Int? = null,
    /** The person wants the trash, and must sign in once more for that. */
    val asksTrash: Boolean = false,
    val trashTrouble: TrashTrouble? = null,
    /** Answers that Immich does not know yet, photos in its trash, and photos put aside during the trial. */
    val pending: Int = 0,
    val trashed: Int = 0,
    val aside: Int = 0,
    val tidy: TidyState? = null,
    /** The last photos sent to the trash, for the person who wants one back; null until they are known. */
    val removed: List<Removed>? = null,
    /** Immich did not answer about [removed]. */
    val removedLost: Boolean = false,
    /** Option: the details of the choice are open from the start. */
    val alwaysExplain: Boolean = false,
) {
    val series: List<Advice> get() = waiting.take(seriesSize)

    /** The scenes on screen are put aside, the next ones take their place. */
    fun renewed() = copy(waiting = waiting.drop(seriesSize), later = later + series)

    /** What was put aside, once there is nothing else. */
    fun broughtBack() = if (finished && waiting.isEmpty()) copy(waiting = later, later = emptyList()) else this

    /** Nothing more will join the series. */
    val seriesReady: Boolean get() = waiting.size >= seriesSize || finished || connectionLost

    /** A few scenes are enough to go on: a fast hand does not wait for the others. */
    val canAccept: Boolean get() = seriesReady || waiting.size >= TriViewModel.ENOUGH

    fun kept(scene: Advice): Set<String> = changes[scene.key] ?: scene.chosen
}

/** A photo in the trash, or out of it again. */
data class Removed(
    val id: String,
    val isBack: Boolean = false,
)

enum class UpdateSearch { RUNNING, NONE, FAILED }

/** Nothing goes to the trash meanwhile. */
enum class TrashTrouble {
    /** Turned off on the server, which would delete for good. */
    OFF,

    /** The key lost its rights. */
    REFUSED,
}

data class Update(
    val release: Release,
    val step: Step = Step.READY,
) {
    enum class Step { READY, WORKING, FAILED }
}

internal val Advice.key: String get() = photos.first().id

class TriViewModel(
    application: Application,
    private val connections: Connections,
    private val faces: () -> FaceReader,
) : AndroidViewModel(application) {
    /** The one Android calls. */
    constructor(application: Application) : this(application, ConnectionStore(application), ::ModelFaceReader)

    private val answers = AnswerStore(application)
    private val waiting = WaitingStore(application, installedAt(application))
    private val options = application.getSharedPreferences("options", Context.MODE_PRIVATE)
    private val releases = Releases(BuildConfig.UPDATE_URL)
    private val mutableState = MutableStateFlow(emptyState())
    val state: StateFlow<UiState> = mutableState.asStateFlow()

    private val journal = Journal()
    private var session = answers.load()
    private var analysis: Job? = null
    private var homeJob: Job? = null
    private var saving: Job? = null
    private val visible = MutableStateFlow(true)
    private var listedAt = 0L

    /** What can be taken back, the last one at the end. */
    private val doneSeries = ArrayDeque<List<Advice>>()
    private var link: Connection? = null
    private var sending: Job? = null
    private var removing: Job? = null
    private var updateCheckedAt = 0L
    private var seriesInARow = 0

    /** One write at a time, away from the screen, and not cut short when the app closes. */
    private val writer = CoroutineScope(Dispatchers.IO.limitedParallelism(1))

    var pictures: Pictures? = null
        private set

    private val tidying =
        Tidying(
            viewModelScope,
            awake = { visible.first { it } },
            isTaken = { it in session.answered || it in waitingPhotos() },
        ) {
            log("Cleaning stopped", it)
            if (it is ImmichException && it.status == 401) signedOut()
        }

    /** Spares the battery: nothing is done behind the back of the person, nor long before it is needed. */
    private val pace =
        object : Pace {
            override suspend fun awake() {
                visible.first { it }
                // One thing at a time: the cleaning needs the memory and the network.
                tidying.state.first { it == null }
            }

            override suspend fun hungry() {
                state.first { it.waiting.size < it.seriesSize * 2 }
            }
        }

    init {
        viewModelScope.launch {
            InstallReceiver.failures.collect {
                mutableState.update { it.copy(update = it.update?.copy(step = Update.Step.FAILED)) }
            }
        }
        viewModelScope.launch { tidying.state.collect { tidy -> mutableState.update { it.copy(tidy = tidy) } } }
        checkUpdate()
        val connection = connections.load()
        if (connection != null) {
            start(connection)
        } else if (connections.address != null) {
            mutableState.update { it.copy(problem = ConnectionProblem.SIGN_IN_AGAIN, address = connections.address) }
        }
    }

    fun signIn(
        address: String,
        email: String,
        password: String,
    ) = signIn(byKey = false) { canTrash -> connect(address, email, password, canTrash) }

    /** For who would rather make the key. [apiKey] is empty when the one in use was given more rights in Immich. */
    fun signInWithKey(
        address: String,
        apiKey: String,
    ) {
        val same = link.takeIf { apiKey.isBlank() }
        signIn(byKey = true) { canTrash ->
            // Never the key in use to another address.
            connect(same?.origin ?: address, same?.apiKey ?: apiKey, canTrash)
        }
    }

    private fun signIn(
        byKey: Boolean,
        connect: Connector.(canTrash: Boolean) -> Connection,
    ) {
        if (state.value.signingIn) return
        val canTrash = state.value.asksTrash
        mutableState.update { it.copy(signingIn = true, problem = null, missingRights = emptyList()) }
        // Its key is about to be replaced: a refusal in the meantime would look like a key removed by somebody.
        val before = listOfNotNull(analysis, homeJob, sending)
        before.forEach { it.cancel() }
        viewModelScope.launch {
            before.forEach { it.join() }
            try {
                val connector = Connector("Tri photos - ${Build.MODEL} - ${connections.installation}")
                val connection =
                    withContext(Dispatchers.IO) {
                        connector.connect(canTrash).also(connections::save)
                    }
                options.edit {
                    putBoolean(BY_KEY, byKey)
                    if (canTrash) putBoolean(TRASH, true)
                }
                if (link.let { it != null && it.userId != connection.userId }) forget()
                start(connection)
            } catch (e: ConnectionFailure) {
                log("Sign in failed: ${e.problem}", e)
                mutableState.update { it.copy(signingIn = false, problem = e.problem, missingRights = e.missing) }
                // The one in use before still works.
                if (canTrash) resume()
            }
        }
    }

    private fun resume() {
        val link = link ?: return
        val pictures = pictures ?: return
        analyse(ImmichApi(link.origin, Credential.ApiKey(link.apiKey)), pictures, link.userId)
        send()
    }

    private fun start(connection: Connection) {
        link = connection
        val api = ImmichApi(connection.origin, Credential.ApiKey(connection.apiKey))
        val pictures = Pictures(api).also { pictures = it }
        val found = found()
        doneSeries.clear()
        tidying.close()
        mutableState.value =
            emptyState().copy(
                update = state.value.update,
                trash = options.getBoolean(TRASH, false) && connection.canTrash,
                signedIn = true,
                userName = connection.userName,
            )
        val answered = session.answered
        // Found last time: there is something to do at once.
        val ready = if (found.next.isEmpty() && found.later.isEmpty()) waiting.load() else found

        fun List<Advice>.left() = filter { scene -> scene.photos.none { it.id in answered } }
        refresh { it.copy(waiting = ready.next.left(), later = ready.later.left(), changes = ready.changes) }
        homeJob?.cancel()
        homeJob =
            viewModelScope.launch {
                count(api)
                countEarlier(api)
                if (connection.canTrash) readTrashDays(api)
                remember(api, connection.userId)
            }
        analyse(api, pictures, connection.userId)
        send()
    }

    private suspend fun readTrashDays(api: ImmichApi) {
        try {
            val days = withContext(Dispatchers.IO) { api.trashDays() }
            mutableState.update {
                it.copy(
                    trashDays = days,
                    trashTrouble =
                        if (days ==
                            null
                        ) {
                            TrashTrouble.OFF
                        } else {
                            null
                        },
                )
            }
        } catch (e: IOException) {
            log("Trash not read", e)
        }
    }

    fun setTrash(on: Boolean) {
        if (on && link?.canTrash != true) {
            mutableState.update { it.copy(asksTrash = true, address = link?.origin, problem = null) }
            return
        }
        options.edit { putBoolean(TRASH, on) }
        mutableState.update { it.copy(trash = on) }
        if (on) send()
    }

    fun forgetTrash() = mutableState.update { it.copy(asksTrash = false, problem = null) }

    /** The answers of the trial are done for real too. */
    fun applyTrial() {
        if (!state.value.trash) return
        save(session.copy(answers = session.answers.map { it.copy(real = true) }))
        refresh { it }
        send()
    }

    /**
     * Tells Immich what was decided, one scene at a time, and starts again for as long as it takes: what is not done yet
     * is saved with the answers.
     */
    private fun send() {
        val link = link ?: return
        if (sending?.isActive == true || session.pending == 0) return
        val trash = trash() ?: return
        sending =
            viewModelScope.launch {
                var rest = FIRST_REST
                while (session.pending > 0) {
                    try {
                        sendNext(trash)
                        rest = FIRST_REST
                        continue
                    } catch (e: TrashOffException) {
                        log("Nothing sent to the trash", e)
                        mutableState.update { it.copy(trashTrouble = TrashTrouble.OFF) }
                        return@launch
                    } catch (e: ImmichException) {
                        log("Decision not applied", e)
                        if (e.status == 401) return@launch signedOut()
                        if (e.status == 403) return@launch refused(link)
                    } catch (e: IOException) {
                        log("Decision not applied", e)
                    }
                    delay(rest)
                    visible.first { it }
                    rest = minOf(rest * 2, LONGEST_REST)
                }
            }
    }

    private suspend fun sendNext(trash: Trash) {
        // First of all: the same photos may have been decided again since.
        val back = session.undone.firstOrNull()
        if (back != null) {
            withContext(Dispatchers.IO) { trash.undo(Decision(back.kept, back.spare)) }
            note("Undone: ${back.spare.size}")
            save(session.copy(undone = session.undone.drop(1)))
        } else {
            val answer = session.answers.first { it.isWaiting }
            val done = withContext(Dispatchers.IO) { trash.apply(answer.decision) }
            note("Applied: ${done.trashed.size} in the trash, ${done.spared} spared, ${answer.kept.size} kept")
            save(session.applied(answer, done.trashed.size))
        }
        refresh { it.copy(trashTrouble = null) }
    }

    /** The key was removed in Immich. */
    private fun signedOut() {
        analysis?.cancel()
        removing?.cancel()
        tidying.close()
        connections.clear()
        mutableState.value = emptyState().copy(update = state.value.update, problem = ConnectionProblem.REFUSED)
    }

    private fun refused(refused: Connection) {
        val lesser = refused.copy(canTrash = false)
        link = lesser
        connections.save(lesser)
        mutableState.update { it.copy(trash = false, trashTrouble = TrashTrouble.REFUSED) }
    }

    /** Not at each return to the app; [asked]: the person wants an answer now. */
    fun checkUpdate(asked: Boolean = false) {
        if (state.value.checkUpdates != true || state.value.update != null) return
        updateCheckedAt = SystemClock.elapsedRealtime()
        if (asked) mutableState.update { it.copy(updateSearch = UpdateSearch.RUNNING) }
        viewModelScope.launch {
            val result =
                try {
                    val release = withContext(Dispatchers.IO) { releases.newerThan(BuildConfig.VERSION_NAME) }
                    mutableState.update { it.copy(update = release?.let(::Update)) }
                    UpdateSearch.NONE
                } catch (e: IOException) {
                    log("No update found", e)
                    UpdateSearch.FAILED
                }
            if (asked) mutableState.update { it.copy(updateSearch = result) }
        }
    }

    /** Downloads, checks and installs; Android then closes the app. */
    fun update() {
        val update = state.value.update ?: return
        if (update.step == Update.Step.WORKING) return
        mutableState.update { it.copy(update = update.copy(step = Update.Step.WORKING)) }
        viewModelScope.launch {
            val done = withContext(Dispatchers.IO) { install(update.release) }
            if (!done) mutableState.update { it.copy(update = update.copy(step = Update.Step.FAILED)) }
        }
    }

    private fun install(release: Release): Boolean {
        // Private to the app: nobody can swap it between the check and the installation.
        val file = File(getApplication<Application>().noBackupFilesDir, "update.apk")
        return try {
            releases.download(release, file)
            val installer = ApkInstaller(getApplication())
            val refusal = installer.refusal(file, release.version)
            if (refusal == null) installer.install(file) else log("Update refused: $refusal", null)
            refusal == null
        } catch (e: IOException) {
            log("Update failed", e)
            false
        } finally {
            if (!file.delete()) log("Update file not removed", null)
        }
    }

    fun setCheckUpdates(on: Boolean) {
        options.edit { putBoolean(CHECK_UPDATES, on) }
        mutableState.update { it.copy(checkUpdates = on, update = null) }
        checkUpdate()
    }

    fun retry() {
        connections.load()?.let(::start)
    }

    private fun analyse(
        api: ImmichApi,
        pictures: Pictures,
        userId: String,
    ) {
        analysis?.cancel()
        listedAt = SystemClock.elapsedRealtime()
        val previous = analysis
        analysis =
            viewModelScope.launch {
                previous?.cancelAndJoin()
                var rest = FIRST_REST
                // The network comes and goes: nobody should have to press a button for that.
                while (!analysed(api, pictures, userId)) {
                    delay(rest)
                    pace.awake()
                    rest = minOf(rest * 2, LONGEST_REST)
                }
            }
    }

    /** False when it is worth another try. */
    private suspend fun analysed(
        api: ImmichApi,
        pictures: Pictures,
        userId: String,
    ): Boolean {
        try {
            compare(api, pictures, userId)
            mutableState.update { it.copy(finished = true, connectionLost = false) }
            bringBack()
            return true
        } catch (e: ImmichException) {
            log("Analysis stopped", e)
            if (e.status == 401) {
                sending?.cancel()
                signedOut()
                return true
            }
            mutableState.update { it.copy(connectionLost = true) }
        } catch (e: IOException) {
            log("Analysis stopped", e)
            mutableState.update { it.copy(connectionLost = true) }
        }
        return false
    }

    /** Only for the home screen, which does without when the network is down. */
    private suspend fun count(api: ImmichApi) {
        try {
            val count = withContext(Dispatchers.IO) { api.count() }
            mutableState.update { it.copy(library = count) }
        } catch (e: IOException) {
            log("Library not counted", e)
        }
    }

    /**
     * What was sorted before the app was installed, or on another phone: Immich remembers it with the tag. Only the photos
     * that were kept: it says nothing of those that are gone.
     */
    private suspend fun countEarlier(api: ImmichApi) {
        val before = session
        // Half done, the two counts would not match.
        if (before.pending > 0) return
        try {
            val tagged = withContext(Dispatchers.IO) { api.findTag(Trash.TAG)?.let(api::countTagged) ?: 0 }
            if (session.pending > 0 || session.tagged != before.tagged) return
            options.edit { putInt(EARLIER, maxOf(0, tagged - before.tagged)) }
            refresh { it }
        } catch (e: IOException) {
            log("Earlier photos not counted", e)
        }
    }

    /** The scenes to sort come first: the memory waits until some are ready. */
    private suspend fun remember(
        api: ImmichApi,
        userId: String,
    ) {
        state.first { it.waiting.isNotEmpty() || it.finished || it.connectionLost }
        try {
            val photo = withContext(Dispatchers.IO) { api.memory(userId, LocalDate.now()) }
            mutableState.update { it.copy(memory = photo) }
        } catch (e: IOException) {
            log("No memory", e)
        }
    }

    private suspend fun compare(
        api: ImmichApi,
        pictures: Pictures,
        userId: String,
    ) {
        val start = SystemClock.elapsedRealtime()
        // Loaded at the first face: most starts need none.
        val reader by lazy(faces)
        // For the log, so that a phone where this is slow can be told: read by one thread at a time.
        var faceCount = 0
        var faceTime = 0L
        val timed =
            FaceReader { image, box ->
                val before = SystemClock.elapsedRealtime()
                reader.read(image, box).also {
                    faceCount++
                    faceTime += SystemClock.elapsedRealtime() - before
                }
            }
        // Going through a library of 55 000 photos takes 40 seconds: not at each start when there is enough to do.
        val age = System.currentTimeMillis() - options.getLong(LISTED_AT, 0)
        if (age in 0..LISTING_REST) pace.hungry()
        pace.awake()
        Simulation(api, userId, pictures, timed, pace)
            .run(state.value.order, session.answered + waitingPhotos(), session.nothing) { photos ->
                withContext(Dispatchers.Main) { onListed(photos) }
            }.collect {
                val time = SystemClock.elapsedRealtime() - start
                note(
                    "$time ms: ${it.photoIds.size} compared, ${it.scenes.size} found, ${it.listed} listed, " +
                        "$faceCount faces in $faceTime ms, ${memory()} MB" +
                        (if (it.allRead) "" else ", some unreadable") +
                        it.apart.entries.joinToString("") { (why, count) -> ", $count apart: $why" },
                )
                it.mistake?.let { mistake -> log("Group left out", mistake) }
                onCompared(it)
            }
    }

    private fun waitingPhotos(): Set<String> {
        val now = state.value
        return (now.waiting + now.later).flatMapTo(HashSet()) { scene -> scene.photos.map { it.id } }
    }

    /** What waits since the last time may hold photos that were removed in the meantime. */
    private fun onListed(photos: List<Photo>) {
        options.edit { putLong(LISTED_AT, System.currentTimeMillis()) }
        val sized = session.sized(photos)
        if (sized !== session) {
            save(sized)
            refresh { it }
        }
        val library = photos.mapTo(HashSet()) { it.id }
        val now = state.value
        val gone = (now.waiting + now.later).filterTo(HashSet()) { scene -> scene.photos.any { it.id !in library } }
        if (gone.isEmpty()) return
        mutableState.update {
            it.copy(
                waiting = it.waiting - gone,
                later = it.later - gone,
                changes = it.changes - gone.mapTo(HashSet()) { scene -> scene.key },
            )
        }
        saveWaiting()
    }

    private fun onCompared(result: Compared) {
        if (state.value.connectionLost) mutableState.update { it.copy(connectionLost = false) }
        if (result.scenes.isEmpty()) {
            if (result.allRead) saveSoon(session.copy(nothing = session.nothing + result.photoIds))
            return
        }
        // The cleaning may have been quicker.
        val answered = session.answered
        val left = result.scenes.filter { scene -> scene.photos.none { it.id in answered } }
        mutableState.update { it.copy(waiting = it.waiting + left) }
        saveWaiting()
    }

    fun onStart() {
        visible.value = true
        // The phone may have been left on the home screen since yesterday.
        if (LocalDate.now() != state.value.today) refresh { it }
        // The server may be right again.
        send()
        if (SystemClock.elapsedRealtime() - updateCheckedAt > UPDATE_REST) checkUpdate()
    }

    fun onStop() {
        visible.value = false
        pictures?.forgetScreen()
        if (saving?.isActive == true) save(session)
    }

    private fun emptyState() =
        UiState(
            alwaysExplain = options.getBoolean(ALWAYS_EXPLAIN, false),
            seriesSize = options.getInt(SERIES_SIZE, SERIES_SIZES[1]),
            checkUpdates = if (BuildConfig.UPDATE_URL.isEmpty()) null else options.getBoolean(CHECK_UPDATES, true),
            byKey = options.getBoolean(BY_KEY, false),
            order = Order.entries.firstOrNull { it.name == options.getString(ORDER, null) } ?: Order.RECENT,
        )

    fun setSeriesSize(size: Int) {
        options.edit { putInt(SERIES_SIZE, size) }
        mutableState.update { it.copy(seriesSize = size) }
    }

    fun setOrder(order: Order) {
        if (order == state.value.order) return
        options.edit { putString(ORDER, order.name) }
        // The next ones must follow the new order.
        waiting.clear()
        mutableState.update { it.copy(waiting = emptyList(), later = emptyList(), changes = emptyMap()) }
        saveWaiting()
        retry()
    }

    fun setAlwaysExplain(on: Boolean) {
        options.edit { putBoolean(ALWAYS_EXPLAIN, on) }
        mutableState.update { it.copy(alwaysExplain = on) }
    }

    fun change(
        scene: Advice,
        kept: Set<String>,
    ) {
        mutableState.update { it.copy(changes = it.changes + (scene.key to kept)) }
        saveWaiting()
    }

    /** OK for the whole series on screen. */
    fun accept(series: List<Advice>) {
        val now = state.value
        // Those still there: a second touch counts for nothing, and a scene removed meanwhile does not block the others.
        val waitingKeys = now.waiting.mapTo(HashSet()) { it.key }
        val shown = series.filter { it.key in waitingKeys }
        note("OK for ${series.size}, ${shown.size} there, ${now.waiting.size} waiting")
        if (shown.isEmpty()) return
        val today = LocalDate.now().toEpochDay()
        val given = shown.map { SavedAnswer(it, now.kept(it), opened = it.key in now.changes, today, now.trash) }
        save(session.copy(answers = session.answers + given))
        doneSeries += shown
        if (doneSeries.size > UNDO) doneSeries.removeFirst()
        val keys = shown.mapTo(HashSet()) { it.key }
        refresh { it.copy(waiting = it.waiting.filter { scene -> scene.key !in keys }, canGoBack = true) }
        mutableState.update { it.copy(reward = reward(now, it, shown)) }
        bringBack()
        saveWaiting()
        send()
    }

    private fun reward(
        before: UiState,
        after: UiState,
        series: List<Advice>,
    ): Reward {
        seriesInARow++
        // Among the best of each scene, the one with the highest score.
        val best =
            series
                .filter { it.best.id in before.kept(it) }
                .maxByOrNull { it.details[it.best.id]?.score ?: 0.0 }
                ?.best
        return Reward(
            run = seriesInARow,
            photos = after.sorted - before.sorted,
            spareBytes = after.spareBytes - before.spareBytes,
            best = best,
            sorted = after.sorted,
            goal = reached(before.sorted, after.sorted),
            trophies = after.trophies - before.trophies,
        )
    }

    fun rewardSeen() = mutableState.update { it.copy(reward = null) }

    /** Other scenes than those on screen, which are put aside, and the photos added since the last listing. */
    fun renew() {
        mutableState.update { it.renewed() }
        saveWaiting()
        val now = SystemClock.elapsedRealtime()
        // Not at each touch: listing a large library takes a while, and would never reach the end.
        if (state.value.finished || now - listedAt > LISTING_AGE) {
            mutableState.update { it.copy(finished = false) }
            retry()
        }
    }

    private fun bringBack() = mutableState.update { it.broughtBack() }

    fun goBack() {
        val series = doneSeries.removeLastOrNull() ?: return
        save(session.without(series.map { scene -> scene.photos.mapTo(HashSet()) { it.id } }))
        refresh { it.copy(waiting = series + it.waiting, canGoBack = doneSeries.isNotEmpty(), reward = null) }
        saveWaiting()
        send()
    }

    fun tidy(clutter: Clutter) {
        val link = link ?: return
        val pictures = pictures ?: return
        if (!state.value.trash) return
        val api = ImmichApi(link.origin, Credential.ApiKey(link.apiKey))
        tidying.open(clutter, Cleaning(api, link.userId, pictures)) { api.findTag(Trash.TAG) }
    }

    fun leaveTidy() = tidying.close()

    fun keepTidy(id: String) = tidying.toggle(id)

    /** OK for the page of the cleaning: each photo is an answer of its own, one that fails does not hold the others. */
    fun acceptTidy(page: List<Photo>) {
        val clutter = state.value.tidy?.clutter ?: return
        val (photos, kept) = tidying.accept(page) ?: return
        note("Cleaning $clutter: ${photos.size} seen, ${kept.size} kept")
        val today = LocalDate.now().toEpochDay()
        save(session.copy(answers = session.answers + photos.map { SavedAnswer(it, it.id in kept, clutter, today) }))
        refresh { it }
        send()
    }

    fun backTidy() {
        val page = tidying.goBack() ?: return
        save(session.without(page.map { setOf(it.id) }))
        refresh { it }
        send()
    }

    /** Those that Immich still has: it empties its trash by itself. */
    fun showRemoved() {
        val trash = trash() ?: return
        mutableState.update { it.copy(removed = null, removedLost = false) }
        removing?.cancel()
        removing =
            viewModelScope.launch {
                try {
                    val ids = withContext(Dispatchers.IO) { trash.stillThere(session.lastTrashed(REMOVED)) }
                    mutableState.update { it.copy(removed = ids.map(::Removed)) }
                } catch (e: IOException) {
                    log("Trash not read", e)
                    mutableState.update { it.copy(removedLost = true) }
                }
            }
    }

    fun recover(id: String) {
        val trash = trash() ?: return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { trash.recover(id) }
                note("Recovered: 1")
                save(session.recovered(id))
                refresh {
                    it.copy(
                        removed = it.removed?.map { photo -> if (photo.id == id) photo.copy(isBack = true) else photo },
                        removedLost = false,
                    )
                }
            } catch (e: IOException) {
                log("Not recovered", e)
                mutableState.update { it.copy(removedLost = true) }
            }
        }
    }

    private fun trash(): Trash? =
        link?.takeIf { it.canTrash }?.let {
            Trash(ImmichApi(it.origin, Credential.ApiKey(it.apiKey)), it.userId)
        }

    @Throws(IOException::class)
    suspend fun report(): Intent {
        val now = session
        return withContext(Dispatchers.IO) {
            Report.intent(getApplication(), Report.of(getApplication(), now, journal))
        }
    }

    fun signOut() {
        analysis?.cancel()
        homeJob?.cancel()
        sending?.cancel()
        removing?.cancel()
        tidying.close()
        connections.clear()
        options.edit { remove(TRASH) }
        forget()
        link = null
        pictures = null
        mutableState.value = emptyState().copy(update = state.value.update)
    }

    /** What was sorted belongs to one account. */
    private fun forget() {
        saving?.cancel()
        session = Session(rules = AnswerStore.RULES)
        options.edit { remove(EARLIER) }
        seriesInARow = 0
        doneSeries.clear()
        mutableState.update { it.copy(waiting = emptyList(), later = emptyList(), changes = emptyMap()) }
        writer.launch {
            answers.clear()
            waiting.clear()
        }
    }

    private fun refresh(change: (UiState) -> UiState) {
        val today = LocalDate.now()
        mutableState.update {
            change(it).copy(
                answered = session.scenes.size,
                sorted = session.answered.size + options.getInt(EARLIER, 0),
                spare = session.answers.flatMapTo(HashSet()) { answer -> answer.spare }.size,
                spareBytes = session.spareBytes,
                today = today,
                week = session.week(today.toEpochDay()),
                run = session.run(today.toEpochDay()),
                trophies = Trophy.of(session),
                agreed = session.agreed,
                scores = scores(),
                pending = session.pending,
                trashed = session.trashed,
                aside = session.aside,
            )
        }
    }

    /** Types and status codes only: messages may hold the address of the home server. */
    private fun log(
        what: String,
        cause: Throwable?,
    ) {
        fun describe(error: Throwable): String {
            val status = (error as? ImmichException)?.status?.let { " $it" }.orEmpty()
            val causes = listOfNotNull(error.cause) + error.suppressed
            val inside =
                if (causes.isEmpty()) {
                    ""
                } else {
                    causes.joinToString(
                        prefix = " (",
                        postfix = ")",
                    ) { describe(it) }
                }
            return error.javaClass.simpleName + status + inside
        }
        val line = what + cause?.let { ": " + describe(it) }.orEmpty()
        Log.w(TAG, line)
        journal.add(line)
    }

    private fun note(line: String) {
        Log.i(TAG, line)
        journal.add(line)
    }

    private fun memory() = Runtime.getRuntime().run { (totalMemory() - freeMemory()) / (1024 * 1024) }

    private fun scores() = Evaluation.score(session.scenes.map { it.toAnswer() })

    /** For what is found while comparing, group after group: the file is not written each time. */
    private fun saveSoon(next: Session) {
        session = next
        if (saving?.isActive == true) return
        saving =
            viewModelScope.launch {
                delay(SAVE_DELAY)
                save(session)
            }
    }

    private fun save(next: Session) {
        session = next
        saving?.cancel()
        writer.launch {
            try {
                answers.save(next)
                if (state.value.notSaved) mutableState.update { it.copy(notSaved = false) }
            } catch (e: IOException) {
                log("Answers not saved", e)
                mutableState.update { it.copy(notSaved = true) }
            }
        }
    }

    /** Changes with each update, even between test versions that share a number. */
    private fun installedAt(application: Application) =
        application.packageManager
            .getPackageInfo(application.packageName, 0)
            .lastUpdateTime
            .toString()

    private fun found() = state.value.let { Found(it.waiting, it.later, it.changes) }

    private fun saveWaiting() {
        val found = found()
        writer.launch {
            try {
                waiting.save(found)
            } catch (e: IOException) {
                log("Waiting scenes not saved", e)
            }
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

        private const val FIRST_REST = 5_000L
        private const val LONGEST_REST = 60_000L

        /** After this long, new photos may have reached the library. */
        private const val LISTING_AGE = 5 * 60_000L

        /** Meanwhile, what was found last time is shown without looking for new or removed photos. */
        private const val LISTING_REST = 12 * 3_600_000L
        private const val LISTED_AT = "listedAt"
        private const val SAVE_DELAY = 5_000L
        private const val SERIES_SIZE = "seriesSize"
        private const val ORDER = "order"
        private const val UPDATE_REST = 12 * 3_600_000L
        private const val TRASH = "trash"
        private const val BY_KEY = "byKey"

        /** Photos sorted that the answers of this phone do not tell. */
        private const val EARLIER = "earlier"

        /** Enough to repair a mistake of the day; the rest is in Immich. */
        private const val REMOVED = 30
        private const val CHECK_UPDATES = "checkUpdates"
        private const val ALWAYS_EXPLAIN = "alwaysExplain"
        private const val TAG = "TriPhotos"
    }
}
