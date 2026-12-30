package co.milcent.florilege.immich

import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.Confidence
import co.milcent.florilege.engine.Raster
import co.milcent.florilege.faces.ModelFaceReader
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URI
import java.time.LocalDate
import java.time.YearMonth
import javax.imageio.ImageIO

/**
 * Runs against a real Immich filled by scripts/dev/fake-library.py; skipped without IMMICH_TEST_URL.
 */
class RealServerTest {
    private val url: String? = System.getenv("IMMICH_TEST_URL")
    private val email = System.getenv("IMMICH_TEST_EMAIL").orEmpty()
    private val password = System.getenv("IMMICH_TEST_PASSWORD").orEmpty()
    private val connector = Connector("Florilège (test)")

    private fun decode(bytes: ByteArray): Raster? =
        ImageIO.read(bytes.inputStream())?.let {
            Raster(it.width, it.height, it.getRGB(0, 0, it.width, it.height, null, 0, it.width))
        }

    @Test
    fun `a wrong password is told apart from a wrong address`() {
        assumeNotNull(url)
        val wrong = assertThrows(ConnectionFailure::class.java) { connector.connect(url!!, email, "nope") }
        assertEquals(ConnectionProblem.WRONG_PASSWORD, wrong.problem)
        val lost = assertThrows(ConnectionFailure::class.java) { connector.connect("127.0.0.1:9", email, password) }
        assertEquals(ConnectionProblem.NOT_FOUND, lost.problem)
        assertEquals(2, lost.suppressed.size)
    }

    /** With an Immich that signs in through scripts/dev/fake-sso.py, and nothing else. */
    @Test
    fun `through the browser, without any password in Immich`() {
        val address = System.getenv("IMMICH_TEST_SSO_URL")
        assumeNotNull(address)
        val refused = assertThrows(ConnectionFailure::class.java) { connector.connect(address, "a@example.org", "b") }
        assertEquals(ConnectionProblem.PASSWORD_LOGIN_OFF, refused.problem)
        val sso = connector.startSso(address, canTrash = true)
        // What the browser does: that service signs in without asking.
        val page = URI(sso.page).toURL().openConnection() as HttpURLConnection
        page.instanceFollowRedirects = false
        val connection = connector.finishSso(sso, page.getHeaderField("Location"), canTrash = true)
        assertEquals("Mamie", connection.userName)
        val key = ImmichApi(connection.origin, Credential.ApiKey(connection.apiKey)).currentApiKey()
        assertEquals((Connector.READ + Connector.CHANGE + Connector.EXTRA).toSet(), key.permissions.toSet())
        val again =
            assertThrows(ConnectionFailure::class.java) { connector.finishSso(sso, page.getHeaderField("Location")) }
        assertTrue(again.problem in setOf(ConnectionProblem.SSO_REFUSED, ConnectionProblem.REFUSED))
        println("Used twice: ${again.problem}, ${again.cause?.message}")
    }

    @Test
    fun `the key is created alone, read only, and replaced at the next login`() {
        assumeNotNull(url)
        connector.connect(url!!, email, password)
        val connection = connector.connect(url, email, password)
        val key = ImmichApi(connection.origin, Credential.ApiKey(connection.apiKey)).currentApiKey()
        assertEquals(Connector.READ.toSet(), key.permissions.toSet())

        val login = ImmichApi(connection.origin).login(email, password)
        val session = ImmichApi(connection.origin, Credential.Session(login.accessToken))
        assertEquals(1, session.apiKeys().count { it.name == key.name })
        session.logout()

        val delete = URI("${connection.origin}/api/assets").toURL().openConnection() as HttpURLConnection
        delete.requestMethod = "DELETE"
        delete.doOutput = true
        delete.setRequestProperty("Content-Type", "application/json")
        delete.setRequestProperty("x-api-key", connection.apiKey)
        delete.outputStream.use { it.write("""{"ids":["${key.id}"]}""".encodeToByteArray()) }
        assertEquals(403, delete.responseCode)
    }

