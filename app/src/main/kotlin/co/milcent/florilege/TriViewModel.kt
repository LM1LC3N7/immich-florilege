package co.milcent.florilege

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.Confidence
import co.milcent.florilege.engine.Evaluation
import co.milcent.florilege.engine.FaceReader
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.engine.Score
import co.milcent.florilege.faces.ModelFaceReader
import co.milcent.florilege.immich.Album
import co.milcent.florilege.immich.Asset
import co.milcent.florilege.immich.Bin
import co.milcent.florilege.immich.Cleaning
import co.milcent.florilege.immich.Clutter
import co.milcent.florilege.immich.Compared
import co.milcent.florilege.immich.Connection
import co.milcent.florilege.immich.ConnectionFailure
import co.milcent.florilege.immich.ConnectionProblem
import co.milcent.florilege.immich.Connector
import co.milcent.florilege.immich.Credential
import co.milcent.florilege.immich.Decision
import co.milcent.florilege.immich.ImmichApi
import co.milcent.florilege.immich.ImmichException
import co.milcent.florilege.immich.ImmichSource
import co.milcent.florilege.immich.LibraryCount
import co.milcent.florilege.immich.Order
import co.milcent.florilege.immich.Pace
import co.milcent.florilege.immich.PhotoSource
import co.milcent.florilege.immich.Selection
import co.milcent.florilege.immich.Server
import co.milcent.florilege.immich.Simulation
import co.milcent.florilege.immich.Sso
import co.milcent.florilege.immich.Trash
import co.milcent.florilege.immich.TrashOffException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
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
import java.util.concurrent.ConcurrentHashMap

/** How a person signs in. */
enum class Way { PASSWORD, SSO, KEY }

