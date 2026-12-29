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
import co.milcent.florilege.immich.Credential
import co.milcent.florilege.immich.Door
import co.milcent.florilege.immich.ImmichApi
import co.milcent.florilege.immich.ImmichException
import co.milcent.florilege.immich.ImmichSource
import co.milcent.florilege.immich.Order
import co.milcent.florilege.immich.Selection
import co.milcent.florilege.immich.Server
import co.milcent.florilege.immich.ServerAddress
import co.milcent.florilege.immich.decode
import co.milcent.florilege.immich.toBytes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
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
 * What [TriViewModel] does on the phone, as far as a trial needs it: the person signs in, sorts, comes back later. Nothing is
 * ever changed in Immich: the key can only read, and nothing here knows how to do more.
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
    private var session = read(SESSION, Session.serializer()) ?: Session()
    private val mutableState = MutableStateFlow(emptyState())
    val state: StateFlow<UiState> = mutableState.asStateFlow()

    /** What the trial is for. */
    val times = MutableStateFlow(Times())
    private var link: ImmichApi? = null
    private val memories = Memories(scope, mutableState, kept, ::isOut) {}
    private val doneSeries = ArrayDeque<List<Advice>>()
    private var seriesInARow = 0
    private val tiles = LinkedHashMap<String, Bitmap>()

    val actions =
        Actions(
            findServer = ::findServer,
            forgetServer = ::forgetServer,
            signIn = { _, email, password, _ -> signIn { connect(origin, email, password) } },
            signInWithKey = { _, key, _ -> signIn { connect(origin, key) } },
            signInWithSso = { _, _ -> notYet() },
            accept = ::accept,
            change = { scene, chosen -> mutableState.update { it.copy(changes = it.changes + (scene.key to chosen)) } },
            goBack = ::goBack,
            renew = ::renew,
            rewardSeen = { mutableState.update { it.copy(reward = null) } },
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
            setTrash = { notYet() },
            forgetTrash = {},
            applyTrial = { notYet() },
            tidy = { notYet() },
            leaveTidy = {},
            keepTidy = {},
            acceptTidy = {},
            backTidy = {},
            showRemoved = { notYet() },
            recover = { notYet() },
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
            picture = ::picture,
        )

    /** Asked once, not for each picture that is missing. */
    private var toldClosed = false

    init {
        Door.onClosed = ::closed
        memories.follow()
        val key = kept.getString(KEY, null)
        val user = kept.getString(USER, null)
        if (key != null && user != null && origin.isNotEmpty()) {
            open(Connection(origin, key, user, kept.getString(NAME, null).orEmpty()))
        } else if (!asksAddress) {
            scope.launch { lookAtServer() }
        }
    }

    /** Only on a page that is not beside Immich. */
    private fun findServer(address: String) {
        if (state.value.signingIn) return
        if (address.trim().startsWith("http://", ignoreCase = true)) return tell(ONLY_HTTPS.said())
        mutableState.update { it.copy(signingIn = true, address = address, problem = null) }
        scope.launch {
            try {
                val found = connector().find(address).copy(hasSso = false)
                origin = found.address
                kept.edit { putString(ADDRESS, origin) }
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

    /** Which ways in this Immich has. */
    private suspend fun lookAtServer() {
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

    private fun signIn(connect: suspend Connector.() -> Connection) {
        if (state.value.signingIn) return
        // As in the app: a password in clear only ever goes around the home.
        if (origin.startsWith("http://") && !ServerAddress.isHome(host(origin))) return tell(NOT_IN_CLEAR.said())
        mutableState.update { it.copy(signingIn = true, problem = null) }
        scope.launch {
            try {
                val connection = connector().connect()
                // Found again by the same person, and by nobody else.
                if (connection.userId != kept.getString(USER, connection.userId)) {
                    save(Session())
                    kept.edit { remove(Stored.EARLIER) }
                    memories.forget()
                }
                kept.edit {
                    putString(KEY, connection.apiKey)
                    putString(USER, connection.userId)
                    putString(NAME, connection.userName)
                }
                open(connection)
            } catch (e: ConnectionFailure) {
                mutableState.update { it.copy(problem = e.problem, missingRights = e.missing) }
            } finally {
                mutableState.update { it.copy(signingIn = false) }
            }
        }
    }

    private fun open(connection: Connection) {
        val api = ImmichApi(origin, Credential.ApiKey(connection.apiKey))
        link = api
        refresh {
            it.copy(
                signedIn = true,
                userName = connection.userName,
                address = origin,
                server = Server(origin, hasSso = false),
            )
        }
        welcome(visits.opened())
        search()
        scope.launch {
            val source = ImmichSource(api, connection.userId)
            quietly { countEarlier(api) }
            quietly { source.count().let { count -> mutableState.update { it.copy(library = count) } } }
            // The scenes to sort come first.
            state.first { it.waiting.isNotEmpty() || it.finished || it.connectionLost }
            memories.load(source, LocalDate.now())
        }
    }

    /** What was sorted with the application: Immich tells it by the tag. Nothing sorted here gets that tag. */
    private suspend fun countEarlier(api: ImmichApi) {
        val count = api.countTagged(api.sortedTags())
        kept.edit { putInt(Stored.EARLIER, count) }
        refresh { it }
    }

    /** What the home screen can do without. */
    private suspend fun quietly(call: suspend () -> Unit) =
        try {
            call()
        } catch (_: IOException) {
            // The search tells of a lost network.
        }

    private fun search() {
        val now = state.value
        toldClosed = false
        mutableState.update { it.copy(finished = false, connectionLost = false, lookedInVain = 0) }
        val key = kept.getString(KEY, null) ?: return
        val user = kept.getString(USER, null) ?: return
        val shown = (now.waiting + now.later).flatMap { scene -> scene.photos.map { it.id } }
        worker(Request.Search(origin, key, user, now.order, now.selection, session.answered + shown))
    }

    fun on(news: News) {
        when (news) {
            is News.Found -> {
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
                if (news.isRefused) {
                    kept.edit { remove(KEY) }
                    mutableState.update { it.copy(signedIn = false, problem = ConnectionProblem.SIGNED_OUT) }
                } else {
                    mutableState.update { it.copy(connectionLost = true) }
                }
            }
        }
    }

    /** Two series ahead, as on the phone. */
    private fun pace() = worker(Request.Rest(state.value.run { waiting.size < 2 * seriesSize }))

    private fun accept(series: List<Advice>) {
        val now = state.value
        val waitingKeys = now.waiting.mapTo(HashSet()) { it.key }
        val shown = series.filter { it.key in waitingKeys }
        if (shown.isEmpty()) return
        val today = LocalDate.now().toEpochDay()
        save(session.with(shown.map { SavedAnswer(it, now.kept(it), opened = it.key in now.changes, today) }) {})
        worker(Request.Answered(shown.flatMapTo(HashSet()) { scene -> scene.photos.map { it.id } }))
        doneSeries += shown
        if (doneSeries.size > UNDO) doneSeries.removeFirst()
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
        mutableState.update { it.copy(reward = reward(now, it, shown)).broughtBack() }
        pace()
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

    private fun goBack() {
        val series = doneSeries.removeLastOrNull() ?: return
        save(session.without(series.map { scene -> scene.photos.mapTo(HashSet()) { it.id } }))
        refresh { it.copy(waiting = series + it.waiting, canGoBack = doneSeries.isNotEmpty(), reward = null) }
        pace()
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

    private fun showAlbums() {
        val api = link ?: return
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

    private fun signOut() {
        kept.edit {
            listOf(
                KEY,
                USER,
                NAME,
                SESSION,
                CHANGES,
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
        val api = link ?: return null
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
        mutableState.update { change(it).with(session, kept.getInt(Stored.EARLIER, 0), today) }
    }

    /** Still to be sorted, or not kept: no memory to show. */
    private fun isOut(id: String): Boolean {
        val now = state.value
        return (now.waiting + now.later).any { scene -> scene.photos.any { it.id == id } } ||
            session.scenes.any { id in it.spare }
    }

    private fun welcome(visitor: Visitor?) {
        if (visitor != null) mutableState.update { it.copy(visitor = it.visitor ?: visitor) }
    }

    private fun emptyState() =
        UiState(
            // Beside Immich there is no address to ask. Until it answers, the login is there already.
            server = Server(origin, hasSso = false).takeUnless { origin.isEmpty() },
            address = origin.ifEmpty { null },
            wantsTrash = false,
            memories = MemoryState(hidden = kept.hiddenMemories()),
            changes = read(CHANGES, CORRECTIONS).orEmpty().also { kept.edit { remove(CHANGES) } },
            alwaysExplain = kept.getBoolean(EXPLAIN, false),
            visits = visits.isOn,
            met = visits.met(),
            seriesSize = kept.getInt(SERIES_SIZE, TriViewModel.SERIES_SIZES[1]),
            order = Order.entries.firstOrNull { it.name == kept.getString(ORDER, null) } ?: Order.SURPRISE,
        )

    private fun save(next: Session) {
        session = next
        val isKept = kept.putString(SESSION, WIRE.encodeToString(Session.serializer(), next))
        mutableState.update { it.copy(notSaved = !isKept) }
    }

    private fun <T> read(
        name: String,
        type: KSerializer<T>,
    ): T? =
        try {
            kept.getString(name, null)?.let { WIRE.decodeFromString(type, it) }
        } catch (_: SerializationException) {
            null
        }

    /** A touch always shows something, and the person must know what this trial does not do. */
    private fun notYet() = tell(NOT_YET.said())

    private companion object {
        const val ADDRESS = "address"
        const val KEY = "key"
        const val USER = "user"
        const val NAME = "name"
        const val INSTALLATION = "installation"
        const val SESSION = "session"
        const val EXPLAIN = "alwaysExplain"
        const val SERIES_SIZE = "seriesSize"
        const val ORDER = "order"
        const val CHANGES = "changes"
        val CORRECTIONS = MapSerializer(String.serializer(), SetSerializer(String.serializer()))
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
            "This web version is a trial: it does not do this yet, and changes nothing in Immich." to
                "Cette version web est un essai : elle ne fait pas encore cela, et ne change rien dans Immich."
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

/** In place of what turns the trash on: a switch that cannot be moved would look like a choice. */
internal fun noTrashYet() = NO_TRASH.said()

private val NO_TRASH =
    "The web version cannot use the trash yet: it only shows what would be kept." to
        "La version web ne sait pas encore se servir de la corbeille : elle montre seulement ce qui serait gardé."

private fun host(origin: String): String = js("new URL(origin).hostname")

private fun tell(text: String): Unit = js("{ alert(text); }")

private fun confirm(text: String): Boolean = js("window.confirm(text)")

private fun reload(): Unit = js("{ location.reload(); }")