    @Test
    fun `the simulation finds the planted scenes`() {
        assumeNotNull(url)
        val connection = connector.connect(url!!, email, password)
        val api = ImmichApi(connection.origin, Credential.ApiKey(connection.apiKey))
        val found: List<Advice> =
            runBlocking {
                Simulation(ImmichSource(api, connection.userId), { decode(api.preview(it)) }, ModelFaceReader())
                    .run(Order.RECENT)
                    .toList()
                    .flatMap { it.scenes }
            }
        for (a in found) {
            println("${a.confidence} best=${a.best.fileName} ${a.reasons}")
            for (p in a.photos) {
                println("   ${p.fileName} ${if (p.id in a.remove) "remove" else "keep"} ${a.details[p.id]}")
            }
        }

        fun scene(prefix: String) = found.filter { a -> a.photos.any { it.fileName.startsWith(prefix) } }

        fun check(
            prefix: String,
            confidence: Confidence,
            best: String,
        ) {
            val advice = scene(prefix).single()
            assertEquals(prefix, confidence, advice.confidence)
            assertEquals(prefix, best, advice.best.fileName)
            assertEquals(prefix, advice.photos.size - 1, advice.remove.size)
        }
        check("portrait", Confidence.LIKELY, "portrait-open.jpg")
        check("cat", Confidence.LIKELY, "cat-sharp.jpg")
        check("burger", Confidence.SURE, "burger-original.jpg")
        assertTrue(scene("favorite").all { a -> a.photos.none { it.isFavorite && it.id in a.remove } })
        assertTrue(scene("bracket").all { it.remove.isEmpty() })
        assertTrue(scene("framing").isEmpty())
        assertEquals(LibraryCount(images = 13, videos = 0), api.count())
    }

    /** Ends as it began: this library serves for the other tests. */
    @Test
    fun `sorted photos go to the trash and come back, and are not proposed again`() {
        assumeNotNull(url)
        val connection = connector.connect(url!!, email, password, canTrash = true)
        val api = ImmichApi(connection.origin, Credential.ApiKey(connection.apiKey))
        assertEquals(
            (Connector.READ + Connector.CHANGE + Connector.EXTRA).toSet(),
            api.currentApiKey().permissions.toSet(),
        )
        val pages = generateSequence(api.photos(null)) { page -> page.nextCursor?.let { api.photos(it) } }
        val assets = pages.flatMap { it.items }.toList()

        fun id(name: String) = assets.single { it.ownerId == connection.userId && it.originalFileName == name }.id
        val decision = Decision(setOf(id("cat-sharp.jpg")), setOf(id("cat-soft.jpg"), id("favorite-soft.jpg")))
        val partner = assets.first { it.ownerId != connection.userId }.id
        val trash = Trash(api, connection.userId)
        try {
            val loved = api.asset(id("favorite-soft.jpg")).isFavorite
            val done = trash.apply(decision.copy(spare = decision.spare + partner))
            assertEquals(if (loved) 1 else 2, done.trashed.size)
            assertTrue(api.asset(id("cat-soft.jpg")).isTrashed)
            assertEquals(false, api.asset(partner).isTrashed)
            val file = assets.single { it.id == id("cat-sharp.jpg") }.checksum
            assertEquals("the file itself is not changed", file, api.asset(id("cat-sharp.jpg")).checksum)
            // As a phone where the app was just installed.
            val sorted = api.sortedTags()
            val fresh =
                generateSequence(api.photos(null, sorted)) {
                    it.nextCursor?.let { next ->
                        api.photos(next, sorted)
                    }
                }
            val left =
                fresh
                    .flatMap { it.items }
                    .filter { it.ownerId == connection.userId && !it.isTrashed }
                    .map { it.originalFileName }
                    .toList()
            assertTrue(left.none { it.startsWith("cat") })
            assertEquals(done.trashed.toList(), trash.stillThere(done.trashed.toList()))
            val tagged = api.countTagged(checkNotNull(sorted))
            trash.recover(id("cat-soft.jpg"))
            assertEquals(false, api.asset(id("cat-soft.jpg")).isTrashed)
            assertEquals(tagged + 1, api.countTagged(sorted))
            // Twice changes nothing.
            trash.apply(decision)
        } finally {
            trash.undo(decision)
        }
        assertEquals(false, api.asset(id("cat-soft.jpg")).isTrashed)
        assertEquals(assets.size, pages.sumOf { it.items.size })
        val tag = api.sortedTags()
        val untagged = generateSequence(api.photos(null, tag)) { page -> page.nextCursor?.let { api.photos(it, tag) } }
        assertEquals(assets.size, untagged.sumOf { it.items.size })
    }

