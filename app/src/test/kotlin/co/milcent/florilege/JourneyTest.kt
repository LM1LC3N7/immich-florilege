package co.milcent.florilege

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import co.milcent.florilege.engine.FaceReader
import co.milcent.florilege.immich.Album
import co.milcent.florilege.immich.Connection
import co.milcent.florilege.immich.Connector
import co.milcent.florilege.immich.Selection
import kotlinx.coroutines.cancel
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.random.Random

/** The whole app, from the sign in to the saved answers, against a pretend Immich: only the faces are left out. */
@RunWith(RobolectricTestRunner::class)
// The oldest Android and the latest one that the tests can run.
@Config(qualifiers = "fr-w400dp-h860dp-420dpi", sdk = [31, 36])
class JourneyTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val calls = CopyOnWriteArrayList<String>()
    private val server = MockWebServer()

    @Volatile
    private var keyRefused = false

    @Volatile
    private var broken = false

    @Volatile
    private var albumGone = false

    @Volatile
    private var albumChanged = "2025-08-02"

    /** What Immich holds in its trash, whether it has one, and whether it answers. */
    private val trashed = ConcurrentHashMap.newKeySet<String>()
    private val tagged = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var hasTrash = true

    @Volatile
    private var trashDown = false

    private object Memory : Connections {
        var kept: Connection? = null
        override val installation = "test"
        override val address get() = kept?.origin

        override fun load() = kept

        override fun save(connection: Connection) {
            kept = connection
        }

        override fun clear() {
            kept = null
        }
    }

    /** Holds the same photos as Immich: the size tells which one. */
    private val phone =
        object : Gallery {
            val trash = CopyOnWriteArrayList<String>()
            var asked = emptyList<String>()

            @Volatile
            var allowed = true
            override val canRead = true
            override val canManage get() = allowed

            override fun find(
                size: Long,
                inTrash: Boolean,
            ) = PHOTOS.filter { size(it) == size && (it in trash) == inTrash }

            override fun sha1(photo: String) = ByteArray(20) { photo[0].code.toByte() }

            override fun request(
                photos: List<String>,
                toTrash: Boolean,
            ): IntentSender {
                asked = photos
                return PendingIntent.getActivity(context, 0, Intent(), PendingIntent.FLAG_IMMUTABLE).intentSender
            }
        }

    private fun size(name: String) = name[0].code * 10L + name.drop(1).toInt()

    /** What Android does once the person agrees. */
    private fun answerPhone(isDone: Boolean = true) {
        until { model.state.value.phone.request != null }
        if (isDone) phone.asked.forEach { if (it in phone.trash) phone.trash -= it else phone.trash += it }
        compose.runOnIdle {
            model.phoneAsked()
            model.phoneAnswered(isDone)
        }
    }

    private lateinit var model: TriViewModel
    private var start by mutableStateOf(0)

    @Before
    fun prepare() {
        Memory.kept = null
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) = answer(request)
            }
        server.start()
        model = TriViewModel(context, Memory, { FaceReader { _, _ -> null } }, phone)
        compose.setContent { TriTheme { key(start) { TriRoot(model, {}, { model.setPhone(true) }, {}) } } }
    }

    @After
    fun stop() {
        model.viewModelScope.cancel()
        server.close()
    }

    private fun answer(request: RecordedRequest): MockResponse {
        val path = request.url.encodedPath.removePrefix("/api/")
        calls += "${request.method} $path"
        val key = request.headers["x-api-key"]
        if (key != null && keyRefused) return MockResponse(code = 401)
        if (broken && path == "search/metadata") return MockResponse(body = "<html>Bad gateway</html>")
        if (path == "assets" || path.startsWith("trash/") || path.startsWith("tags/")) return change(path, request)
        val body =
            when (path) {
                "server/features" -> {
                    """{"trash":$hasTrash}"""
                }

                "server/config" -> {
                    """{"trashDays":30}"""
                }

                "tags" -> {
                    """[{"id":"t","value":"Florilège"}]"""
                }

                "server/ping" -> {
                    """{"res":"pong"}"""
                }

                "server/version" -> {
                    """{"major":4,"minor":0,"patch":1}"""
                }

                "auth/login" -> {
                    return login(request)
                }

                "auth/logout" -> {
                    "{}"
                }

                "api-keys" -> {
                    if (request.method == "GET") "[]" else """{"id":"k","secret":"$KEY"}"""
                }

                "assets/statistics" -> {
                    """{"images":6,"videos":1}"""
                }

                "search/statistics" -> {
                    """{"total":${tagged.size}}"""
                }

                "api-keys/me" -> {
                    val rights = Connector.needed(canTrash = true).joinToString(",") { "\"$it\"" }
                    """{"id":"k","name":"n","permissions":[$rights]}"""
                }

                "users/me" -> {
                    """{"id":"me","name":"Mamie"}"""
                }

                "albums" -> {
                    if (request.url.query == null) {
                        """[{"id":"holidays","albumName":"Bretagne","assetCount":2,"endDate":"2025-08-01T10:00:00Z","updatedAt":"$albumChanged"}]"""
                    } else {
                        "[]"
                    }
                }

                "search/metadata" -> {
                    if ("hasPeople" in request.body!!.utf8()) return MockResponse(body = clutter())
                    val inAlbum = "holidays" in request.body!!.utf8()
                    if (inAlbum && albumGone) return MockResponse(code = 400)
                    val photos = if (inAlbum) PHOTOS.filter { it[0] == 'a' } else PHOTOS
                    """{"assets":{"items":[${photos.joinToString(",", transform = ::item)}]}}"""
                }

                else -> {
                    if (path.endsWith("/thumbnail")) return picture(path.split("/")[1])
                    if (path.matches(Regex("assets/s?..?")) && request.method == "GET") {
                        item(path.substringAfter('/'))
                    } else {
                        "[]"
                    }
                }
            }
        return MockResponse(body = body)
    }

    /** Screenshots, without those already done. */
    private fun clutter(): String {
        val left = SCREENSHOTS.filter { it !in trashed && it !in tagged }
        val items =
            left.joinToString(",") {
                """{"id":"$it","ownerId":"me","originalFileName":"Screenshot_$it.png",""" +
                    """"localDateTime":"2020-01-01T10:00:00Z","width":10,"height":20}"""
            }
        return """{"assets":{"items":[$items]}}"""
    }

    private fun change(
        path: String,
        request: RecordedRequest,
    ): MockResponse {
        if (trashDown) return MockResponse(code = 503)
        val body = request.body!!.utf8()
        assertTrue("never for good", "\"force\":true" !in body)
        val ids = (PHOTOS + SCREENSHOTS).filter { "\"$it\"" in body }
        when {
            path == "assets" -> trashed += ids
            path.startsWith("trash/") -> trashed -= ids.toSet()
            request.method == "PUT" -> tagged += ids
            else -> tagged -= ids.toSet()
        }
        return MockResponse(body = "[]")
    }

    private fun login(request: RecordedRequest): MockResponse {
        val right = "\"secret\"" in request.body!!.utf8()
        return if (right) MockResponse(body = LOGIN) else MockResponse(code = 401)
    }

    /** Two photos a second apart for each subject; one has a date that nobody can read. */
    private fun item(name: String): String {
        val day = Instant.parse("2020-01-01T10:00:00Z").plusSeconds(86_400L * name[0].code + name.drop(1).toInt())
        val date = if (name == "x1") "yesterday" else day.toString()
        return """{"id":"$name","ownerId":"me","originalFileName":"$name.jpg","localDateTime":"$date",""" +
            """"fileCreatedAt":"$day","width":4000,"height":3000,""" +
            """"isTrashed":${name in trashed},"checksum":"${Base64.getEncoder().encodeToString(phone.sha1(name))}",""" +
            """"exifInfo":{"make":"Pixel","fileSizeInByte":${size(name)}}}"""
    }

    private fun picture(name: String): MockResponse {
        val bitmap = Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val random = Random(name[0].code)
        val paint = Paint()
        for (i in 0 until 48) {
            paint.color = Color.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256))
            canvas.drawRect(i % 8 * 40f, i / 8 * 40f, i % 8 * 40f + 40, i / 8 * 40f + 40, paint)
        }
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        return MockResponse.Builder().body(Buffer().write(out.toByteArray())).build()
    }

    private fun waitFor(
        text: String,
        part: Boolean = true,
    ) = compose.waitUntil(20_000) { compose.onAllNodesWithText(text, part).fetchSemanticsNodes().isNotEmpty() }

    /** The trash is proposed; most of these tests begin with a trial. */
    private fun signIn(
        password: String = "secret",
        withTrash: Boolean = false,
    ) {
        if (!withTrash) {
            compose.onNodeWithText("Mettre à la corbeille d’Immich", substring = true).performScrollTo().performClick()
        }
        compose.onNodeWithText("Adresse de vos photos").performTextInput("http://127.0.0.1:${server.port}")
        compose.onNodeWithText("Adresse e-mail").performTextInput("mamie@exemple.fr")
        compose.onNodeWithText("Mot de passe").performTextInput(password)
        compose.onNodeWithText("Me connecter").performScrollTo().performClick()
    }

    /** Android closed the app in the background; the person opens it again. */
    private fun restart() {
        model.viewModelScope.cancel()
        model = TriViewModel(context, Memory, { FaceReader { _, _ -> null } }, phone)
        compose.runOnIdle { start++ }
    }

    private fun waitForFile(
        file: File,
        text: String,
    ) = compose.waitUntil(10_000) { file.exists() && text in file.readText() }

    @Test
    fun `from the sign in to the saved answers, with a restart in the middle`() {
        signIn()
        waitFor("Commencer")
        compose.onNodeWithText("Commencer").performClick()
        waitFor("OK pour ces 3 séries")
        compose.onAllNodesWithText("1 gardée sur 2", true)[0].performClick()
        compose.onNodeWithText("N’en garder aucune").performClick()
        // The next scenes follow, then the series comes back.
        repeat(2) { compose.onNodeWithText("Garder ce choix").performClick() }
        waitFor("Aucune gardée sur 2")
        waitForFile(File(context.noBackupFilesDir, "waiting.json"), "\"changes\":{\"")

        restart()
        waitFor("Commencer")
        compose.onNodeWithText("Commencer").performClick()
        waitFor("Aucune gardée sur 2")
        waitFor("OK pour ces 3 séries")
        compose.mainClock.advanceTimeBy(LOOK + 100)
        compose.onNodeWithText("OK pour ces 3 séries").performClick()
        waitForFile(File(context.filesDir, "answers.json"), "\"kept\":[]")
        waitFor("photos triées")
        val session = AnswerStore(context).load()
        assertEquals(3, session.answers.size)
        assertEquals("the photo without a date is left out", PHOTOS.toSet() - "x1", session.answered)

        // A simulation: nothing but reading, apart from the login itself.
        val writes = calls.filter { !it.startsWith("GET") && "search/" !in it }.toSet()
        assertEquals(setOf("POST auth/login", "POST api-keys", "POST auth/logout"), writes)
        // Neither the key nor the password in what the app writes in clear.
        val files =
            context.dataDir
                .walk()
                .filter { it.isFile }
                .map { it.readText() }
        assertTrue(files.none { KEY in it || "\"secret\"" in it })
    }

    /** For what no text shows: the main thread of Android only moves on when it is asked to. */
    private fun until(done: () -> Boolean) =
        compose.waitUntil(20_000) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
            done()
        }

    private fun turnTrashOn() {
        compose.onNodeWithText("Options").performClick()
        compose.onNodeWithText("Mettre à la corbeille d’Immich", substring = true).performScrollTo().performClick()
        signInAgain()
    }

    private fun signInAgain() {
        waitFor("Reconnectez-vous une fois")
        compose.onNodeWithText("Adresse e-mail").performTextInput("mamie@exemple.fr")
        compose.onNodeWithText("Mot de passe").performTextInput("secret")
        compose.onNodeWithText("Me connecter").performScrollTo().performClick()
    }

    @Test
    fun `with the trash on, each OK is done in Immich, survives a cut and can be taken back`() {
        signIn()
        waitFor("Commencer")
        turnTrashOn()
        until { model.state.value.trash }
        waitFor("on peut les reprendre pendant 30 jours")
        compose.runOnIdle { model.setSeriesSize(5) }
        until { model.state.value.waiting.size == 3 && model.state.value.finished }
        trashDown = true
        compose.runOnIdle {
            model.accept(
                model.state.value.series
                    .take(2),
            )
        }
        compose.runOnIdle { model.accept(model.state.value.series) }
        until { calls.any { it.startsWith("PUT tags/") } }
        assertEquals(3, model.state.value.pending)
        waitForFile(File(context.filesDir, "answers.json"), "\"real\":true")

        // Closed before Immich answered.
        restart()
        assertEquals(3, model.state.value.pending)
        trashDown = false
        until { model.state.value.pending == 0 }
        assertEquals(3, trashed.size)
        assertEquals((PHOTOS - "x1").toSet(), trashed + tagged)
        assertEquals(3, model.state.value.trashed)
    }

    @Test
    fun `the trash is on from the first sign in`() {
        signIn(withTrash = true)
        waitFor("Commencer")
        compose.onNodeWithText("Commencer").performClick()
        waitFor("OK pour ces 3 séries")
        compose.mainClock.advanceTimeBy(LOOK + 100)
        compose.onNodeWithText("OK pour ces 3 séries").performClick()
        until { trashed.isNotEmpty() }
    }

    @Test
    fun `several OK are taken back one after the other`() {
        signIn()
        waitFor("Commencer")
        turnTrashOn()
        until { model.state.value.trash && model.state.value.waiting.size == 3 }
        repeat(3) {
            compose.runOnIdle {
                model.accept(
                    model.state.value.series
                        .take(1),
                )
            }
        }
        until { trashed.size == 3 && model.state.value.pending == 0 }
        repeat(3) { compose.runOnIdle { model.goBack() } }
        assertEquals(3, model.state.value.waiting.size)
        assertEquals(false, model.state.value.canGoBack)
        until { trashed.isEmpty() && tagged.isEmpty() && model.state.value.pending == 0 }
    }

    @Test
    fun `the cleaning sends all but what is touched, page after page, and can be taken back`() {
        signIn()
        waitFor("Commencer")
        compose.onNodeWithText("Ménage").performScrollTo().performClick()
        compose.onNodeWithText("Activer la corbeille").performClick()
        signInAgain()
        until { model.state.value.trash }
        waitFor("Que voulez-vous ranger")
        compose.onNodeWithText("Captures d’écran").performClick()
        waitFor("12 photos iront à la corbeille")
        compose.onNodeWithContentDescription("Photo 1").performClick()
        waitFor("11 photos iront à la corbeille")
        compose.mainClock.advanceTimeBy(LOOK + 100)
        compose.onNodeWithText("OK pour ces photos").performClick()
        until { trashed.size == 11 && tagged.size == 1 && model.state.value.pending == 0 }
        assertEquals(setOf("s0"), tagged.toSet())
        waitFor("3 photos iront à la corbeille")
        assertEquals(12, model.state.value.sorted)
        assertEquals("not a set", 0, model.state.value.answered)

        compose.onNodeWithText("Revenir en arrière").performClick()
        until { trashed.isEmpty() && tagged.isEmpty() && model.state.value.pending == 0 }
        waitFor("12 photos iront à la corbeille")
        assertEquals(0, model.state.value.sorted)
    }

    @Test
    fun `a missed photo comes back from the end of the home screen`() {
        signIn()
        waitFor("Commencer")
        turnTrashOn()
        until { model.state.value.trash && model.state.value.waiting.size == 3 }
        compose.runOnIdle { model.accept(model.state.value.series) }
        until { trashed.size == 3 && model.state.value.pending == 0 }
        compose.onNodeWithContentDescription("Retour").performClick()
        compose.onNodeWithText("Dernières photos écartées").performScrollTo().performClick()
        until {
            model.state.value.removed
                ?.size == 3
        }
        val first =
            model.state.value.removed!!
                .first()
                .id
        trashDown = true
        compose.onNodeWithContentDescription("Photo 1").performClick()
        until { model.state.value.removedLost }
        assertEquals(3, trashed.size)
        trashDown = false
        compose.onNodeWithContentDescription("Photo 1").performClick()
        until {
            model.state.value.removed!!
                .first()
                .isBack
        }
        assertTrue(first !in trashed && first in tagged)
        assertEquals(2, model.state.value.trashed)
    }

    @Test
    fun `with a key, and what was sorted before the installation counts`() {
        tagged += listOf("old1", "old2", "old3")
        compose.onNodeWithText("Utiliser une clé d’API").performScrollTo().performClick()
        compose.onNodeWithText("Adresse de vos photos").performTextInput("http://127.0.0.1:${server.port}")
        compose.onNodeWithText("Clé d’API").performScrollTo().performTextInput("my key")
        compose.onNodeWithText("Me connecter").performScrollTo().performClick()
        waitFor("Bonjour Mamie")
        until { model.state.value.sorted == 3 }
        assertEquals("my key", Memory.kept?.apiKey)
        assertTrue(calls.none { it.startsWith("POST auth") || it == "POST api-keys" })
        // The rights are there already: no other sign in.
        compose.runOnIdle { model.setTrash(true) }
        until { model.state.value.trash && model.state.value.waiting.size == 3 }
        compose.runOnIdle { model.accept(model.state.value.series) }
        until { trashed.size == 3 && model.state.value.pending == 0 }
        assertEquals(9, model.state.value.sorted)
        restart()
        until { model.state.value.finished }
        assertEquals("not counted twice", 9, model.state.value.sorted)
        compose.runOnIdle { model.signOut() }
        assertEquals(0, model.state.value.sorted)
    }

    @Test
    fun `an album is sorted alone, and the rest is still there after`() {
        signIn()
        waitFor("Commencer")
        until { model.state.value.waiting.size == 3 }
        compose.onNodeWithText("Toute la photothèque").performScrollTo().performClick()
        waitFor("Bretagne")
        compose.onNodeWithText("Bretagne").performScrollTo().performClick()
        until { model.state.value.waiting.size == 1 && model.state.value.finished }
        // Straight to the photos, not to the home screen.
        waitFor("Voici mon choix")
        restart()
        until { model.state.value.waiting.size == 1 }
        compose.runOnIdle {
            model.accept(model.state.value.series)
            model.rewardSeen()
        }
        waitFor("Continuer le tri")
        compose.onNodeWithText("Continuer le tri").performClick()
        waitFor("Bravo, c’est trié !")
        compose.onNodeWithText("Continuer avec toute la photothèque").performScrollTo().performClick()
        until { model.state.value.waiting.size == 2 && model.state.value.finished }

        // Out of the list, until Immich has something new in it.
        fun albums(): List<Album>? {
            compose.runOnIdle { model.showAlbums() }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
            return model.state.value.albums
        }
        until { albums()?.isEmpty() == true && model.state.value.albumsDone == 1 }
        albumChanged = "2025-09-01"
        until { albums()?.size == 1 && model.state.value.albumsDone == 0 }

        // Nothing at all in it this time: said, then the whole library again.
        compose.runOnIdle {
            model.select(
                Selection(
                    model.state.value.albums!!
                        .single(),
                ),
            )
        }
        waitFor("Parfait !")
        compose.onNodeWithText("Continuer avec toute la photothèque").performScrollTo().performClick()
        until { model.state.value.selection == null && model.state.value.waiting.size == 2 }
        until { albums()?.isEmpty() == true }
        assertEquals(1, model.state.value.answered)

        // Removed in Immich since: the whole library rather than an error.
        albumGone = true
        compose.runOnIdle { model.select(Selection(Album("holidays", "Bretagne", 2))) }
        until { model.state.value.selection == null && model.state.value.waiting.size == 2 }
    }

    @Test
    fun `what leaves Immich leaves the phone too, and comes back with it`() {
        signIn()
        waitFor("Commencer")
        turnTrashOn()
        until { model.state.value.trash && model.state.value.waiting.size == 3 }
        compose.runOnIdle {
            model.accept(
                model.state.value.series
                    .take(1),
            )
        }
        until { trashed.size == 1 && model.state.value.pending == 0 }
        assertEquals("not asked for", null, model.state.value.phone.request)
        compose.onNodeWithContentDescription("Retour").performClick()
        compose.onNodeWithText("Les écarter aussi du téléphone").performScrollTo().performClick()
        // What was sorted before counts too.
        answerPhone()
        assertEquals(trashed.toSet(), phone.trash.toSet())

        // Without the right to do it alone, Android asks: only when the person is ready for it.
        phone.allowed = false
        compose.runOnIdle { model.accept(model.state.value.series) }
        until { model.state.value.phone.waiting == 2 }
        assertEquals(1, phone.trash.size)
        waitFor("2 photos à écarter aussi du téléphone")
        compose.onNodeWithText("Continuer").performScrollTo().performClick()
        answerPhone(isDone = false)
        assertEquals("refused: offered again", 2, model.state.value.phone.waiting)
        compose.runOnIdle { model.sortPhone(asked = true) }
        answerPhone()
        assertEquals(trashed.toSet(), phone.trash.toSet())

        phone.allowed = true
        compose.runOnIdle { model.goBack() }
        answerPhone()
        assertEquals(1, trashed.size)
        assertEquals(trashed.toSet(), phone.trash.toSet())
    }

    @Test
    fun `without a trash on the server, the option stays off and the trial goes on`() {
        hasTrash = false
        signIn()
        waitFor("Commencer")
        val key = Memory.kept
        turnTrashOn()
        waitFor("La corbeille d’Immich est désactivée")
        assertEquals("the key that works is kept", key, Memory.kept)
        compose.runOnIdle { model.forgetTrash() }
        until { model.state.value.waiting.size == 3 }
        compose.runOnIdle { model.accept(model.state.value.series) }
        assertEquals(0, model.state.value.pending)
        assertEquals(3, model.state.value.aside)
    }

    @Test
    fun `without a trash on the server, the sign in says so, and works once it is turned off`() {
        hasTrash = false
        signIn(withTrash = true)
        waitFor("continuez sans elle")
        assertEquals(null, Memory.kept)
        compose.onNodeWithText("Mettre à la corbeille d’Immich", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("Me connecter").performScrollTo().performClick()
        waitFor("Commencer")
        assertEquals(false, model.state.value.trash)
    }

    @Test
    fun `the answers of the trial are only done once asked`() {
        signIn()
        waitFor("Commencer")
        until { model.state.value.waiting.size == 3 }
        compose.runOnIdle { model.accept(model.state.value.series) }
        turnTrashOn()
        until { model.state.value.trash }
        waitFor("Pendant l’essai, vous avez écarté 3 photos")
        assertTrue(trashed.isEmpty())
        compose.onNodeWithText("Les mettre à la corbeille").performScrollTo().performClick()
        waitFor("iront à la corbeille")
        assertTrue(trashed.isEmpty())
        compose.onAllNodesWithText("Les mettre à la corbeille")[1].performClick()
        until { trashed.size == 3 && model.state.value.aside == 0 }
    }

    @Test
    fun `a wrong password can be typed again`() {
        signIn("wrong")
        waitFor("mot de passe est incorrect")
        compose.onNodeWithText("Adresse e-mail").assertExists()
        assertEquals(null, Memory.kept)
    }

    @Test
    fun `a key removed on the server asks to sign in again`() {
        keyRefused = true
        signIn()
        waitFor("Me connecter")
        compose.waitUntil(20_000) { model.state.value.problem != null }
        assertEquals(null, Memory.kept)
    }

    @Test
    fun `an answer that makes no sense stops without a crash, and can be tried again`() {
        broken = true
        signIn()
        waitFor("Commencer")
        compose.onNodeWithText("Commencer").performClick()
        waitFor("Réessayer")
        broken = false
        compose.onNodeWithText("Réessayer").performClick()
        waitFor("OK pour ces 3 séries")
    }

    @Test
    fun `the work starts again by itself when the network is back`() {
        broken = true
        signIn()
        waitFor("Commencer")
        compose.onNodeWithText("Commencer").performClick()
        waitFor("Je réessaie tout seul")
        broken = false
        waitFor("OK pour ces 3 séries")
    }

    private companion object {
        const val KEY = "api-key-of-the-test"
        const val LOGIN = """{"accessToken":"t","userId":"me","name":"Mamie"}"""
        val PHOTOS = listOf("c2", "c1", "b2", "b1", "a2", "a1", "x1")
        val SCREENSHOTS = List(15) { "s$it" }
    }
}
