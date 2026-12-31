package co.milcent.florilege

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.core.content.IntentCompat
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.FaceReader
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.immich.Album
import co.milcent.florilege.immich.Clutter
import co.milcent.florilege.immich.Connection
import co.milcent.florilege.immich.ConnectionProblem
import co.milcent.florilege.immich.Connector
import co.milcent.florilege.immich.Order
import co.milcent.florilege.immich.Selection
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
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
import org.robolectric.shadows.ShadowLog
import org.robolectric.shadows.ShadowSystemClock
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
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
    private val threads = Executors.newCachedThreadPool()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

    @Volatile
    private var keyRefused = false

    @Volatile
    private var takesPassword = true

    @Volatile
    private var ssoState = ""

    @Volatile
    private var broken = false

    /** The pictures of the scene "a" do not come before. */
    @Volatile
    private var slow: CountDownLatch? = null

    @Volatile
    private var albumGone = false

    @Volatile
    private var albumChanged = "2025-08-02"

    /** What Immich holds in its trash, whether it has one, and whether it answers. */
    private val trashed = ConcurrentHashMap.newKeySet<String>()
    private val tagged = ConcurrentHashMap.newKeySet<String>()

    /** What the app wrote about the photos, and under the album: see [Backup] and [FamilyScores]. */
    private val notes = ConcurrentHashMap<String, String>()
    private val comments = ConcurrentHashMap<String, Pair<String, String>>()

    /** False for a key made by an earlier version. */
    @Volatile
    private var keyIsRecent = true

    @Volatile
    private var hasSmartSearch = false

    @Volatile
    private var hasTrash = true

    /** This month in three past years: there is a photo in each. */
    @Volatile
    private var hasMonths = false

    @Volatile
    private var trashDown = false

    @Volatile
    private var wasRefused = false

    /** One photo in two versions, both sorted long ago. */
    @Volatile
    private var hasCopies = false

    private object Memory : Connections {
        var kept: Connection? = null
        override val installation = "test"
        override var isExpired = false
        override val address get() = kept?.origin
        override val userId get() = kept?.userId

        override fun load() = kept.takeIf { !isExpired }

        override fun save(connection: Connection) {
            kept = connection
            isExpired = false
        }

        override fun expire() {
            isExpired = true
        }

        override fun clear() {
            kept = null
            isExpired = false
        }
    }

    /** Holds the same photos as Immich: the size tells which one. */
    private val phone =
        object : Gallery {
            /** Photos that are only there, as Android names them. */
            val own = CopyOnWriteArrayList<PhonePhoto>()

            @Volatile
            var readable = true
            val trash = CopyOnWriteArrayList<String>()
            var asked = emptyList<String>()

            @Volatile
            var allowed = true
            override val canRead get() = readable
            override val canManage get() = allowed

            override fun all() = own.filter { it.photo.id !in trash }.sortedByDescending { it.photo.takenAt }

            override fun get(ids: Collection<String>) =
                own
                    .filter { it.photo.id in ids }
                    .associate { it.photo.id to PhonePhoto(it.photo, it.folder, it.folderName, it.photo.id in trash) }

            override fun detailed(photo: Photo) = photo

            override fun picture(
                id: String,
                side: Int,
            ) = drawing(id)

            override fun find(
                size: Long,
                inTrash: Boolean,
            ) = PHOTOS.filter { size(it) == size && (it in trash) == inTrash }

            override fun sha1(photo: String) =
                photo.substringAfterLast('/').let { name ->
                    ByteArray(20) {
                        name[it % 2].code.toByte()
                    }
                }

            override fun request(
                photos: List<String>,
                toTrash: Boolean,
            ): IntentSender {
                asked = photos
                return PendingIntent.getActivity(context, 0, Intent(), PendingIntent.FLAG_IMMUTABLE).intentSender
            }
        }

    private fun size(name: String) =
        when (name) {
            "k1" -> 96_000L
            "k9" -> 1_500_000L
            else -> name[0].code * 10L + name.drop(1).toInt()
        }

    /** What Android does once the person agrees. */
    private fun answerPhone(isDone: Boolean = true) {
        until { model.state.value.phone.request != null }
        if (isDone) phone.asked.forEach { if (it in phone.trash) phone.trash -= it else phone.trash += it }
        compose.runOnIdle {
            model.phoneAsked()
            model.phoneAnswered(isDone)
        }
    }

    @Volatile
    private var homeAllowed = true
    private var tells = false
    private val access =
        object : Access {
            override val canInstall = true
            override val canTell get() = tells

            override fun canReach(address: String) = homeAllowed
        }

    /** What Android would do for the first search, and what it was told to do. */
    private val away =
        object : Away {
            override val isOn = MutableStateFlow(false)
            val told = ArrayList<Boolean>()

            override fun start() {
                isOn.value = true
            }

            override fun stop(tell: Boolean) {
                isOn.value = false
                told += tell
            }

            override fun seen() = Unit
        }

    /** What Android would do while the phone charges, and what it was told. */
    private val charging =
        object : Charging {
            override val isOn = MutableStateFlow(false)
            override var isWarm = false
            val planned = ArrayList<Boolean>()
            val told = ArrayList<Charging.News>()

            override fun plan(
                needsNetwork: Boolean,
                isLater: Boolean,
            ) {
                planned += isLater
            }

            override fun stop() {
                isOn.value = false
            }

            override fun tell(news: Charging.News) {
                told += news
            }
        }

    /** The app is closed, nothing waits any more, and later Android starts it by itself. */
    private fun charge() {
        compose.runOnIdle {
            model.setPrepares(true)
            model.onStop()
        }
        runBlocking { model.written() }
        File(context.noBackupFilesDir, "waiting.json").delete()
        charging.isOn.value = true
        restart()
    }

    /** What Android was asked, once the person knew why. */
    private val asked = ArrayList<Ask>()

    private val options = context.getSharedPreferences("options", 0)

    private lateinit var model: TriViewModel
    private var start by mutableStateOf(0)

    @Before
    fun prepare() {
        Memory.kept = null
        // Offered once in a life: only the test about it wants that screen.
        options.edit().putBoolean("chargeTold", true).commit()
        // Several calls at once, as Immich takes them.
        server.executor = threads
        server.createContext("/") { exchange ->
            // Closed whatever happens: a check that fails in answer() must not leave the app waiting.
            exchange.use {
                val answer = answer(Request(it))
                it.sendResponseHeaders(answer.code, if (answer.body.isEmpty()) -1 else answer.body.size.toLong())
                it.responseBody.write(answer.body)
            }
        }
        server.start()
        model = TriViewModel(context, Memory, { FaceReader { _, _ -> null } }, phone, access, away, charging)
        compose.setContent { TriTheme { key(start) { TriRoot(model, {}, {}, {}, { asked += it }, {}) } } }
    }

    @After
    fun stop() {
        model.viewModelScope.cancel()
        server.stop(0)
        threads.shutdownNow()
    }

    private class Request(
        exchange: HttpExchange,
    ) {
        val method: String = exchange.requestMethod
        val path: String = exchange.requestURI.rawPath
        val query: String? = exchange.requestURI.rawQuery
        val key: String? = exchange.requestHeaders.getFirst("x-api-key")
        val body = exchange.requestBody.readBytes().decodeToString()
    }

    private class Answer(
        val body: ByteArray = ByteArray(0),
        val code: Int = 200,
    ) {
        constructor(body: String) : this(body.encodeToByteArray())
    }

    private fun answer(request: Request): Answer {
        val path = request.path.removePrefix("/api/")
        calls += "${request.method} $path"
        val key = request.key
        if (key != null && keyRefused) return Answer(code = 401)
        if (broken && path == "search/metadata") return Answer("<html>Bad gateway</html>")
        if (path == "assets" || path.startsWith("trash/") || path.startsWith("tags/")) return change(path, request)
        if (path.matches(Regex("assets/.*/metadata")) || path.startsWith("activities")) return remembered(path, request)
        val body =
            when (path) {
                "server/features" -> {
                    """{"trash":$hasTrash,"oauth":true,"passwordLogin":$takesPassword,""" +
                        """"smartSearch":$hasSmartSearch,"ocr":true}"""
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

                "oauth/authorize" -> {
                    ssoState = Regex(""""state":"([^"]+)"""").find(request.body)!!.groupValues[1]
                    """{"url":"https://sso.example/login"}"""
                }

                "oauth/callback" -> {
                    assertTrue("app.immich:///oauth-callback?code=c&state=$ssoState" in request.body)
                    """{"accessToken":"t","userId":"me","name":"Mamie"}"""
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
                    val count =
                        when {
                            "VIDEO" in request.body -> FILMS.size
                            "tagIds" in request.body -> tagged.size
                            else -> PHOTOS.size
                        }
                    """{"total":$count}"""
                }

                "api-keys/me" -> {
                    val all = Connector.needed(canTrash = true) + if (keyIsRecent) Connector.EXTRA else emptyList()
                    val rights = all.joinToString(",") { "\"$it\"" }
                    """{"id":"k","name":"n","permissions":[$rights]}"""
                }

                "users/me" -> {
                    """{"id":"me","name":"Mamie"}"""
                }

                "timeline/buckets" -> {
                    if (hasMonths) {
                        return Answer(
                            MONTHS.joinToString(",", "[", "]") { """{"timeBucket":"$it","count":1}""" },
                        )
                    }
                    """[{"timeBucket":"2024-07-01","count":5},{"timeBucket":"2024-01-01T00:00:00.000Z","count":2},""" +
                        """{"timeBucket":"2012-12-01","count":3}]"""
                }

                "search/random" -> {
                    // A day before the month that is wanted.
                    val from =
                        LocalDate
                            .parse(
                                request.body.substringAfter(""""gte":"""", "2000-01-01").take(10),
                            ).plusDays(1)
                    if (hasMonths) "[${memory(from)}]" else "[]"
                }

                "albums" -> {
                    if (request.query == null) {
                        """[{"id":"holidays","albumName":"Bretagne","assetCount":2,""" +
                            """"endDate":"2025-08-01T10:00:00Z","updatedAt":"$albumChanged",""" +
                            """"shared":true,"isActivityEnabled":true,""" +
                            """"albumUsers":[{},{}]}]"""
                    } else {
                        "[]"
                    }
                }

                // Turned off since the app asked, or a key without this right.
                "search/smart" -> {
                    return Answer(code = 403)
                }

                "search/metadata" -> {
                    if ("hasPeople" in request.body) return Answer(clutter())
                    if ("VIDEO" in request.body) return Answer(films())
                    if ("orderBy" in request.body) {
                        return Answer(
                            "{\"assets\":{\"items\":[${tagged.sorted().joinToString(",", transform = ::item)}]}}",
                        )
                    }
                    if (hasCopies && "tagIds" !in request.body) {
                        val all = (PHOTOS + COPIES).filter { it !in trashed }
                        return Answer("""{"assets":{"items":[${all.joinToString(",", transform = ::item)}]}}""")
                    }
                    val inAlbum = "holidays" in request.body
                    if (inAlbum && albumGone) return Answer(code = 400)
                    val photos = if (inAlbum) PHOTOS.filter { it[0] == 'a' } else PHOTOS
                    """{"assets":{"items":[${photos.joinToString(",", transform = ::item)}]}}"""
                }

                else -> {
                    if (path.endsWith("/thumbnail")) {
                        if ("/a" in path) slow?.await()
                        return picture(path.split("/")[1])
                    }
                    if (path.matches(Regex("assets/s?..?")) && request.method == "GET") {
                        item(path.substringAfter('/'))
                    } else {
                        "[]"
                    }
                }
            }
        return Answer(body)
    }

    private fun remembered(
        path: String,
        request: Request,
    ): Answer {
        if (!keyIsRecent && request.method != "GET") return Answer(code = 403)
        if (path.endsWith("/metadata")) {
            val photo = path.split("/")[1]
            if (request.method == "PUT") notes[photo] = request.body.removePrefix("{\"items\":").removeSuffix("}")
            return Answer(notes[photo] ?: "[]")
        }
        if (albumGone) return Answer(code = 400)
        when (request.method) {
            "POST" -> {
                val text = request.body.substringAfter("\"comment\":\"").substringBefore('"')
                comments["c${calls.size}"] = "me" to text
            }

            "DELETE" -> {
                comments -= path.substringAfter('/')
            }
        }
        return Answer(
            comments.entries.joinToString(",", "[", "]") { (id, said) ->
                """{"id":"$id","createdAt":"${Instant.now()}","comment":"${said.second}",""" +
                    """"user":{"id":"${said.first}","name":"${if (said.first == "me") "Mamie" else "Papi"}"}}"""
            },
        )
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

    /** Those that Immich takes for one another; none of them can be read here. */
    private fun films(): String {
        val items =
            FILMS.filter { it !in trashed && it !in tagged }.joinToString(",") {
                val side = if (it[0] == 'v') 1080 else 540
                """{"id":"$it","ownerId":"me","originalMimeType":"video/mp4",""" +
                    """"originalFileName":"$it.mp4","duplicateId":"${it[1]}",""" +
                    """"localDateTime":"2020-01-01T10:00:00Z","duration":${10_000 * (it[1].digitToInt() + 1)},""" +
                    """"width":${side * 2},"height":$side,"exifInfo":{"fileSizeInByte":${side * 1_000}}}"""
            }
        return """{"assets":{"items":[$items]}}"""
    }

    private fun change(
        path: String,
        request: Request,
    ): Answer {
        if (trashDown) return Answer(code = 503).also { wasRefused = true }
        val body = request.body
        assertTrue("never for good", "\"force\":true" !in body)
        val ids = (PHOTOS + SCREENSHOTS + FILMS + COPIES).filter { "\"$it\"" in body }
        when {
            path == "assets" -> trashed += ids
            path.startsWith("trash/") -> trashed -= ids.toSet()
            request.method == "PUT" -> tagged += ids
            else -> tagged -= ids.toSet()
        }
        return Answer("[]")
    }

    private fun login(request: Request): Answer {
        val right = "\"secret\"" in request.body
        return if (right) Answer(LOGIN) else Answer(code = 401)
    }

    /** Two photos a second apart for each subject; one has a date that nobody can read. */
    private fun item(name: String): String {
        val day = Instant.parse("2020-01-01T10:00:00Z").plusSeconds(86_400L * name[0].code + name.drop(1).toInt())
        val date = if (name == "x1") "yesterday" else day.toString()
        val group = if (name in COPIES) """"duplicateId":"k",""" else ""
        return """{"id":"$name","ownerId":"me","originalFileName":"$name.jpg","localDateTime":"$date",$group""" +
            """"fileCreatedAt":"$day","width":4000,"height":3000,""" +
            """"isTrashed":${name in trashed},"checksum":"${Base64.getEncoder().encodeToString(phone.sha1(name))}",""" +
            """"exifInfo":{"make":"Pixel","fileSizeInByte":${size(name)}}}"""
    }

    private fun memory(day: LocalDate) =
        """{"id":"old${day.year}","ownerId":"me","originalFileName":"p.jpg","localDateTime":"${day}T10:00:00Z",""" +
            """"exifInfo":{"make":"Pixel"}}"""

    private fun picture(name: String): Answer {
        val bitmap = drawing(name)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        return Answer(out.toByteArray())
    }

    /** The same one for the photos of the same subject: the first letter tells it. */
    private fun drawing(name: String): Bitmap {
        val bitmap = Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val random = Random(name.substringAfterLast('/')[0].code)
        val paint = Paint()
        for (i in 0 until 48) {
            paint.color = Color.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256))
            canvas.drawRect(i % 8 * 40f, i / 8 * 40f, i % 8 * 40f + 40, i / 8 * 40f + 40, paint)
        }
        return bitmap
    }

    private fun waitFor(
        text: String,
        part: Boolean = true,
    ) = compose.waitUntil(20_000) { compose.onAllNodesWithText(text, part).fetchSemanticsNodes().isNotEmpty() }

    /** The first question: what the login shows depends on the answer. */
    private fun findServer() {
        compose.onNodeWithText("Adresse de vos photos").performTextInput("http://127.0.0.1:${server.address.port}")
        compose.onNodeWithText("Continuer").performScrollTo().tap()
        until { model.state.value.server != null }
    }

    /** The trash is proposed; most of these tests begin with a trial. */
    private fun signIn(
        password: String = "secret",
        withTrash: Boolean = false,
    ) {
        val address = "http://127.0.0.1:${server.address.port}"
        // As those who chose it with their key, or before the trash was there.
        if (!withTrash) {
            return compose.runOnIdle { model.signIn(address, "mamie@exemple.fr", password, withTrash = false) }
        }
        findServer()
        compose.onNodeWithText("Adresse e-mail").performTextInput("mamie@exemple.fr")
        compose.onNodeWithText("Mot de passe").performTextInput(password)
        compose.onNodeWithText("Se connecter").performScrollTo().tap()
    }

    /** Android closed the app in the background; the person opens it again. */
    private fun restart() {
        model.viewModelScope.cancel()
        // Time enough for the last answers to be on disk: they are only in memory at first.
        runBlocking { model.written() }
        model = TriViewModel(context, Memory, { FaceReader { _, _ -> null } }, phone, access, away, charging)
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
        compose.onNodeWithText("Commencer").tap()
        waitFor("OK pour ces 3 séries")
        compose.onAllNodesWithText("Comparer les 2 photos")[0].performScrollTo().tap()
        compose.onNodeWithText("N’en garder aucune").tap()
        // The next scenes follow, then the series comes back.
        repeat(2) { compose.onNodeWithText("Garder ce choix").tap() }
        waitForFile(File(context.noBackupFilesDir, "waiting.json"), "\"changes\":{\"")

        restart()
        waitFor("Commencer")
        compose.onNodeWithText("Commencer").tap()
        waitFor("Aucune gardée sur 2")
        waitFor("OK pour ces 3 séries")
        compose.mainClock.advanceTimeBy(LOOK + 100)
        compose.onNodeWithText("OK pour ces 3 séries").tap()
        waitForFile(File(context.filesDir, "answers.json"), "\"kept\":[]")
        waitFor("Bravo, nouveau trophée gagné !")
        compose.onNodeWithText("Continuer").tap()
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
        try {
            compose.waitUntil(20_000) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
                done()
            }
        } catch (e: ComposeTimeoutException) {
            // A wait that fails once in a hundred runs, on another machine, must tell why.
            val now = model.state.value
            val log = ShadowLog.getLogsForTag("Florilege").takeLast(20).joinToString("\n") { it.msg }
            val scenes = "${now.waiting.size} waiting, finished ${now.finished}, lost ${now.connectionLost}"
            throw AssertionError("$scenes, goes on ${now.goesOn}, told ${charging.told.takeLast(3)}\n$log", e)
        }

    /** At the pace of a person: a second touch at the same place, less than a second later, is not one. */
    private fun SemanticsNodeInteraction.tap() {
        compose.mainClock.advanceTimeBy(LOOK + 100)
        performClick()
    }

    /** An OK, and what it won was seen. */
    private fun accept(series: List<Advice>) {
        model.accept(series)
        while (model.state.value.run { challengeWon != null || prizes.isNotEmpty() }) model.prizeSeen()
    }

    /** Only on the days when it asks for what was just done. */
    private fun challengeSeen() {
        if (model.state.value.challengeWon == null) return
        waitFor("Défi du jour relevé !")
        compose.onNodeWithText("Continuer").tap()
    }

    private fun turnTrashOn() {
        compose.onNodeWithText("Options").tap()
        compose.onNodeWithText("Mettre à la corbeille d’Immich", substring = true).performScrollTo().tap()
        signInAgain()
    }

    private fun signInAgain() {
        waitFor("Reconnectez-vous une fois")
        compose.onNodeWithText("Adresse e-mail").performTextInput("mamie@exemple.fr")
        compose.onNodeWithText("Mot de passe").performTextInput("secret")
        compose.onNodeWithText("Se connecter").performScrollTo().tap()
    }

    /** One day there is nothing left: nobody is stuck before that, however long the search is. */
    @Test
    fun `the last scenes are sorted to the very last one, even while the search goes on`() {
        options.edit().putString("order", "RECENT").commit()
        val rest = CountDownLatch(1)
        slow = rest
        signIn(withTrash = true)
        waitFor("Commencer")
        compose.onNodeWithText("Commencer").tap()
        waitFor("OK pour ces 2 séries")
        assertEquals(false, model.state.value.finished)
        compose.onNodeWithText("OK pour ces 2 séries").tap()
        until {
            model.state.value.waiting
                .isEmpty()
        }
        won()
        waitFor("Je prépare la suite")
        rest.countDown()
        // Alone, and the search is over: no need for ten of them.
        waitFor("OK pour cette série")
        until { model.state.value.finished }
        assertEquals(1, model.state.value.waiting.size)
        compose.onNodeWithText("OK pour cette série").tap()
        until {
            model.state.value.waiting
                .isEmpty()
        }
        won()
        waitFor("Bravo, c’est terminé !")
        assertEquals((PHOTOS - "x1").toSet(), AnswerStore(context).load().answered)
        until { trashed.size == 3 }
    }

    private fun won() =
        compose.runOnIdle {
            while (model.state.value.run { challengeWon != null || prizes.isNotEmpty() }) model.prizeSeen()
            model.rewardSeen()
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
            accept(
                model.state.value.series
                    .take(2),
            )
        }
        compose.runOnIdle { accept(model.state.value.series) }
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
    fun `this month over the years, and a photo that is never shown again`() {
        hasMonths = true
        signIn()
        until { model.state.value.memories.photos.size == 3 }
        assertEquals(1, calls.count { it.endsWith("timeline/buckets") })
        assertEquals(
            "one for each year, and the first look of the search",
            4,
            calls.count { it.endsWith("search/random") },
        )
        waitFor("au fil des ans")
        val id = "old${MONTHS[1].take(4)}"
        compose.onNodeWithContentDescription("Photo de ${MONTHS[1].take(4)}").performScrollTo().tap()
        until { "GET assets/$id" in calls }
        compose.onNodeWithText("Ne plus montrer cette photo").tap()
        compose.onNodeWithContentDescription("Retour").tap()
        // Two years are left: a single old photo, as for a young library.
        until {
            model.state.value.memories.photos
                .map { it.id } == listOf("old2000")
        }
        restart()
        until { model.state.value.finished }
        assertEquals(setOf(id), model.state.value.memories.hidden)
        compose.runOnIdle { model.signOut() }
        assertEquals(emptySet<String>(), model.state.value.memories.hidden)
    }

    @Test
    fun `the visitor of the first opening is still there once signed in`() {
        compose.runOnIdle { model.onStart() }
        val visitor = model.state.value.visitor
        assertTrue(visitor != null)
        signIn(withTrash = true)
        waitFor("Commencer")
        assertTrue(model.state.value.let { visitor == it.visitor || visitor in it.met })
    }

    @Test
    fun `the trash is on from the first sign in`() {
        signIn(withTrash = true)
        waitFor("Commencer")
        compose.onNodeWithText("Commencer").tap()
        waitFor("OK pour ces 3 séries")
        compose.mainClock.advanceTimeBy(LOOK + 100)
        compose.onNodeWithText("OK pour ces 3 séries").tap()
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
                accept(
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
    fun `the last OK can be taken back after the app was closed`() {
        signIn(withTrash = true)
        until { model.state.value.waiting.size == 3 && model.state.value.finished }
        compose.runOnIdle { accept(model.state.value.series) }
        until { trashed.size == 3 && model.state.value.pending == 0 }
        waitForFile(File(context.noBackupFilesDir, "last-done.json"), "a1")
        restart()
        until { model.state.value.canGoBack && model.state.value.finished }
        compose.runOnIdle { model.goBack() }
        assertEquals(3, model.state.value.waiting.size)
        until { trashed.isEmpty() && tagged.isEmpty() && model.state.value.pending == 0 }
        // Once.
        waitForFile(File(context.noBackupFilesDir, "last-done.json"), "\"scenes\":[]")
        restart()
        until { model.state.value.waiting.size == 3 }
        assertEquals(false, model.state.value.canGoBack)
    }

    @Test
    fun `the first search goes on without the app, tells once it is ready, and never comes again`() {
        broken = true
        signIn()
        until { away.isOn.value && model.state.value.goesOn }
        compose.runOnIdle { model.onStop() }
        broken = false
        until { model.state.value.waiting.size == 3 && away.told.isNotEmpty() }
        assertEquals("told once", listOf(true), away.told)
        assertEquals(false, away.isOn.value)
        // From what is on disk, and with nothing sorted yet.
        restart()
        until { model.state.value.finished }
        assertEquals(false, away.isOn.value)
        assertEquals(listOf(true), away.told)
    }

    @Test
    fun `while the phone charges the videos are compared and the series get ready, and nothing leaves`() {
        tells = true
        signIn(withTrash = true)
        until { model.state.value.waiting.size == 3 && model.state.value.finished && model.state.value.hasFilms }
        charging.told.clear()
        charge()
        until { !charging.isOn.value }
        assertEquals(3, model.state.value.waiting.size)
        assertEquals("asked for when the app was left", listOf(false), charging.planned)
        val whats = charging.told.map { it.what }.distinct()
        assertEquals(Charging.What.entries - Charging.What.WARM, whats)
        assertEquals(Charging.News(Charging.What.FILMS, 8, 8), charging.told.last { it.what == Charging.What.FILMS })
        assertEquals("nothing was answered", emptySet<String>(), trashed + tagged)
        assertEquals(
            "told in the options",
            3,
            model.state.value.prepared
                ?.series,
        )
        assertEquals("what the home screen tells waits for the person", null, model.state.value.library)
        compose.runOnIdle { model.onStart() }
        until { model.state.value.library != null }
    }

    @Test
    fun `while the phone charges, what was decided waits for the app to be opened`() {
        tells = true
        trashDown = true
        signIn(withTrash = true)
        until { model.state.value.waiting.size == 3 && model.state.value.finished }
        compose.runOnIdle {
            accept(
                model.state.value.series
                    .take(1),
            )
        }
        until { model.state.value.pending == 1 && wasRefused }
        charge()
        trashDown = false
        until { !charging.isOn.value }
        assertEquals(1, model.state.value.pending)
        assertEquals(emptySet<String>(), trashed)
        compose.runOnIdle { model.onStart() }
        until { trashed.size == 1 && model.state.value.pending == 0 }
    }

    @Test
    fun `a warm phone rests, and a lost server is asked again much later`() {
        tells = true
        signIn(withTrash = true)
        until { model.state.value.waiting.size == 3 && model.state.value.finished }
        charging.isWarm = true
        charge()
        until { charging.told.lastOrNull()?.what == Charging.What.WARM }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(10))
        assertEquals("nothing is done", 0, model.state.value.waiting.size)
        assertTrue(charging.isOn.value)
        charging.isWarm = false
        broken = true
        until { !charging.isOn.value }
        assertEquals(listOf(false, true), charging.planned)
    }

    @Test
    fun `nobody waits for a warm phone to be cool`() {
        tells = true
        signIn(withTrash = true)
        until { model.state.value.waiting.size == 3 && model.state.value.finished }
        charge()
        until { charging.told.lastOrNull()?.what == Charging.What.SERIES }
        charging.isWarm = true
        compose.runOnIdle { model.onStart() }
        until { model.state.value.waiting.size == 3 && model.state.value.finished }
    }

    /** The person had allowed the notifications in the settings of Android, and nothing told that this existed. */
    @Test
    fun `the work under charge is offered once, on its own screen, even when Android already agreed`() {
        tells = true
        options.edit().remove("chargeTold").commit()
        signIn(withTrash = true)
        until { model.state.value.waiting.size == 3 && model.state.value.finished }
        assertEquals("nobody knows yet what it is about", null, model.state.value.asking)
        assertEquals(false, model.state.value.prepares)
        compose.runOnIdle {
            accept(
                model.state.value.series
                    .take(1),
            )
        }
        waitFor("Préparer pendant la charge")
        compose.onNodeWithText("Rien d’autre à faire", substring = true).assertExists()
        // Seen, not answered: to come back to the app is not a yes.
        compose.runOnIdle {
            model.onStop()
            model.onStart()
        }
        until { model.state.value.asking == Ask.CHARGE }
        assertEquals(emptyList<Boolean>(), charging.planned)
        compose.runOnIdle { model.asked() }
        until { model.state.value.prepares == true && model.state.value.asking == null }
        compose.runOnIdle { model.onStop() }
        assertEquals(1, charging.planned.size)
        restart()
        until { model.state.value.finished }
        assertEquals("only once", null, model.state.value.asking)
        assertEquals(true, model.state.value.prepares)
    }

    @Test
    fun `without a yes, nothing goes on while the phone charges, and it is not offered again`() {
        tells = true
        options.edit().remove("chargeTold").commit()
        signIn(withTrash = true)
        until { model.state.value.waiting.size == 3 && model.state.value.finished }
        compose.runOnIdle {
            accept(
                model.state.value.series
                    .take(1),
            )
        }
        waitFor("Préparer pendant la charge")
        compose.onNodeWithText("Pas maintenant").tap()
        until { model.state.value.asking == null }
        compose.runOnIdle { model.onStop() }
        restart()
        until { model.state.value.finished }
        assertEquals(null, model.state.value.asking)
        assertEquals(emptyList<Boolean>(), charging.planned)
    }

    /** Else nothing would tell that the phone works, nor stop it. */
    @Test
    fun `nothing is planned without the notification, nor once it is turned off`() {
        signIn(withTrash = true)
        until { model.state.value.waiting.size == 3 }
        compose.runOnIdle { model.onStop() }
        assertEquals(emptyList<Boolean>(), charging.planned)
        compose.runOnIdle {
            model.onStart()
            model.setPrepares(true)
        }
        assertEquals(Ask.CHARGE, model.state.value.asking)
        tells = true
        compose.runOnIdle { model.asked() }
        until { model.state.value.prepares == true }
        compose.runOnIdle { model.onStop() }
        assertEquals(1, charging.planned.size)
        compose.runOnIdle {
            model.onStart()
            model.setPrepares(false)
            model.onStop()
        }
        assertEquals(1, charging.planned.size)
    }

    @Test
    fun `two versions of a photo sorted long ago come among the scenes, and the poor one leaves`() {
        hasCopies = true
        tagged += COPIES
        signIn(withTrash = true)
        until { model.state.value.finished }
        val waiting = model.state.value.waiting
        assertEquals(listOf(false, false, false, true), waiting.map { it.isCopies }.sorted())
        val copies = waiting.single { it.isCopies }
        assertEquals(listOf("k9", "k1"), copies.photos.map { it.id })
        restart()
        until { model.state.value.finished }
        assertEquals(
            "still there, though one is sorted",
            1,
            model.state.value.waiting
                .count { it.isCopies },
        )
        compose.runOnIdle {
            model.accept(
                listOf(
                    model.state.value.waiting
                        .single { it.isCopies },
                ),
            )
        }
        until { trashed.isNotEmpty() && model.state.value.pending == 0 }
        assertEquals(setOf("k1"), trashed)
        assertEquals("the two of long ago, and what left", 3, model.state.value.sorted)
        compose.runOnIdle { model.goBack() }
        until { trashed.isEmpty() && model.state.value.pending == 0 }
        assertTrue("as it was before", tagged.containsAll(COPIES))
        val again =
            model.state.value.waiting
                .single { it.isCopies }
        compose.runOnIdle {
            model.change(again, COPIES.toSet())
            model.accept(listOf(again))
        }
        assertTrue(
            model.state.value.reward
                ?.isLookedOver == true,
        )
        compose.runOnIdle { model.setOrder(Order.RECENT) }
        until { model.state.value.finished && model.state.value.waiting.size == 3 }
        assertEquals(
            "both were kept",
            0,
            model.state.value.waiting
                .count { it.isCopies },
        )
    }

    @Test
    fun `another order keeps what was corrected`() {
        signIn()
        until { model.state.value.waiting.size == 3 && model.state.value.finished }
        val scene = model.state.value.waiting[1]
        compose.runOnIdle { model.change(scene, emptySet()) }
        compose.runOnIdle { model.setOrder(Order.RECENT) }
        assertEquals(listOf(scene), model.state.value.waiting)
        until { model.state.value.waiting.size == 3 && model.state.value.finished }
        assertEquals(emptySet<String>(), model.state.value.kept(scene))
    }

    @Test
    fun `the years of the library are known`() {
        signIn()
        waitFor("Commencer")
        compose.runOnIdle { model.showAlbums() }
        until { model.state.value.years == mapOf(2024 to 7, 2012 to 3) }
    }

    @Test
    fun `the cleaning sends all but what is touched, page after page, and can be taken back`() {
        signIn()
        waitFor("Commencer")
        compose.onNodeWithText("Ménage").performScrollTo().tap()
        compose.onNodeWithText("Activer la corbeille").tap()
        signInAgain()
        until { model.state.value.trash }
        waitFor("Que voulez-vous nettoyer")
        compose.onNodeWithText("Captures d’écran").tap()
        waitFor("Mettre 12 photos à la corbeille")
        compose.onNodeWithContentDescription("Photo 1").tap()
        waitFor("Mettre 11 photos à la corbeille")
        compose.mainClock.advanceTimeBy(LOOK + 100)
        compose.onNodeWithText("Mettre 11 photos à la corbeille").tap()
        until { trashed.size == 11 && tagged.size == 1 && model.state.value.pending == 0 }
        assertEquals(setOf("s0"), tagged.toSet())
        // The first trophy does not wait for the end.
        waitFor("Bravo, nouveau trophée gagné !")
        compose.onNodeWithText("Premier OK").assertExists()
        compose.onNodeWithText("Continuer").tap()
        waitFor("+12 photos triées")
        compose.onNodeWithText("Encore 1 page avant la fin").assertExists()
        compose.onNodeWithText("Continuer").tap()
        waitFor("Mettre 3 photos à la corbeille")
        assertEquals(12, model.state.value.sorted)
        assertEquals("not a set", 0, model.state.value.answered)

        compose.onNodeWithText("Reprendre ces 12 photos").tap()
        until { trashed.isEmpty() && tagged.isEmpty() && model.state.value.pending == 0 }
        waitFor("Mettre 12 photos à la corbeille")
        assertEquals(0, model.state.value.sorted)

        compose.runOnIdle {
            repeat(2) {
                model.acceptTidy(
                    model.state.value.tidy!!
                        .page,
                )
            }
            assertEquals(15, model.state.value.sorted)
        }
        // Two at once: one after the other, then the end.
        challengeSeen()
        waitFor("Premier OK")
        compose.onNodeWithText("Continuer").tap()
        waitFor("12 photos de moins grâce au ménage")
        compose.onNodeWithText("Continuer").tap()
        waitFor("+15 photos triées")
        compose.onNodeWithText("Premier OK").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Rien d’autre à nettoyer ici !").assertExists()
        compose.onNodeWithText("Revenir à l’accueil").tap()
        waitFor("Que trier ?")
        assertEquals(null, model.state.value.tidy)
    }

    /** Nothing asks for an OK there any more: only the set at hand may go. */
    @Test
    fun `each choice between the versions of a video counts at once, for this video alone`() {
        signIn()
        waitFor("Commencer")
        // Once the server has told that there are some.
        waitFor("Vidéos")
        compose.onNodeWithText("Vidéos").performScrollTo().tap()
        compose.onNodeWithText("Activer la corbeille").tap()
        signInAgain()
        waitFor("Vidéos en double")
        compose.onNodeWithText("Vidéos en double").tap()
        waitFor("Mettre 3 vidéos à la corbeille")
        val sets =
            model.state.value.tidy!!
                .scenes
                .map { scene -> scene.photos.map { it.id } }
        assertEquals(3, sets.size)
        compose.onNodeWithContentDescription("Comparer les 2 versions, Vidéo 1 sur 3").performScrollTo().tap()
        compose.onNodeWithText("Garder ce choix").tap()
        until { trashed.toSet() == setOf(sets[0][1]) && tagged.toSet() == setOf(sets[0][0]) }
        waitFor("Premier OK")
        compose.onNodeWithText("Continuer").tap()
        waitFor("Revenir sur le dernier choix")
        compose.onNodeWithContentDescription("Comparer les 2 versions, Vidéo 1 sur 2").performScrollTo().tap()
        compose.onNodeWithText("N’en garder aucune").tap()
        until { trashed.toSet() == sets[1].toSet() + sets[0][1] }
        // On to the last one, at once.
        waitFor("Que gardez-vous")
        compose.onNodeWithText("Série 1 sur 2").assertDoesNotExist()
        compose.onNodeWithText("Les garder toutes").tap()
        until { tagged.toSet() == sets[2].toSet() + sets[0][0] && model.state.value.pending == 0 }
        assertEquals("nothing else left", 3, trashed.size)
        // The page is over: what the three of them brought.
        waitFor("+6 vidéos triées")
        compose.onNodeWithText("Encore 1 page avant la fin").assertExists()
        compose.onNodeWithText("Annuler le dernier OK").tap()
        until { tagged.toSet() == setOf(sets[0][0]) && model.state.value.pending == 0 }
        assertEquals("the others stay as they are", 3, trashed.size)
        waitFor("Mettre 1 vidéo à la corbeille")
        assertEquals(
            listOf(sets[2]),
            model.state.value.tidy!!
                .scenes
                .map { scene -> scene.photos.map { it.id } },
        )
    }

    @Test
    fun `an Immich that refuses the search of the reminders has none, and says no more`() {
        hasSmartSearch = true
        signIn()
        waitFor("Commencer")
        turnTrashOn()
        until { model.state.value.hasReminders }
        compose.runOnIdle { model.tidy(Clutter.REMINDERS) }
        until {
            model.state.value.tidy
                ?.finished == true
        }
        val tidy = model.state.value.tidy!!
        assertTrue(tidy.found.isEmpty() && !tidy.connectionLost)
    }

    @Test
    fun `a missed photo comes back from the trash, seen large first`() {
        signIn()
        waitFor("Commencer")
        turnTrashOn()
        until { model.state.value.trash && model.state.value.waiting.size == 3 }
        compose.runOnIdle { accept(model.state.value.series) }
        until { trashed.size == 3 && model.state.value.pending == 0 }
        compose.onNodeWithContentDescription("Retour").tap()
        compose.onNodeWithText("Corbeille").tap()
        until {
            model.state.value.removed
                ?.size == 3
        }
        val first =
            model.state.value.removed!!
                .first()
                .id
        trashDown = true
        compose.onNodeWithContentDescription("Photo 1").tap()
        compose.onNodeWithText("Reprendre cette photo").tap()
        until { model.state.value.removedLost }
        compose.onNodeWithText("Immich ne répond pas", substring = true).assertExists()
        assertEquals(3, trashed.size)
        trashDown = false
        compose.onNodeWithText("Reprendre cette photo").tap()
        until {
            model.state.value.removed!!
                .first()
                .isBack
        }
        assertTrue(first !in trashed && first in tagged)
        assertEquals(2, model.state.value.trashed)
    }

    @Test
    fun `through the browser, closed once, then up to the photos`() {
        takesPassword = false
        findServer()
        // The only way that this Immich takes comes first.
        compose.onNodeWithText("Mot de passe").assertDoesNotExist()

        fun open() {
            compose.onNodeWithText("Ouvrir la page de connexion").performScrollTo().tap()
            until { model.state.value.ssoPage == "https://sso.example/login" }
            compose.runOnIdle { model.ssoShown(hasBrowser = true) }
            assertEquals("opened once", null, model.state.value.ssoPage)
            assertTrue(model.state.value.signingIn)
        }
        open()
        val old = "app.immich:/oauth-callback?code=c&state=$ssoState"
        compose.runOnIdle { model.ssoAnswered(null) }
        until { !model.state.value.signingIn }
        assertEquals("closed on purpose: nothing to say", null, model.state.value.problem)
        // The answer to a page that was given up.
        open()
        compose.runOnIdle { model.ssoAnswered(old) }
        until { model.state.value.problem == ConnectionProblem.SSO_REFUSED }
        assertTrue(calls.none { it == "POST oauth/callback" })
        open()
        compose.runOnIdle { model.ssoAnswered("app.immich:/oauth-callback?code=c&state=$ssoState") }
        waitFor("Bonjour Mamie")
        assertEquals(KEY, Memory.kept?.apiKey)
        assertEquals(1, calls.count { it == "POST api-keys" })
        assertTrue("POST auth/logout" in calls)
        assertTrue("POST auth/login" !in calls)
    }

    @Test
    fun `without a browser for it, the person is told`() {
        compose.runOnIdle { model.signInWithSso("http://127.0.0.1:${server.address.port}") }
        until { model.state.value.ssoPage != null }
        compose.runOnIdle { model.ssoShown(hasBrowser = false) }
        waitFor("Aucun navigateur de ce téléphone")
        assertTrue(!model.state.value.signingIn)
        // Android stopped the app while the browser was open: said too, and nothing breaks.
        compose.runOnIdle { model.ssoAnswered("app.immich:/oauth-callback?code=c&state=x") }
        waitFor("Immich a refusé")
    }

    @Test
    fun `with a key, and what was sorted before the installation counts`() {
        tagged += listOf("old1", "old2", "old3")
        findServer()
        compose.onNodeWithText("Utiliser une clé d’API").performScrollTo().tap()
        compose.onNodeWithText("Clé d’API").performScrollTo().performTextInput("my key")
        compose.onNodeWithText("Se connecter").performScrollTo().tap()
        waitFor("Bonjour Mamie")
        until { model.state.value.sorted == 3 }
        assertEquals("my key", Memory.kept?.apiKey)
        assertTrue(calls.none { it.startsWith("POST auth") || it == "POST api-keys" })
        // The rights are there already: no other sign in.
        compose.runOnIdle { model.setTrash(true) }
        until { model.state.value.trash && model.state.value.waiting.size == 3 }
        compose.runOnIdle { accept(model.state.value.series) }
        until { trashed.size == 3 && model.state.value.pending == 0 }
        assertEquals(9, model.state.value.sorted)
        restart()
        until { model.state.value.finished }
        assertEquals("not counted twice", 9, model.state.value.sorted)
        compose.runOnIdle { model.signOut() }
        assertEquals(0, model.state.value.sorted)
    }

    private fun sortAll() {
        signIn(withTrash = true)
        until { model.state.value.waiting.size == 3 && model.state.value.kept != Kept.UNKNOWN }
        compose.runOnIdle { accept(model.state.value.series) }
        until { trashed.size == 3 && model.state.value.pending == 0 }
    }

    @Test
    fun `the figures come back once the app is installed again`() {
        sortAll()
        val before = model.state.value
        // The person closes the app at once: this does not wait.
        compose.runOnIdle { model.onStop() }
        // A slow machine writes them once before the last answer, then again.
        until { notes.isNotEmpty() && notes.values.all { "\"photos\":${before.sorted}" in it } }
        assertTrue("figures, and no photo", notes.values.none { note -> PHOTOS.any { "\"$it\"" in note } })

        // Android stops the app before it removes its files: nothing is written after that.
        model.viewModelScope.cancel()
        runBlocking { model.written() }
        listOf(context.filesDir, context.noBackupFilesDir).forEach { dir ->
            dir.listFiles()?.forEach {
                it.deleteRecursively()
            }
        }
        context
            .getSharedPreferences("options", 0)
            .edit()
            .clear()
            .commit()
        Memory.kept = null
        restart()
        assertEquals(0, model.state.value.sorted)
        signIn(withTrash = true)
        until { model.state.value.kept == Kept.IN_IMMICH && model.state.value.sorted > 0 }
        until { calls.last { it.endsWith("search/statistics") }.isNotEmpty() && model.state.value.finished }
        val after = model.state.value
        assertEquals("not counted twice", before.sorted, after.sorted)
        assertEquals(before.spare to before.spareBytes, after.spare to after.spareBytes)
        assertEquals(before.trashed, after.trashed)
        assertEquals(before.trophies, after.trophies)
        assertEquals(before.week, after.week)
        assertEquals("nothing was answered on this phone", 0, after.answered)
        // Nor the next time, without asking.
        restart()
        assertEquals(before.sorted, model.state.value.sorted)
    }

    @Test
    fun `a key of an earlier version is replaced, if the person agrees`() {
        keyIsRecent = false
        sortAll()
        assertEquals(Kept.KEY_TOO_OLD, model.state.value.kept)
        assertTrue(notes.isEmpty())
        val sorted = model.state.value.sorted
        waitFor("Vos chiffres")
        compose.onNodeWithText("Vos chiffres").performScrollTo().tap()
        waitFor("nouveaux droits")
        keyIsRecent = true
        signInAgain()
        until { model.state.value.kept == Kept.IN_IMMICH }
        assertTrue(model.state.value.trash)
        assertEquals(sorted, model.state.value.sorted)
        compose.runOnIdle { model.onStop() }
        until { notes.isNotEmpty() }
    }

    @Test
    fun `the family compares its figures in a shared album, each one if they wish`() {
        comments["q"] = "me" to "Quelle belle plage"
        sortAll()
        assertTrue("nothing in any album", calls.none { it == "POST activities" })
        openFamily()
        compose.onNodeWithText("Bretagne").tap()
        assertTrue("not before the answer", calls.none { it == "POST activities" })
        compose.onNodeWithText("Montrer mes chiffres").tap()
        waitFor("Mamie (vous)")
        assertEquals(2, comments.size)
        assertTrue(comments.values.any { it.first == "me" && "📷 6 " in it.second })

        // The next opening says it again only if it changed.
        restart()
        until {
            model.state.value.family.scores
                ?.size == 1
        }
        assertEquals(2, comments.size)
        assertEquals("Bretagne", model.state.value.family.album)

        // Back after a while, the others are up to date.
        comments["p"] = "papi" to "🌸 Florilège · 📷 500 · 💾 2.0 GB · 🔥 3"
        ShadowSystemClock.advanceBy(Duration.ofMinutes(11))
        compose.runOnIdle { model.onStart() }
        until {
            model.state.value.family.scores
                ?.size == 2
        }
        albumGone = true
        compose.runOnIdle { model.showFamily() }
        until { model.state.value.family.isGone }
        assertEquals(false, model.state.value.family.isOn)
    }

    @Test
    fun `the app joins the family by itself where its scores are, and never comes back once left`() {
        comments["p"] = "papi" to "🌸 Florilège · 📷 500 · 💾 2.0 GB · 🔥 3"
        sortAll()
        until { model.state.value.family.isOn }
        restart()
        until {
            model.state.value.family.scores
                ?.size == 2
        }
        assertEquals(2, comments.size)
        waitFor("dans l’album partagé « Bretagne »")
        assertTrue("said until the answer", model.state.value.family.isNew)
        compose.runOnIdle { model.stayInFamily() }
        assertEquals(false, model.state.value.family.isNew)
        compose.runOnIdle { model.leaveFamily() }
        until { model.state.value.family.hasLeft }
        until { comments.keys == setOf("p") }
        restart()
        waitFor("Trophées :")
        until { !model.state.value.family.isOn && model.state.value.library != null }
        compose.runOnIdle { model.onStop() }
        compose.waitForIdle()
        assertEquals(setOf("p"), comments.keys)
        assertTrue(model.state.value.family.hasLeft)
    }

    private fun openFamily() {
        compose.onNodeWithText("En famille").performScrollTo().tap()
        waitFor("Bretagne")
    }

    @Test
    fun `an album is sorted alone, and the rest is still there after`() {
        signIn()
        waitFor("Commencer")
        until { model.state.value.waiting.size == 3 }
        compose.onNodeWithText("Toute la photothèque").performScrollTo().tap()
        waitFor("Bretagne")
        compose.onNodeWithText("Bretagne").performScrollTo().tap()
        until { model.state.value.waiting.size == 1 && model.state.value.finished }
        // Straight to the photos, not to the home screen.
        waitFor("Le choix proposé")
        restart()
        until { model.state.value.waiting.size == 1 }
        compose.runOnIdle {
            accept(model.state.value.series)
            model.rewardSeen()
        }
        waitFor("Continuer le tri")
        compose.onNodeWithText("Continuer le tri").tap()
        waitFor("Bravo, c’est trié !")
        compose.onNodeWithText("Continuer avec toute la photothèque").tap()
        until { model.state.value.waiting.size == 2 && model.state.value.finished }

        // Out of the list, until Immich has something new in it.
        fun albums(): List<Album>? {
            compose.runOnIdle { model.showAlbums() }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
            return model.state.value.albums
        }
        until { albums()?.isEmpty() == true && model.state.value.albumsDone == 1 }
        albumChanged = "2025-09-01"
        // Kept as soon as seen: an answer asked for before the change may still come after it.
        var changed: Album? = null
        until {
            changed = albums()?.singleOrNull()
            changed != null && model.state.value.albumsDone == 0
        }

        // Nothing at all in it this time: said, then the whole library again.
        compose.runOnIdle { model.select(Selection(changed!!)) }
        waitFor("Parfait !")
        compose.onNodeWithText("Continuer avec toute la photothèque").tap()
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
            accept(
                model.state.value.series
                    .take(1),
            )
        }
        until { trashed.size == 1 && model.state.value.pending == 0 }
        assertEquals("not asked for", null, model.state.value.phone.request)
        compose.onNodeWithContentDescription("Retour").tap()
        compose.onNodeWithText("Les mettre aussi à la corbeille du téléphone").performScrollTo().tap()
        // What was sorted before counts too.
        answerPhone()
        assertEquals(trashed.toSet(), phone.trash.toSet())

        // Without the right to do it alone, Android asks: only when the person is ready for it.
        phone.allowed = false
        compose.runOnIdle { accept(model.state.value.series) }
        until { model.state.value.phone.waiting == 2 }
        assertEquals(1, phone.trash.size)
        waitFor("2 photos à mettre à la corbeille du téléphone")
        compose.onNodeWithText("Continuer").performScrollTo().tap()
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

    /** Same names and same files as in Immich, for the day they are there too. */
    private fun fillPhone() {
        phone.own +=
            (PHOTOS - "x1").map { name ->
                val taken =
                    Instant.parse("2020-01-01T10:00:00Z").plusSeconds(86_400L * name[0].code + name[1].digitToInt())
                val time = taken.toEpochMilli()
                PhonePhoto(Photo("content://media/$name", "$name.jpg", time, 4000, 3000, fileSize = size(name)))
            }
    }

    private fun usePhone() {
        fillPhone()
        compose.onNodeWithText("Je n’ai pas de serveur Immich").tap()
        compose.onNodeWithText("J’ai compris").tap()
        until { model.state.value.waiting.size == 3 && model.state.value.finished }
    }

    @Test
    fun `without Immich the phone has its own trash, and all of it is known the day Immich comes`() {
        usePhone()
        waitFor("Ensuite, elles sont perdues")
        compose.runOnIdle { accept(model.state.value.series) }
        answerPhone()
        until { model.state.value.trashed == 3 }
        compose.runOnIdle { model.goBack() }
        answerPhone()
        until { model.state.value.waiting.size == 3 && phone.trash.isEmpty() }
        compose.runOnIdle { accept(model.state.value.series) }
        answerPhone()
        until { model.state.value.trashed == 3 }
        val aside = phone.trash.map { it.substringAfterLast('/') }.toSet()
        assertEquals("nothing leaves the phone", emptyList<String>(), calls)
        restart()
        until { model.state.value.finished }
        assertEquals("nothing twice", emptyList<Any>(), model.state.value.waiting)

        compose.runOnIdle { model.linkImmich() }
        signIn(withTrash = true)
        until { model.state.value.run { !isLocal && finished && leftovers == 3 } }
        assertEquals(6, model.state.value.sorted)
        assertEquals("sorted on the phone", emptyList<Any>(), model.state.value.waiting)
        waitFor("3 photos non gardées sont encore dans Immich")
        compose.onNodeWithText("Les mettre à la corbeille d’Immich").performScrollTo().tap()
        until { trashed.size == 3 }
        assertEquals(aside, trashed.toSet())
    }

    @Test
    fun `without Immich and without the right to do it alone, the photos wait for the person`() {
        phone.allowed = false
        usePhone()
        assertEquals("too early to make sense", null, model.state.value.asking)
        compose.runOnIdle {
            accept(
                model.state.value.series
                    .take(1),
            )
        }
        until { model.state.value.phone.waiting == 1 }
        assertEquals("still there", 0, model.state.value.trashed)
        compose.runOnIdle { accept(model.state.value.series) }
        until { model.state.value.phone.waiting == 3 }
        // Meanwhile somebody removed the photo that was kept: the other one of the scene stays.
        until { ":true}" in session().substringAfter("\"phone\":") }
        val aside = Regex("""content://media/..(?=":true)""").findAll(session()).mapTo(HashSet()) { it.value }
        val kept = phone.own.first { it.photo.id !in aside }
        phone.own -= kept
        compose.runOnIdle { model.sortPhone(asked = true) }
        answerPhone()
        assertEquals(2, phone.trash.size)
        assertTrue(phone.trash.none { it.substringAfterLast('/')[0] == kept.photo.id.substringAfterLast('/')[0] })

        // The second time, the person knows what it is about; asked once.
        compose.runOnIdle { model.goBack() }
        until { model.state.value.phone.waiting > 0 }
        compose.runOnIdle { model.answerPhone() }
        assertEquals(Ask.MANAGE, model.state.value.asking)
        compose.runOnIdle { model.forgetAsk() }
        compose.runOnIdle { model.answerPhone() }
        assertEquals(null, model.state.value.asking)
        answerPhone()
        until { phone.trash.size < 2 }
    }

    private fun session(): String {
        runBlocking { model.written() }
        return File(context.filesDir, "answers.json").readText()
    }

    @Test
    fun `each question of Android is explained first, and a no is respected`() {
        fillPhone()
        phone.readable = false
        compose.onNodeWithText("Je n’ai pas de serveur Immich").tap()
        compose.onNodeWithText("J’ai compris").tap()
        compose.onNodeWithText("Voir vos photos").assertExists()
        assertEquals("not yet", emptyList<Ask>(), asked)
        compose.onNodeWithText("Pas maintenant").tap()
        compose.onNodeWithText("Où sont vos photos ?").assertExists()

        compose.onNodeWithText("Je n’ai pas de serveur Immich").tap()
        compose.onNodeWithText("J’ai compris").tap()
        compose.onNodeWithText("Continuer").tap()
        assertEquals(listOf(Ask.PHOTOS), asked)
        compose.runOnIdle { model.asked() }
        waitFor("Android ne me laisse pas voir")
        assertTrue(!model.state.value.signedIn)
        phone.readable = true
        compose.runOnIdle { model.asked() }
        until { model.state.value.waiting.size == 3 }

        // Taken back in the settings.
        phone.readable = false
        restart()
        waitFor("Voir vos photos")
    }

    @Test
    fun `an Immich at home needs the word of the person on the newest Android`() {
        homeAllowed = false
        signIn()
        waitFor("Joindre Immich à la maison")
        assertEquals("not even tried", emptyList<String>(), calls)
        homeAllowed = true
        compose.runOnIdle { model.asked() }
        waitFor("Commencer")
    }

    @Test
    fun `without a trash on the server, the option stays off and the trial goes on`() {
        hasTrash = false
        signIn()
        waitFor("Commencer")
        val key = Memory.kept
        turnTrashOn()
        waitFor("La corbeille d’Immich est éteinte")
        assertEquals("the key that works is kept", key, Memory.kept)
        compose.runOnIdle { model.forgetTrash() }
        until { model.state.value.waiting.size == 3 }
        compose.runOnIdle { accept(model.state.value.series) }
        assertEquals(0, model.state.value.pending)
        assertEquals(3, model.state.value.aside)
    }

    @Test
    fun `without a trash on the server, the sign in says so, and works once it is turned off`() {
        hasTrash = false
        signIn(withTrash = true)
        waitFor("continuez sans elle")
        assertEquals(null, Memory.kept)
        compose.onNodeWithText("Mettre à la corbeille d’Immich", substring = true).performScrollTo().tap()
        compose.onNodeWithText("Se connecter").performScrollTo().tap()
        waitFor("Commencer")
        assertEquals(false, model.state.value.trash)
    }

    @Test
    fun `the answers of the trial are only done once asked`() {
        signIn()
        waitFor("Commencer")
        until { model.state.value.waiting.size == 3 }
        compose.runOnIdle { accept(model.state.value.series) }
        turnTrashOn()
        until { model.state.value.trash }
        waitFor("3 photos non gardées pendant l’essai")
        assertTrue(trashed.isEmpty())
        compose.onNodeWithText("Les mettre à la corbeille").performScrollTo().tap()
        waitFor("iront à la corbeille")
        assertTrue(trashed.isEmpty())
        compose.onAllNodesWithText("Les mettre à la corbeille")[1].tap()
        until { trashed.size == 3 && model.state.value.aside == 0 }
    }

    @Test
    fun `a wrong password can be typed again`() {
        signIn("wrong", withTrash = true)
        waitFor("mot de passe est incorrect")
        compose.onNodeWithText("Adresse e-mail").assertExists()
        assertEquals(null, Memory.kept)
    }

    @Test
    fun `a key removed on the server asks to sign in again`() {
        signIn()
        until { model.state.value.waiting.size == 3 }
        compose.runOnIdle {
            accept(
                model.state.value.series
                    .take(1),
            )
        }
        val sorted = model.state.value.sorted
        assertTrue(sorted > 0)
        keyRefused = true
        restart()
        waitFor("Immich ne reconnaît plus ce téléphone")
        // Also the next time: the address is still there, and the reason.
        restart()
        waitFor("Immich ne reconnaît plus ce téléphone")
        compose.onNodeWithText("http://127.0.0.1:${server.address.port}").assertExists()
        keyRefused = false
        // A mistake then says so, and not again that the key is refused.
        compose.onNodeWithText("Adresse e-mail").performTextInput("mamie@exemple.fr")
        compose.onNodeWithText("Mot de passe").performTextInput("wrong")
        compose.onNodeWithText("Se connecter").performScrollTo().tap()
        waitFor("mot de passe est incorrect")
        compose.onNodeWithText("Mot de passe").performTextClearance()
        compose.onNodeWithText("Mot de passe").performTextInput("secret")
        compose.onNodeWithText("Se connecter").performScrollTo().tap()
        until { model.state.value.signedIn }
        assertEquals("the sorting is kept", sorted, model.state.value.sorted)
    }

    @Test
    fun `another account after a refused key does not get the sorting of the first`() {
        signIn()
        until { model.state.value.waiting.size == 3 }
        compose.runOnIdle { accept(model.state.value.series) }
        Memory.kept = Memory.kept?.copy(userId = "somebody else")
        Memory.expire()
        restart()
        compose.runOnIdle { model.signIn("http://127.0.0.1:${server.address.port}", "mamie@exemple.fr", "secret") }
        until { model.state.value.signedIn }
        assertEquals(0, model.state.value.sorted)
    }

    @Test
    fun `an answer that makes no sense stops without a crash, and can be tried again`() {
        broken = true
        signIn()
        waitFor("Commencer")
        compose.onNodeWithText("Commencer").tap()
        waitFor("Réessayer")
        broken = false
        compose.onNodeWithText("Réessayer").tap()
        waitFor("OK pour ces 3 séries")
    }

    @Test
    fun `the work starts again by itself when the network is back`() {
        broken = true
        signIn()
        waitFor("Commencer")
        compose.onNodeWithText("Commencer").tap()
        waitFor("Je réessaie tout seul")
        broken = false
        waitFor("OK pour ces 3 séries")
    }

    // FileProvider remembers the first folder it saw, and each Android has its own: ReportTest has the latest one.
    @Test
    @Config(sdk = [31])
    fun `the last failure goes with the results, then leaves the phone`() {
        fun report() =
            runBlocking { model.report() }.let {
                val file = IntentCompat.getParcelableExtra(it, Intent.EXTRA_STREAM, Uri::class.java)!!
                context.contentResolver.openInputStream(file)!!.use { text -> text.readBytes().decodeToString() }
            }
        assertTrue("\"crash\":null" in report())
        Crash.file(context).writeText("java.lang.Error")
        assertTrue("java.lang.Error" in report())
        assertTrue(!Crash.file(context).exists())
        assertTrue("sent the second time", "java.lang.Error" in report())
    }

    private companion object {
        const val KEY = "api-key-of-the-test"
        const val LOGIN = """{"accessToken":"t","userId":"me","name":"Mamie"}"""
        val MONTHS = (1L..3L).map { "${LocalDate.now().withDayOfMonth(1).minusYears(it)}" }
        val PHOTOS = listOf("c2", "c1", "b2", "b1", "a2", "a1", "x1")
        val SCREENSHOTS = List(15) { "s$it" }

        val COPIES = listOf("k1", "k9")

        /** Each one, then its copy. */
        val FILMS = List(4) { listOf("v$it", "w$it") }.flatten()
    }
}