    /** Ends as it began. */
    @Test
    fun `the figures are found again by another installation, and moved with the oldest photos`() {
        assumeNotNull(url)
        val connection = connector.connect(url!!, email, password, canTrash = true)
        val api = ImmichApi(connection.origin, Credential.ApiKey(connection.apiKey))
        assumeTrue("nothing may be sorted there", api.sortedTags().sumOf { api.countTagged(listOf(it)) } == 0)
        val photos = generateSequence(api.photos(null)) { page -> page.nextCursor?.let { api.photos(it) } }
        val own =
            photos
                .flatMap { it.items }
                .filter { it.ownerId == connection.userId && !it.isTrashed }
                .map { it.id }
                .toList()
        val tag = api.createTag(Trash.TAG)

        fun figures(count: Int) = JsonObject(mapOf("photos" to JsonPrimitive(count)))
        try {
            val first = FigureNotes(api)
            assertEquals(false, first.write("a", figures(1), emptyMap()))
            api.tag(tag, own.take(4))
            assertTrue(first.write("a", figures(4), emptyMap()))
            val second = FigureNotes(api)
            assertEquals(mapOf("a" to figures(4)), second.read())
            // The last ones of the list are the oldest.
            api.tag(tag, own.takeLast(4))
            assertTrue(second.write("b", figures(8), second.read()))
            assertEquals(mapOf("a" to figures(4), "b" to figures(8)), FigureNotes(api).read())
            assertTrue("nothing is left behind", own.take(4).all { api.metadata(it).isEmpty() })
        } finally {
            (own.take(4) + own.takeLast(4)).forEach { id ->
                api.metadata(id).forEach { api.removeMetadata(id, it.key) }
            }
            api.untag(tag, own.take(4) + own.takeLast(4))
        }
    }

    @Test
    fun `a score is one comment in a shared album`() {
        assumeNotNull(url)
        val connection = connector.connect(url!!, email, password, canTrash = true)
        val api = ImmichApi(connection.origin, Credential.ApiKey(connection.apiKey))
        val album = api.sharedAlbums().firstOrNull()
        assumeNotNull("needs a shared album", album)
        val family = Family(api, connection.userId, album!!.id)
        val before = family.scores().filter { it.userId != connection.userId }
        family.share(312, 1_234_000_000, 40)
        family.share(320, 1_300_000_000, 48)
        val mine = family.scores().single { it.userId == connection.userId }
        assertNotNull("known by its scores", Family.find(api))
        assertEquals(FamilyScore(connection.userId, connection.userName, 320, 1_300_000_000, 48), mine)
        family.leave()
        assertEquals(before, family.scores())
    }

    @Test
    fun `an album and a period are understood by the server`() {
        assumeNotNull(url)
        val connection = connector.connect(url!!, email, password)
        val api = ImmichApi(connection.origin, Credential.ApiKey(connection.apiKey))
        api.albums()
        assertEquals(
            0,
            api.photos(null, selection = Selection.of(LocalDate.of(1901, 1, 1), LocalDate.of(1901, 2, 1))).items.size,
        )
        val some = api.photos(null, selection = Selection.of(LocalDate.of(1990, 1, 1), LocalDate.now().plusDays(1)))
        assertTrue(some.items.isNotEmpty())
        val album = Album("00000000-0000-4000-8000-000000000000", "none")
        val gone = assertThrows(ImmichException::class.java) { api.photos(null, selection = Selection(album)) }
        assertEquals("what the app then expects", 400, gone.status)
    }