data class UiState(
    val signedIn: Boolean = false,
    val signingIn: Boolean = false,
    val problem: ConnectionProblem? = null,
    /** Rights that the key given by the person lacks. */
    val missingRights: List<String> = emptyList(),
    /** Of the last connection. */
    val way: Way = Way.PASSWORD,
    /** To be opened in the browser, once. */
    val ssoPage: String? = null,
    /** Known from an earlier connection. */
    val address: String? = null,
    /** The Immich to sign in to, once found; before, its address is asked. */
    val server: Server? = null,
    val userName: String = "",
    val library: LibraryCount? = null,
    /** An old photo for the home screen. */
    val memory: Photo? = null,
    /** Photos of the validated scenes, and those among them that were not kept. */
    val sorted: Int = 0,
    val spare: Int = 0,
    val spareBytes: Long = 0,
    val today: LocalDate = LocalDate.now(),
    /** Outside, when it is known: only for the drawings. */
    val season: Season? = null,
    /** Photos sorted on each of the last seven days, [today] at the end. */
    val week: List<Int> = emptyList(),
    /** Days in a row with some sorting. */
    val run: Int = 0,
    val trophies: Set<Trophy> = emptySet(),
    /** 0..1 for each trophy. */
    val towards: Map<Trophy, Float> = emptyMap(),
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
    /** The album being sorted was removed in Immich: this is the whole library again. */
    val albumGone: Boolean = false,
    /** The first scenes were put aside: they are not lost. */
    val tellsLater: Boolean = false,
    /** Something that was asked for could not be done. */
    val mishap: Mishap? = null,
    /** The phone refused to keep the last answers. */
    val notSaved: Boolean = false,
    val scores: Map<Confidence, Score> = emptyMap(),
    val order: Order = Order.SURPRISE,
    /** A newer version of the app, and what is being done with it. */
    val update: Update? = null,
    /** Option: look for updates; null when this build has none. */
    val checkUpdates: Boolean? = null,
    /** The last look for updates, when the person asked for it. */
    val updateSearch: UpdateSearch? = null,
    /** Option: what is not kept goes to the trash of Immich, else this is only a trial. */
    val trash: Boolean = false,
    /** What the login proposes: the trash, unless the person did without it the last time. */
    val wantsTrash: Boolean = true,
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
    val phone: PhoneState = PhoneState(),
    /** The part of the library being sorted; null for all of it. */
    val selection: Selection? = null,
    /** To choose from; null until they are known. */
    val albums: List<Album>? = null,
    val albumsLost: Boolean = false,
    /** Photos taken each year, when it is known. */
    val years: Map<Int, Int>? = null,
    /** Albums left out of [albums]: nothing to sort there until Immich changes them. */
    val albumsDone: Int = 0,
    /** The last photos sent to the trash, for the person who wants one back; null until they are known. */
    val removed: List<Removed>? = null,
    /** Immich did not answer about [removed]. */
    val removedLost: Boolean = false,
    /** Option: the details of the choice are open from the start. */
    val alwaysExplain: Boolean = false,
    /** Option: small animals come by now and then. */
    val visits: Boolean = true,
    /** On its way, until it was seen. */
    val visitor: Visitor? = null,
    /** Times each one was met. */
    val met: Map<Visitor, Int> = emptyMap(),
    /** The photos of the phone are sorted, without Immich. */
    val isLocal: Boolean = false,
    /** They are to be linked to Immich: the login is on screen. */
    val asksImmich: Boolean = false,
    /** Put aside before the phone was linked to Immich, and still in there. */
    val leftovers: Int = 0,
    /** What Android is about to be asked for, once the person knows why. */
    val asking: Ask? = null,
    /** Android said no to it. */
    val isRefused: Boolean = false,
    /** Photos compared since the app was opened. */
    val looked: Int = 0,
    /** Of them, those since the last scene that was found. */
    val lookedInVain: Int = 0,
    /** The first search goes on when the app is left. */
    val goesOn: Boolean = false,
    /** Android shows the notifications of the app. */
    val canTell: Boolean = false,
) {
    /** The nearest first: something to win soon. */
    val nextTrophies: List<Trophy> get() =
        (Trophy.entries - trophies).sortedByDescending { towards[it] ?: 0f }.take(3)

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

/** Told in a dialog: a touch always shows something. */
enum class Mishap(
    val text: Int,
) {
    NO_ROOM(R.string.mishap_room),
    NO_SETTINGS(R.string.mishap_settings),
    NO_BROWSER(R.string.mishap_browser),
}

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
    private val gallery: Gallery = PhoneGallery(application),
    private val access: Access = PhoneAccessRights(application),
    private val away: Away = PhoneAway(application),
) : AndroidViewModel(application) {
    /** The one Android calls. */
    constructor(application: Application) : this(application, ConnectionStore(application), ::ModelFaceReader)

    private val answers = AnswerStore(application)
    private val options = application.getSharedPreferences("options", Context.MODE_PRIVATE)
    private val visits = Visits(options)
    private val allWaiting = WaitingStore(application, installedAt(application))

    /** Apart: the scenes of the whole library are still there after a detour. */
    private var selectionWaiting = selectionStore()
    private val waiting get() = if (state.value.selection == null) allWaiting else selectionWaiting
    private val releases = Releases(BuildConfig.UPDATE_URL)
    private val mutableState = MutableStateFlow(emptyState())
    val state: StateFlow<UiState> = mutableState.asStateFlow()

    private val journal = Journal()

    @Volatile
    private var session = answers.load()

    /** What the last write holds. */
    private var written: Session? = null

    /** Photos of the answers too old to be in [session], photos compared without finding a scene, and cleared ones. */
    private val past = PhotoLog(File(application.filesDir, "answered.log"))
    private val compared = PhotoLog(File(application.filesDir, "compared-${AnswerStore.RULES}.log"))
    private val comparedInSelection = PhotoLog(File(application.filesDir, "compared-selection.log"))
    private val cleared by lazy {
        Clutter.entries.associateWith { PhotoLog(File(application.filesDir, "cleared-${it.name.lowercase()}.log")) }
    }
    private var analysis: Job? = null
    private var homeJob: Job? = null
    private val visible = MutableStateFlow(true)
    private var listedAt = 0L
    private var leftAt: Long? = null

    /** What was sorted on the phone, for the day Immich takes over, and those put aside that it still has. */
    private val sums = SortedSums(File(application.filesDir, "sorted-sums.txt"))
    private val leftovers = ConcurrentHashMap.newKeySet<String>()

    /** Goes on once Android has answered. */
    private var afterAsk: (() -> Unit)? = null

    /** What can be taken back, the last one at the end. */
    private val doneSeries = ArrayDeque<List<Advice>>()

    /** The last one, for the person who closed the app a little early. */
    private val lastDone = WaitingStore(application, installedAt(application), "last-done")
    private var isLastRead = false
    private var link: Connection? = null
    private var sending: Job? = null
    private var removing: Job? = null
    private var searchingPhone: Job? = null

    /** Found, and maybe with Android right now. */
    private var move: PhoneMove? = null
    private var isAskingPhone = false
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
            isTaken = { isAnswered(it) || isWaiting(it) },
            cleared = { cleared.getValue(it) },
        ) {
            log("Cleaning stopped", it)
            if (it is ImmichException && it.status == 401) signedOut()
        }

    /** Spares the battery: nothing is done out of sight after the first series, nor long before it is needed. */
    private val pace =
        object : Pace {
            override suspend fun awake() {
                combine(visible, away.isOn) { isVisible, goesOn -> isVisible || goesOn }.first { it }
                // One thing at a time: the cleaning needs the memory and the network.
                tidying.state.first { it == null }
            }

            override suspend fun hungry() {
                state.first { it.waiting.size < it.seriesSize * 2 }
            }
        }

    init {
        // From an earlier version.
        if (session.nothing.isNotEmpty()) {
            compared.add(session.nothing)
            session = session.copy(nothing = emptySet())
        }
        viewModelScope.launch {
            InstallReceiver.failures.collect {
                mutableState.update { it.copy(update = it.update?.copy(step = Update.Step.FAILED)) }
            }
        }
        viewModelScope.launch { tidying.state.collect { tidy -> mutableState.update { it.copy(tidy = tidy) } } }
        viewModelScope.launch { away.isOn.collect { on -> mutableState.update { it.copy(goesOn = on) } } }
        viewModelScope.launch { searchAway() }
        checkUpdate()
        val connection = connections.load()
        if (connection != null) {
            start(connection)
        } else if (isLocal) {
            startPhone()
        } else if (connections.address != null) {
            mutableState.update { it.copy(problem = expired()).at(connections.address) }
        }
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
                    if (isDone) options.edit { putBoolean(SEARCHED, true) }
                    // On disk before Android puts the app to sleep.
                    withContext(writer.coroutineContext) {}
                    away.stop(tell = isDone && now.waiting.isNotEmpty() && !isVisible)
                }
            }
    }

    private fun isFirstSearch(state: UiState) =
        state.signedIn && state.answered == 0 && state.selection == null && !state.finished &&
            state.waiting.size < state.seriesSize && (!state.isLocal || state.phone.canRead) &&
            !options.getBoolean(SEARCHED, false)

    private fun UiState.at(address: String?) = copy(address = address, server = address?.let { Server(it) })

    private fun expired() = if (connections.isExpired) ConnectionProblem.SIGNED_OUT else ConnectionProblem.SIGN_IN_AGAIN

    fun signIn(
        address: String,
        email: String,
        password: String,
        withTrash: Boolean = false,
    ) = signIn(address, Way.PASSWORD, withTrash) { canTrash -> connect(address, email, password, canTrash) }

    /** For who would rather make the key. [apiKey] is empty when the one in use was given more rights in Immich. */
    fun signInWithKey(
        address: String,
        apiKey: String,
        withTrash: Boolean = false,
    ) {
        val same = link.takeIf { apiKey.isBlank() }
        signIn(same?.origin ?: address, Way.KEY, withTrash) { canTrash ->
            // Never the key in use to another address.
            connect(same?.origin ?: address, same?.apiKey ?: apiKey, canTrash)
        }
    }

    private fun signIn(
        address: String,
        way: Way,
        withTrash: Boolean,
        connect: Connector.(canTrash: Boolean) -> Connection,
    ) = reach(address) { signInNow(way, withTrash, connect) }

    /** Asked first: the rest depends on what this Immich accepts. */
    fun findServer(address: String) =
        reach(address) {
            viewModelScope.launch {
                try {
                    val found = withContext(Dispatchers.IO) { connector().find(address) }
                    mutableState.update { it.copy(signingIn = false, address = found.address, server = found) }
                } catch (e: ConnectionFailure) {
                    failed(e)
                }
            }
        }

    /** To type another address. */
    fun forgetServer() = mutableState.update { it.copy(server = null, problem = null) }

    /** Through the browser: first the page to open there, asked to Immich. */
    fun signInWithSso(
        address: String,
        withTrash: Boolean = false,
    ) = reach(address) {
        viewModelScope.launch {
            try {
                val canTrash = withTrash || state.value.asksTrash
                val started = withContext(Dispatchers.IO) { connector().startSso(address, canTrash) }
                sso = SsoUnderWay(started, withTrash)
                mutableState.update { it.copy(ssoPage = started.page) }
            } catch (e: ConnectionFailure) {
                failed(e)
            }
        }
    }

    fun ssoShown(hasBrowser: Boolean) {
        mutableState.update { it.copy(ssoPage = null) }
        if (!hasBrowser) {
            sso = null
            failed(ConnectionFailure(ConnectionProblem.SSO_NO_BROWSER))
        }
    }

    /** What the browser gave back; null when the person closed it. */
    fun ssoAnswered(answer: String?) {
        val underWay = sso
        sso = null
        when {
            answer == null -> {
                mutableState.update { it.copy(signingIn = false) }
            }

            // Android stopped the app meanwhile, and what proves that the answer is for it went away too.
            underWay == null -> {
                failed(ConnectionFailure(ConnectionProblem.REFUSED))
            }

            else -> {
                signInNow(Way.SSO, underWay.withTrash) { canTrash -> finishSso(underWay.sso, answer, canTrash) }
            }
        }
    }

    private class SsoUnderWay(
        val sso: Sso,
        val withTrash: Boolean,
    )

    private var sso: SsoUnderWay? = null

    private fun connector() = Connector("Florilège - ${Build.MODEL} - ${connections.installation}")

    private fun failed(e: ConnectionFailure) {
        log("Sign in failed: ${e.problem}", e)
        mutableState.update {
            it.copy(
                signingIn = false,
                problem = e.problem,
                missingRights = e.missing,
                // Said under the address, where it can be put right.
                server = it.server.takeIf { e.problem !in ADDRESS_PROBLEMS },
            )
        }
    }

    /** Then [go], once Android lets the app speak to that address. */
    private fun reach(
        address: String,
        go: () -> Unit,
    ) {
        if (state.value.signingIn) return
        mutableState.update {
            it.copy(
                signingIn = true,
                problem = null,
                missingRights = emptyList(),
                address = address,
            )
        }
        viewModelScope.launch {
            if (withContext(Dispatchers.IO) { access.canReach(address) }) {
                go()
            } else {
                mutableState.update { it.copy(signingIn = false) }
                ask(Ask.NETWORK) { reach(address, go) }
            }
        }
    }

    private fun signInNow(
        way: Way,
        withTrash: Boolean,
        connect: Connector.(canTrash: Boolean) -> Connection,
    ) {
        val canTrash = withTrash || state.value.asksTrash
        // Its key is about to be replaced: a refusal in the meantime would look like a key removed by somebody.
        val before = listOfNotNull(analysis, homeJob, sending)
        val lastUser = connections.userId
        before.forEach { it.cancel() }
        viewModelScope.launch {
            before.forEach { it.join() }
            try {
                val connection =
                    withContext(Dispatchers.IO) {
                        connector().connect(canTrash).also(connections::save)
                    }
                options.edit {
                    putBoolean(BY_KEY, way == Way.KEY)
                    putBoolean(BY_SSO, way == Way.SSO)
                    putBoolean(TRASH, canTrash)
                }
                if (lastUser != null && lastUser != connection.userId) forget()
                if (isLocal) leavePhone()
                start(connection)
            } catch (e: ConnectionFailure) {
                failed(e)
                // The one in use before still works.
                resume()
            }
        }
    }

    private fun resume() {
        if (pictures == null || (link == null && !isLocal)) return
        analyse()
        send()
    }

    private val isLocal get() = options.getBoolean(LOCAL, false)

    private fun api(link: Connection) = ImmichApi(link.origin, Credential.ApiKey(link.apiKey))

    /** Where the photos are now; null when nobody is signed in. */
    private fun source(): PhotoSource? =
        if (isLocal) {
            PhoneSource(
                gallery,
            )
        } else {
            link?.let { ImmichSource(api(it), it.userId, isSorted = ::isSortedOnPhone) }
        }

    private fun isSortedOnPhone(asset: Asset): Boolean {
        if (sums.isEmpty) return false
        val isKept = asset.checksum?.let(sums::isKept) ?: return false
        if (!isKept) leftovers += asset.id
        return true
    }

    private fun start(connection: Connection) {
        link = connection
        val api = api(connection)
        open(connection.userName, options.getBoolean(TRASH, false) && connection.canTrash, ServerFrames(api)) {
            count()
            countEarlier(api)
            if (connection.canTrash) readTrashDays(api)
        }
        viewModelScope.launch {
            val canReach = withContext(Dispatchers.IO) { access.canReach(connection.origin) }
            if (!canReach && link == connection) ask(Ask.NETWORK, ::retry)
        }
    }

    /** Without Immich: the photos of this phone, which has a trash of its own. */
    fun usePhone() {
        if (gallery.canRead) {
            options.edit {
                putBoolean(LOCAL, true)
                // Chosen for Immich, another time.
                remove(TRASH)
            }
            startPhone()
        } else {
            ask(Ask.PHOTOS, ::usePhone)
        }
    }

    private fun startPhone() {
        link = null
        open("", options.getBoolean(TRASH, true), PhoneFrames(gallery)) { count() }
        if (gallery.canRead) mutableState.update { it.copy(trashDays = PHONE_TRASH_DAYS) }
    }

    /** What was sorted counts for ever; the photos have other names in Immich, which knows them by their content. */
    private fun leavePhone() {
        listOfNotNull(analysis, homeJob, sending, searchingPhone, removing).forEach { it.cancel() }
        move = null
        isAskingPhone = false
        doneSeries.clear()
        save(session.settled())
        options.edit {
            remove(LOCAL)
            remove(SELECTION)
            remove(DONE_ALBUMS)
            remove(LISTED_AT)
        }
        allWaiting.clear()
        selectionWaiting.clear()
        selectionWaiting = selectionStore()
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

    /** Those put aside on the phone go to the trash of Immich too, or stay there for good. */
    fun followLeftovers(toTrash: Boolean) {
        val trash = trash() ?: return
        val ids = leftovers.toSet()
        mutableState.update { it.copy(leftovers = 0) }
        viewModelScope.launch {
            try {
                ids.chunked(LEFTOVERS).forEach { some ->
                    val decision =
                        if (toTrash) Decision(emptySet(), some.toSet()) else Decision(some.toSet(), emptySet())
                    val done = withContext(Dispatchers.IO) { trash.apply(decision) }
                    note("Leftovers: ${done.trashed.size} in the trash of ${some.size}")
                    leftovers -= some.toSet()
                }
            } catch (e: TrashOffException) {
                log("Leftovers not applied", e)
                mutableState.update { it.copy(trashTrouble = TrashTrouble.OFF, leftovers = leftovers.size) }
            } catch (e: IOException) {
                log("Leftovers not applied", e)
                mutableState.update { it.copy(leftovers = leftovers.size) }
            }
        }
    }

    /** The person is told why first; [then] comes once Android agreed. */
    fun ask(
        what: Ask,
        then: (() -> Unit)? = null,
    ) {
        afterAsk = then
        mutableState.update { it.copy(asking = what, isRefused = false) }
    }

    /** Not now: nothing else changes. */
    fun forgetAsk() {
        afterAsk = null
        mutableState.update { it.copy(asking = null, isRefused = false) }
    }

    /** Android has answered, or the person is back from its settings. */
    fun asked(isAnswer: Boolean = true) {
        val what = state.value.asking ?: return
        viewModelScope.launch {
            val address = state.value.address ?: link?.origin
            val isAllowed =
                when (what) {
                    Ask.PHOTOS -> gallery.canRead
                    Ask.MANAGE -> gallery.canManage
                    Ask.INSTALL -> access.canInstall
                    Ask.NOTIFY -> access.canTell
                    Ask.NETWORK -> withContext(Dispatchers.IO) { address == null || access.canReach(address) }
                }
            if (state.value.asking != what) return@launch
            if (isAllowed) {
                val then = afterAsk
                forgetAsk()
                mutableState.update { it.copy(phone = phoneState(), canTell = access.canTell) }
                then?.invoke()
            } else if (isAnswer) {
                mutableState.update { it.copy(isRefused = true) }
            }
        }
    }

    /** The copies on the phone of what leaves Immich. */
    fun allowPhone() {
        if (!gallery.canRead) return ask(Ask.PHOTOS, ::allowPhone)
        setPhone(true)
    }

    /**
     * The person is ready for the question of Android. The second time, they know how it is: that is when not being asked
     * again makes sense.
     */
    fun answerPhone() {
        val isTold = gallery.canManage || options.getBoolean(MANAGE_TOLD, false)
        if (isTold || !options.getBoolean(CONFIRMED, false)) return sortPhone(asked = true)
        options.edit { putBoolean(MANAGE_TOLD, true) }
        ask(Ask.MANAGE) { sortPhone(asked = true) }
    }

    private fun open(
        userName: String,
        withTrash: Boolean,
        frames: Frames,
        count: suspend () -> Unit,
    ) {
        pictures = Pictures(frames)
        val found = found()
        val last = lastSeries()
        doneSeries.clear()
        if (last.isNotEmpty()) doneSeries += last
        tidying.close()
        mutableState.value =
            emptyState().copy(
                update = state.value.update,
                trash = withTrash,
                signedIn = true,
                // On its way since the app was opened.
                visitor = state.value.visitor,
                userName = userName,
                address = if (isLocal) null else link?.origin,
                canGoBack = last.isNotEmpty(),
                asking = state.value.asking,
            )
        // Found last time: there is something to do at once.
        val ready = if (found.next.isEmpty() && found.later.isEmpty()) waiting.load() else found

        fun List<Advice>.left() = filter { scene -> scene.photos.none { isAnswered(it.id) } }
        refresh { it.copy(waiting = ready.next.left(), later = ready.later.left(), changes = ready.changes) }
        homeJob?.cancel()
        homeJob =
            viewModelScope.launch {
                count()
                remember()
            }
        analyse()
        send()
    }

    /** What was accepted last, today, and still counts. */
    private fun lastSeries(): List<Advice> {
        val last = doneSeries.lastOrNull() ?: if (isLastRead) emptyList() else lastDone.load().next
        isLastRead = true
        val today = LocalDate.now().toEpochDay()
        val answered = session.answers.filter { it.day == today }.mapTo(HashSet()) { it.photos.toSet() }
        return if (last.all { scene -> scene.photos.mapTo(HashSet()) { it.id } in answered }) last else emptyList()
    }

    private fun saveLast() {
        val last = Found(doneSeries.lastOrNull().orEmpty())
        writer.launch {
            try {
                lastDone.save(last)
            } catch (e: IOException) {
                log("Last series not saved", e)
            }
        }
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
        if (on && !isLocal && link?.canTrash != true) {
            mutableState.update { it.copy(asksTrash = true, problem = null).at(link?.origin) }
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
                        if (e.status == 403) return@launch refused()
                    } catch (e: IOException) {
                        log("Decision not applied", e)
                    }
                    delay(rest)
                    visible.first { it }
                    rest = minOf(rest * 2, LONGEST_REST)
                }
                sortPhone()
            }
    }

    private suspend fun sendNext(trash: Bin) {
        // First of all: the same photos may have been decided again since.
        val back = session.undone.firstOrNull()
        if (back != null) {
            withContext(Dispatchers.IO) { trash.undo(Decision(back.kept, back.spare)) }
            note("Undone: ${back.spare.size}")
            save(session.copy(undone = session.undone.drop(1)).onPhone(back.spare, toTrash = false))
        } else {
            val answer = session.answers.first { it.isWaiting }
            val done = withContext(Dispatchers.IO) { trash.apply(answer.decision) }
            note("Applied: ${done.trashed.size} in the trash, ${done.spared} spared, ${answer.kept.size} kept")
            save(session.applied(answer, done.trashed.size).onPhone(done.trashed, toTrash = true))
        }
        refresh { it.copy(trashTrouble = null) }
    }

    private fun Session.onPhone(
        ids: Collection<String>,
        toTrash: Boolean,
    ) = if (isLocal || state.value.phone.on == true) copy(phone = phone + ids.associateWith { toTrash }) else this

    /** Also for what was sorted before; the photos of the phone only follow those of Immich. */
    fun setPhone(on: Boolean) {
        options.edit { putBoolean(PHONE, on) }
        searchingPhone?.cancel()
        move = null
        mutableState.update { it.copy(phone = phoneState()) }
        val gone = if (on) session.answers.filter { it.trashed > 0 }.flatMap { it.spare } else emptyList()
        save(session.copy(phone = emptyMap()).onPhone(gone, toTrash = true))
        sortPhone()
    }

    private fun phoneState() =
        PhoneState(
            // Nowhere else to put them.
            on =
                if (isLocal) {
                    true
                } else if (options.contains(PHONE)) {
                    options.getBoolean(PHONE, false)
                } else {
                    null
                },
            canRead = gallery.canRead,
            canManage = gallery.canManage,
        )

    /** Looks for the copies of what was sorted; [asked]: the person is there to answer Android. */
    fun sortPhone(asked: Boolean = false) {
        val find = finder() ?: return
        val phone = state.value.phone
        if (phone.on != true || !gallery.canRead || searchingPhone?.isActive == true || isAskingPhone) return
        // Already found, and only the person can go on: reading the same files again would change nothing.
        if (move != null && !asked && !gallery.canManage && !isLocal) return
        searchingPhone =
            viewModelScope.launch {
                try {
                    while (session.phone.isNotEmpty()) {
                        visible.first { it }
                        val toTrash = session.phone.values.first()
                        val ids =
                            session.phone
                                .filterValues { it == toTrash }
                                .keys
                                .take(PHONE_BATCH)
                        val found = withContext(Dispatchers.IO) { find(ids, toTrash) }
                        // Nothing to do for the others, unless they were decided again meanwhile.
                        phoneDone(ids - found.found.keys, toTrash)
                        note("On the phone: ${found.photos.size} of ${ids.size}, to the trash: $toTrash")
                        if (found.found.isNotEmpty()) return@launch askPhone(found, asked)
                    }
                    mutableState.update { it.copy(phone = phoneState()) }
                } catch (e: IOException) {
                    // The next OK, or the next return to the app, starts again.
                    log("Copies on the phone not looked for", e)
                }
            }
    }

    /** What to move on the phone, for photos of Immich or of the phone. */
    private fun finder(): ((List<String>, Boolean) -> PhoneMove)? {
        if (isLocal) {
            val bin = PhoneBin(gallery, sums)
            return { ids, toTrash ->
                val answers = session.answers
                bin.move(ids, toTrash) { id -> answers.lastOrNull { id in it.spare }?.kept.orEmpty() }
            }
        }
        val link = link ?: return null
        val api = api(link)
        return PhoneCopies(gallery, link.userId) { id -> api.assetOrNull(id) }::find
    }

    private fun askPhone(
        found: PhoneMove,
        asked: Boolean,
    ) {
        move = found
        val now = phoneState()
        // Android would ask in the middle of the sorting: it waits for the person instead.
        isAskingPhone = asked || now.canManage
        val next =
            if (isAskingPhone) {
                now.copy(request = gallery.request(found.photos, found.toTrash))
            } else {
                now.copy(waiting = found.photos.size, waitingToTrash = found.toTrash)
            }
        mutableState.update { it.copy(phone = next) }
    }

    /** The activity has it: it must not be started twice. */
    fun phoneAsked() = mutableState.update { it.copy(phone = it.phone.copy(request = null)) }

    fun phoneAnswered(isDone: Boolean) {
        isAskingPhone = false
        val done = move ?: return
        move = null
        note("Phone: ${done.photos.size}, done: $isDone")
        if (!isDone) {
            // Refused: offered again on the home screen.
            val waiting = phoneState().copy(waiting = done.photos.size, waitingToTrash = done.toTrash)
            return mutableState.update { it.copy(phone = waiting) }
        }
        if (!gallery.canManage) options.edit { putBoolean(CONFIRMED, true) }
        phoneDone(done.found.keys, done.toTrash)
        refresh { it.copy(phone = phoneState()) }
        sortPhone()
    }

    private fun phoneDone(
        ids: Collection<String>,
        toTrash: Boolean,
    ) = save(session.copy(phone = session.phone.filterNot { (id, way) -> id in ids && way == toTrash }))

    /** The key was removed in Immich. */
    private fun signedOut() {
        searchingPhone?.cancel()
        analysis?.cancel()
        removing?.cancel()
        homeJob?.cancel()
        tidying.close()
        // The address is kept, which few people know, and whose photos these are: what was sorted is theirs.
        connections.expire()
        link = null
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
        val refused = link ?: return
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
        if (!access.canInstall) return ask(Ask.INSTALL, ::update)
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
        if (isLocal) startPhone() else connections.load()?.let(::start)
    }

    private fun analyse() {
        analysis?.cancel()
        listedAt = SystemClock.elapsedRealtime()
        val previous = analysis
        analysis =
            viewModelScope.launch {
                previous?.cancelAndJoin()
                var rest = FIRST_REST
                // The network comes and goes: nobody should have to press a button for that.
                while (!analysed()) {
                    delay(rest)
                    pace.awake()
                    rest = minOf(rest * 2, LONGEST_REST)
                }
            }
    }

    /** False when it is worth another try. */
    private suspend fun analysed(): Boolean {
        try {
            compare(source() ?: return true, pictures ?: return true)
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
            if (e.status == 400 && state.value.selection?.album != null) {
                // The album was removed in Immich.
                viewModelScope.launch {
                    select(null)
                    mutableState.update { it.copy(albumGone = true) }
                }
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
    private suspend fun count() {
        val source = source() ?: return
        try {
            val count = withContext(Dispatchers.IO) { source.count() }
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
            val tagged = withContext(Dispatchers.IO) { api.countTagged(api.sortedTags()) }
            if (session.pending > 0 || session.tagged != before.tagged) return
            options.edit { putInt(EARLIER, maxOf(0, tagged - before.tagged)) }
            refresh { it }
        } catch (e: IOException) {
            log("Earlier photos not counted", e)
        }
    }

    /** The scenes to sort come first: the memory waits until some are ready. */
    private suspend fun remember() {
        val source = source() ?: return
        state.first { it.waiting.isNotEmpty() || it.finished || it.connectionLost }
        try {
            val photo = withContext(Dispatchers.IO) { source.memory(LocalDate.now()) }
            mutableState.update { it.copy(memory = photo) }
        } catch (e: IOException) {
            log("No memory", e)
        }
    }

    private suspend fun compare(
        source: PhotoSource,
        pictures: Pictures,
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
        val selection = state.value.selection
        if (selection == null && !isLocal && age in 0..LISTING_REST) pace.hungry()
        pace.awake()
        val waiting = waitingPhotos()
        val log = comparedNow()
        Simulation(source, pictures, timed, pace, selection)
            .run(state.value.order, { it in waiting || isAnswered(it) }, { it in log }) { photos ->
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

    /** What is alone in an album may have look-alikes outside of it: this says nothing of the whole library. */
    private fun comparedNow() = if (state.value.selection == null) compared else comparedInSelection

    /** Null for the whole library. */
    fun select(selection: Selection?) {
        if (selection == state.value.selection) return
        rememberDone(state.value)
        analysis?.cancel()
        options.edit {
            if (selection == null) remove(SELECTION) else putString(SELECTION, Json.encodeToString(selection))
        }
        selectionWaiting = selectionStore()
        comparedInSelection.clear()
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

    /** An album looked through to its end. Not before it is left: until then the last answers can be undone. */
    private fun rememberDone(now: UiState) {
        val album = now.selection?.album ?: return
        if (!now.finished || now.waiting.isNotEmpty() || now.later.isNotEmpty()) return
        val others = doneAlbums().filterKeys { it != album.id }
        options.edit { putString(DONE_ALBUMS, Json.encodeToString(others + (album.id to album))) }
    }

    /** Photos that leave the album bring nothing new to compare, those that come do. */
    private fun isDone(album: Album): Boolean {
        val done = doneAlbums()[album.id] ?: return false
        return done.updatedAt == album.updatedAt && album.assetCount <= done.assetCount
    }

    private fun doneAlbums(): Map<String, Album> =
        options.getString(DONE_ALBUMS, null)?.let {
            runCatching { Json.decodeFromString<Map<String, Album>>(it) }.getOrNull()
        } ?: emptyMap()

    fun showAlbums() {
        val source = source() ?: return
        mutableState.update { it.copy(albumsLost = false) }
        viewModelScope.launch {
            try {
                val albums = withContext(Dispatchers.IO) { source.albums() }
                // The latest one is the most likely.
                val (done, left) = albums.filter { it.assetCount > 1 }.partition(::isDone)
                val sorted = left.sortedByDescending { it.endDate.orEmpty() }
                mutableState.update { it.copy(albums = sorted, albumsDone = done.size) }
            } catch (e: IOException) {
                log("Albums not read", e)
                mutableState.update { it.copy(albumsLost = true) }
            }
            try {
                val years = withContext(Dispatchers.IO) { source.years() }
                mutableState.update { it.copy(years = years) }
            } catch (e: IOException) {
                // The calendar does without.
                log("Years not read", e)
            }
        }
    }

    /** Of this selection only: what is left of another one is not read. */
    private fun selectionStore() =
        getApplication<Application>().let {
            WaitingStore(it, installedAt(it) + options.getString(SELECTION, null), "waiting-selection")
        }

    private fun selection(): Selection? =
        options.getString(SELECTION, null)?.let { runCatching { Json.decodeFromString<Selection>(it) }.getOrNull() }

    private fun isAnswered(id: String) = id in session.answered || id in past

    private fun isWaiting(id: String) = state.value.run { waiting.any { it.holds(id) } || later.any { it.holds(id) } }

    private fun Advice.holds(id: String) = photos.any { it.id == id }

    private fun waitingPhotos(): Set<String> {
        val now = state.value
        return (now.waiting + now.later).flatMapTo(HashSet()) { scene -> scene.photos.map { it.id } }
    }

    /** What waits since the last time may hold photos that were removed in the meantime. */
    private fun onListed(photos: List<Photo>) {
        if (state.value.selection == null) {
            mutableState.update { it.copy(leftovers = leftovers.size) }
            // Else they would be forgotten until the next listing.
            if (leftovers.isEmpty()) options.edit { putLong(LISTED_AT, System.currentTimeMillis()) }
        }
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
        val count = result.photoIds.size
        mutableState.update {
            it.copy(
                connectionLost = false,
                looked = it.looked + count,
                lookedInVain = if (result.scenes.isEmpty()) it.lookedInVain + count else 0,
            )
        }
        if (result.scenes.isEmpty()) {
            if (result.allRead) {
                val log = comparedNow()
                log.add(result.photoIds)
                writer.launch { write(log) }
            }
            return
        }
        // The cleaning may have been quicker.
        val left = result.scenes.filter { scene -> scene.photos.none { isAnswered(it.id) } }
        mutableState.update { it.copy(waiting = it.waiting + left) }
        saveWaiting()
    }

    fun onStart() {
        visible.value = true
        away.seen()
        mutableState.update { it.copy(canTell = access.canTell) }
        // A short detour through another app is not another opening.
        if (leftAt.let { it == null || SystemClock.elapsedRealtime() - it > VISIT_REST }) welcome(visits.opened())
        // The phone may have been left on the home screen since yesterday.
        if (LocalDate.now() != state.value.today) refresh { it }
        // The server may be right again.
        send()
        // The person may be back from the settings of Android.
        asked(isAnswer = false)
        if (move == null) mutableState.update { it.copy(phone = phoneState()) }
        sortPhone()
        if (SystemClock.elapsedRealtime() - updateCheckedAt > UPDATE_REST) checkUpdate()
    }

    fun onStop() {
        visible.value = false
        leftAt = SystemClock.elapsedRealtime()
        pictures?.forgetScreen()
    }

    private fun emptyState() =
        UiState(
            alwaysExplain = options.getBoolean(ALWAYS_EXPLAIN, false),
            wantsTrash = options.getBoolean(TRASH, true),
            visits = visits.isOn,
            met = visits.met(),
            seriesSize = options.getInt(SERIES_SIZE, SERIES_SIZES[1]),
            checkUpdates = if (BuildConfig.UPDATE_URL.isEmpty()) null else options.getBoolean(CHECK_UPDATES, true),
            way =
                when {
                    options.getBoolean(BY_KEY, false) -> Way.KEY
                    options.getBoolean(BY_SSO, false) -> Way.SSO
                    else -> Way.PASSWORD
                },
            phone = phoneState(),
            goesOn = away.isOn.value,
            canTell = access.canTell,
            selection = selection(),
            isLocal = isLocal,
            order = Order.entries.firstOrNull { it.name == options.getString(ORDER, null) } ?: Order.SURPRISE,
        )

    fun setSeriesSize(size: Int) {
        options.edit { putInt(SERIES_SIZE, size) }
        mutableState.update { it.copy(seriesSize = size) }
    }

    fun setOrder(order: Order) {
        if (order == state.value.order) return
        options.edit { putString(ORDER, order.name) }
        // The next ones must follow the new order; what the person corrected is their work, and stays.
        val kept = found().corrected()
        mutableState.update { it.copy(waiting = kept.next, later = kept.later, changes = kept.changes) }
        saveWaiting()
        if (state.value.selection != null) {
            writer.launch {
                try {
                    allWaiting.save(allWaiting.load().corrected())
                } catch (e: IOException) {
                    log("Waiting scenes not saved", e)
                }
            }
        }
        retry()
    }

    fun setAlwaysExplain(on: Boolean) {
        options.edit { putBoolean(ALWAYS_EXPLAIN, on) }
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
        add(given)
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
        val isFirst = state.value.waiting.isNotEmpty() && !options.getBoolean(LATER_TOLD, false)
        if (isFirst) options.edit { putBoolean(LATER_TOLD, true) }
        mutableState.update { it.renewed().copy(tellsLater = isFirst, albumGone = false) }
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
        saveLast()
        save(session.without(series.map { scene -> scene.photos.mapTo(HashSet()) { it.id } }))
        refresh { it.copy(waiting = series + it.waiting, canGoBack = doneSeries.isNotEmpty(), reward = null) }
        saveWaiting()
        send()
    }

    fun tidy(clutter: Clutter) {
        val source = source() ?: return
        val pictures = pictures ?: return
        if (state.value.trash) tidying.open(clutter, Cleaning(source, pictures))
    }

    fun leaveTidy() = tidying.close()

    fun keepTidy(id: String) = tidying.toggle(id)

    /** OK for the page of the cleaning: each photo is an answer of its own, one that fails does not hold the others. */
    fun acceptTidy(page: List<Photo>) {
        val clutter = state.value.tidy?.clutter ?: return
        val (photos, kept) = tidying.accept(page) ?: return
        note("Cleaning $clutter: ${photos.size} seen, ${kept.size} kept")
        val today = LocalDate.now().toEpochDay()
        add(photos.map { SavedAnswer(it, it.id in kept, clutter, today) })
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
        // Another try: the last failure is no news any more.
        mutableState.update { it.copy(removedLost = false) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { trash.recover(id) }
                note("Recovered: 1")
                save(session.recovered(id).onPhone(listOf(id), toTrash = false))
                // On the phone, only the person can take it back: they are right here.
                sortPhone(asked = isLocal)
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

    /** Kept until the app is closed: the person may go back without sending, then send. */
    private var crash: String? = null

    private fun trash(): Bin? =
        if (isLocal) PhoneBin(gallery, sums) else link?.takeIf { it.canTrash }?.let { Trash(api(it), it.userId) }

    @Throws(IOException::class)
    suspend fun report(): Intent {
        val now = session
        return withContext(Dispatchers.IO) {
            val file = Crash.file(getApplication())
            if (file.exists()) crash = file.readText()
            Report
                .intent(getApplication(), Report.of(getApplication(), now, journal, compared.size, crash))
                .also { file.delete() }
        }
    }

    fun signOut() {
        analysis?.cancel()
        homeJob?.cancel()
        sending?.cancel()
        removing?.cancel()
        searchingPhone?.cancel()
        tidying.close()
        connections.clear()
        options.edit {
            remove(LOCAL)
            remove(TRASH)
            remove(PHONE)
            remove(CONFIRMED)
            remove(MANAGE_TOLD)
            remove(SELECTION)
            remove(DONE_ALBUMS)
        }
        forget()
        link = null
        pictures = null
        mutableState.value = emptyState().copy(update = state.value.update)
    }

    /** What was sorted belongs to one account. */
    private fun forget() {
        move = null
        session = Session(rules = AnswerStore.RULES)
        options.edit {
            remove(EARLIER)
            remove(DONE_ALBUMS)
            remove(SEARCHED)
        }
        seriesInARow = 0
        doneSeries.clear()
        mutableState.update { it.copy(waiting = emptyList(), later = emptyList(), changes = emptyMap()) }
        writer.launch {
            answers.clear()
            allWaiting.clear()
            selectionWaiting.clear()
            lastDone.clear()
            sums.clear()
            leftovers.clear()
            (cleared.values + past + compared + comparedInSelection).forEach { it.clear() }
        }
    }

    private fun refresh(change: (UiState) -> UiState) {
        val today = LocalDate.now()
        mutableState.update {
            change(it).copy(
                answered = session.count,
                sorted = session.sorted + options.getInt(EARLIER, 0),
                spare = session.spare,
                spareBytes = session.spareBytes,
                today = today,
                season = Season.of(today),
                week = session.week(today.toEpochDay()),
                run = session.run(today.toEpochDay()),
                trophies = Trophy.of(session),
                towards = Trophy.entries.associateWith { trophy -> trophy.progress(session) },
                agreed = session.agreed,
                scores = scores(),
                pending = session.pending,
                // On the phone, those that Android was not asked for yet are still there.
                trashed = session.trashed - if (isLocal) session.phone.count { (_, toTrash) -> toTrash } else 0,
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

    private fun add(given: List<SavedAnswer>) = save(session.with(given, past::add))

    private fun write(log: PhotoLog) {
        try {
            log.flush()
        } catch (e: IOException) {
            // Tried again with the next ones.
            log("Photos not noted", e)
        }
    }

    private fun save(next: Session) {
        session = next
        writer.launch {
            // Several decisions in a row are one write.
            val latest = session
            if (latest === written) return@launch
            try {
                // First: the answers no longer tell these photos.
                past.flush()
                answers.save(latest)
                written = latest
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
        val store = waiting
        writer.launch {
            try {
                store.save(found)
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

        /** The first series was found: what follows waits for the person. */
        private const val SEARCHED = "searched"
        private const val LISTED_AT = "listedAt"
        private const val SERIES_SIZE = "seriesSize"
        private const val ORDER = "order"
        private const val UPDATE_REST = 12 * 3_600_000L
        private const val TRASH = "trash"
        private const val BY_KEY = "byKey"
        private const val BY_SSO = "bySso"
        private const val PHONE = "phone"

        /** Android asked once already, and the person said yes. */
        private const val CONFIRMED = "phoneConfirmed"
        private const val MANAGE_TOLD = "manageTold"
        private const val LOCAL = "local"

        /** How long Android keeps what is in its trash. */
        private const val PHONE_TRASH_DAYS = 30

        /** Photos sent to the trash of Immich at once. */
        private const val LEFTOVERS = 100
        private const val SELECTION = "selection"

        /** With other rules, there may be something to compare again. */
        private const val DONE_ALBUMS = "done-albums-${AnswerStore.RULES}"

        /** Photos in one question of Android. */
        private const val PHONE_BATCH = 200

        /** Photos sorted that the answers of this phone do not tell. */
        private const val EARLIER = "earlier"

        /** Enough to repair a mistake of the day; the rest is in Immich. */
        private const val REMOVED = 30
        private const val LATER_TOLD = "laterTold"
        private const val CHECK_UPDATES = "checkUpdates"
        private const val ALWAYS_EXPLAIN = "alwaysExplain"

        /** Away for this long, it is another opening for the visitors. */
        private const val VISIT_REST = 30 * 60_000L
        private const val TAG = "Florilege"
    }
}