    @Test
    fun `the years are those of the photos`() {
        assumeNotNull(url)
        val connection = connector.connect(url!!, email, password)
        val api = ImmichApi(connection.origin, Credential.ApiKey(connection.apiKey))
        val years = api.years()
        val library = api.count()
        assertEquals(library.images + library.videos, years.values.sum())
        assertTrue("$years", years.keys.all { it in 1900..2100 })
    }

    @Test
    fun `the cleaning is understood by the server`() {
        assumeNotNull(url)
        val connection = connector.connect(url!!, email, password)
        val api = ImmichApi(connection.origin, Credential.ApiKey(connection.apiKey))
        val cleaning = Cleaning(ImmichSource(api, connection.userId), { decode(api.preview(it)) })
        for (clutter in Clutter.entries) {
            val count = cleaning.count(clutter)
            val pages =
                generateSequence(runBlocking { cleaning.look(clutter, Place()) }) { finds ->
                    finds.next?.let { runBlocking { cleaning.look(clutter, it) } }
                }.toList()
            // Never the whole library for the reminders.
            if (clutter != Clutter.REMINDERS) assertEquals(count, pages.sumOf { it.seen })
            assertTrue("$clutter", pages.none { page -> page.photos.any { it.isProtected } })
        }
    }

    /** The limit of [Reminders] rests on this, which the documentation of Immich does not promise. Needs machine learning. */
    @Test
    fun `the cursor of a search by meaning is a distance, for any words`() {
        assumeNotNull(url)
        val connection = connector.connect(url!!, email, password)
        val api = ImmichApi(connection.origin, Credential.ApiKey(connection.apiKey))
        val source = ImmichSource(api, connection.userId)
        assumeTrue("smart search or text reading is off", source.knows(Clutter.REMINDERS))
        val words = Reminders.Subject.LABEL.query
        val page = api.smart(words, SearchFilter(), null, 5)
        val limit = checkNotNull(page.nextCursor) { "too few photos searched" }
        val same = SearchFilter(or = page.items.map { SearchBranch(id = Equals(it.id)) })
        assertEquals("none is farther than the last one", emptyList<Asset>(), api.smart(words, same, limit, 50).items)
        assertEquals(5, api.smart("a portrait", same, null, 50).items.size)

        val cleaning = Cleaning(source, { null })
        val start = System.nanoTime()
        var place: Place? = Place()
        while (place != null) {
            val at = place
            val finds = runBlocking { cleaning.look(Clutter.REMINDERS, at) }
            val names = finds.photos.map { it.fileName }
            println("${Reminders.Subject.entries[at.pass]}: ${finds.cleared.size} left out by their text, found $names")
            place = finds.next
        }
        println("Reminders: ${(System.nanoTime() - start) / 1_000_000} ms")
    }

    @Test
    fun `a key made by hand works, and its rights are checked`() {
        assumeNotNull(url)
        val login = ImmichApi(url!!).login(email, password)
        val session = ImmichApi(url, Credential.Session(login.accessToken))
        val full = session.createApiKey("by hand", Connector.needed(canTrash = true))
        val short = session.createApiKey("too short", Connector.READ)
        try {
            val connection = connector.connect(url, full.secret, canTrash = true)
            assertEquals(login.userId, connection.userId)
            assertTrue(connection.canTrash)
            val refused = assertThrows(ConnectionFailure::class.java) { connector.connect(url, short.secret) }
            assertEquals(listOf("user.read"), refused.missing)
            val wrong = assertThrows(ConnectionFailure::class.java) { connector.connect(url, "nothing") }
            assertEquals(ConnectionProblem.WRONG_KEY, wrong.problem)
        } finally {
            listOf(full, short).forEach { session.deleteApiKey(it.id) }
            session.logout()
        }
    }

    @Test
    fun `a memory is an old photo of the person`() {
        assumeNotNull(url)
        val connection = connector.connect(url!!, email, password)
        val api = ImmichApi(connection.origin, Credential.ApiKey(connection.apiKey))
        // As if a year had gone by since the first photo of the library.
        val pages = generateSequence(api.photos(null)) { page -> page.nextCursor?.let { api.photos(it) } }
        val own = pages.flatMap { it.items }.filter { it.ownerId == connection.userId && !it.isTrashed }
        val first = own.minOf { it.localDateTime }
        val day = LocalDate.parse(first.take(10))
        assertEquals(day, LocalDate.ofEpochDay(api.memory(connection.userId, day.plusYears(1))!!.takenAt / 86_400_000L))
    }

    /** What Android does on the phone, by the ffmpeg of this computer. */
    private fun stills(
        connection: Connection,
        id: String,
    ) = object : FilmPictures {
        override fun at(time: Long): Raster? {
            val address = "${connection.origin}/api/assets/$id/video/playback"
            val command =
                listOf(
                    "ffmpeg",
                    "-v",
                    "error",
                    "-headers",
                    "x-api-key: ${connection.apiKey}\r\n",
                    "-ss",
                    "${time / 1000.0}",
                ) +
                    listOf(
                        "-i",
                        address,
                        "-frames:v",
                        "1",
                        "-vf",
                        "scale=320:-2",
                        "-c:v",
                        "png",
                        "-f",
                        "image2pipe",
                        "-",
                    )
            val bytes = ProcessBuilder(command).start().inputStream.use { it.readBytes() }
            return if (bytes.isEmpty()) null else decode(bytes)
        }

        override fun close() = Unit
    }

    /** With at least one video there. */
    @Test
    fun `the videos and the months of a real server`() {
        assumeNotNull(url)
        val connection = connector.connect(url!!, email, password)
        val api = ImmichApi(connection.origin, Credential.ApiKey(connection.apiKey))
        val source = ImmichSource(api, connection.userId)

        fun look(
            clutter: Clutter,
            month: YearMonth? = null,
        ) = runBlocking { Cleaning(source, { null }, month).look(clutter, Place()) }
        for (clutter in listOf(Clutter.VIDEO_COPIES, Clutter.VIDEO_ALIKE)) {
            val cleaning =
                Cleaning(source, { api.preview(it).let(::decode) }, films = { id -> stills(connection, id) })
            var place: Place? = Place()
            while (place != null) {
                val finds = runBlocking { cleaning.look(clutter, place) }
                finds.photos.forEach { println("$clutter: ${it.fileName} with ${finds.better[it.id]?.fileName}") }
                finds.cleared.forEach { println("$clutter: not the same, $it") }
                place = finds.next
            }
        }
        for (clutter in Clutter.entries.filter { it.isVideo && !it.isSets }) {
            val finds = look(clutter)
            println(
                "$clutter: ${finds.seen} seen, ${finds.photos.map { it.fileName to finds.better[it.id]?.fileName }}",
            )
        }
        val heavy = look(Clutter.VIDEO_LARGE).photos
        assumeTrue(heavy.isNotEmpty())
        assertEquals(heavy.sortedByDescending { it.fileSize }, heavy)
        val film = Film(api, heavy.first().id)
        val bytes = ByteArray(8)
        assertEquals(heavy.first().fileSize, film.size)
        assertEquals(8, film.read(film.size - 8, bytes, 0, 8))
        val months = source.months()
        val month = months.maxBy { it.value }.key
        val photos = look(Clutter.MONTH, month).photos
        println("$month: ${months[month]} there, ${source.count(month)} to look at, ${photos.size} on the first page")
        assertEquals(photos.sortedBy { it.takenAt }, photos)
        assertTrue(photos.all { YearMonth.from(it.day) == month })
    }
}
