package co.milcent.florilege.immich

import co.milcent.florilege.engine.Raster
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.time.Instant
import java.time.YearMonth
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** What may go without anything better in its place: here a mistake costs a photo, so the doubt always keeps. */
class CleaningTest {
    private val items = ArrayList<String>()

    /** Left in the answers unless the search asks otherwise, and not told apart there, as the real 4.0.1 does. */
    private val stacked = ArrayList<String>()
    private val texts = HashMap<String, List<String>>()
    private val bodies = ArrayList<String>()
    private val read = CopyOnWriteArrayList<String>()
    private var refused = 0
    private var cursor = "\"more\""
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

    /** Sharp unless its name says otherwise. */
    private val pictures =
        PictureReader { id ->
            read += id
            if (id == "huge") throw OutOfMemoryError()
            Raster(64, 64, IntArray(64 * 64) { if ("blur" in id || (it / 8 + it / 64 / 8) % 2 == 0) -1 else 0 })
        }
    private val source =
        ImmichSource(ImmichApi("http://127.0.0.1:${server.address.port}"), "me", {
            Instant.parse("2026-06-15T00:00:00Z")
        })
    private val cleaning = Cleaning(source, pictures)

    init {
        server.createContext("/api/") { exchange ->
            val path = exchange.requestURI.path.removePrefix("/api/")
            val body = exchange.requestBody.readBytes().decodeToString()
            if (path != "tags") bodies += body
            val text = texts[path.removePrefix("assets/").removeSuffix("/ocr")].orEmpty()
            val there = if (""""withStacked":false""" in body) items - stacked.toSet() else items
            // The photos that a short video may belong to are asked for by their name.
            val names = Regex(""""startsWith":"([^"]*\.)"""").findAll(body).map { it.groupValues[1] }.toList()
            val found =
                if (names.isEmpty()) {
                    there
                } else {
                    there.filter { "video/mp4" !in it && names.any { name -> """"originalFileName":"$name""" in it } }
                }
            val answer =
                when {
                    path == "tags" -> """[{"id":"t","value":"${Trash.TAG}"},{"id":"old","value":"Tri photos"}]"""
                    path.endsWith("/ocr") -> text.joinToString(",", "[", "]") { """{"text":"$it"}""" }
                    path == "search/random" -> found.joinToString(",", "[", "]")
                    else -> """{"assets":{"items":[${found.joinToString(",")}],"nextCursor":$cursor}}"""
                }.encodeToByteArray()
            exchange.sendResponseHeaders(if (refused > 0) refused else 200, answer.size.toLong())
            exchange.responseBody.use { it.write(answer) }
        }
        server.start()
    }

    @After
    fun stop() = server.stop(0)

    private fun add(
        id: String,
        name: String = "$id.jpg",
        more: String = "",
        size: Int = 900_000,
        make: String? = "Pixel",
        owner: String = "me",
        caption: String? = null,
    ) {
        items +=
            """{"id":"$id","ownerId":"$owner","originalFileName":"$name","localDateTime":"2020-01-01T10:00:00Z",""" +
            """"width":4000,"height":3000$more,"exifInfo":{"fileSizeInByte":$size""" +
            (make?.let { ""","make":"$it"""" } ?: "") + (caption?.let { ""","description":"$it"""" } ?: "") + "}}"
    }

    private fun look(
        clutter: Clutter,
        cursor: String?,
        known: (String) -> Boolean = { false },
    ) = runBlocking { cleaning.look(clutter, Place(cursor = cursor), known = known) }

    private fun found(clutter: Clutter) = look(clutter, null).photos.map { it.id }

    @Test
    fun `the server is asked for what nobody cares about, and not twice`() {
        look(Clutter.SCREENSHOTS, "here")
        val request = Json.parseToJsonElement(bodies.single()).jsonObject
        val filter = request.getValue("filter").jsonObject.mapValues { it.value.toString() }
        assertEquals("\"here\"", request.getValue("cursor").toString())
        assertEquals("""{"none":["t","old"]}""", filter["tagIds"])
        assertEquals("""{"eq":null}""", filter["trashedAt"])
        assertEquals("""{"eq":null}""", filter["make"])
        assertEquals("""{"lte":"2026-05-16T00:00:00Z"}""", filter["takenAt"])
        for (kind in listOf("isFavorite", "hasAlbums", "hasPeople")) assertEquals("""{"eq":false}""", filter[kind])
        look(Clutter.RECEIPTS, null)
        assertTrue("two years", """{"lte":"2024-06-15T00:00:00Z"}""" in bodies.last())
        look(Clutter.BLURRED, null)
        assertTrue(""""make":{"ne":null}""" in bodies.last())
    }

    @Test
    fun `only the photos of the person, and none that is dear`() {
        val shot = "Screenshot_1.png"
        add("mine", shot, make = null)
        add("partner", shot, make = null, owner = "her")
        add("loved", shot, ""","isFavorite":true""", make = null)
        add("edited", shot, ""","isEdited":true""", make = null)
        add("stacked", shot, make = null)
        stacked += items.last()
        add("captioned", shot, make = null, caption = "Le chalet")
        add("factory", shot, make = null, caption = "OLYMPUS DIGITAL CAMERA ")
        add("no words", shot, make = null, caption = " ")
        add("gone", shot, ""","isTrashed":true""", make = null)
        add("camera", shot)
        add("other", "drawing.jpg", make = null)
        assertEquals(listOf("mine", "factory", "no words"), found(Clutter.SCREENSHOTS))
        assertEquals(Place(0, "more"), look(Clutter.SCREENSHOTS, null).next)
    }

    @Test
    fun `a stack made by hand is never sorted, wherever the photos come from`() {
        add("alone", more = ""","fileCreatedAt":"2020-01-01T10:00:00Z"""")
        add("stacked", more = ""","fileCreatedAt":"2020-01-01T10:00:00Z"""")
        stacked += items.last()
        assertEquals(listOf("alone"), source.photos(null, null).photos.map { it.id })
        assertEquals(listOf("alone"), source.dips(5, 5).flatMap { it.photos }.map { it.id })
    }

    @Test
    fun `a photo is a failed one when all of it is blurred, and a large file is not even downloaded`() {
        add("blur1")
        add("sharp")
        add("blur-but-large", size = 5_000_000)
        add("huge")
        assertEquals(listOf("blur1"), found(Clutter.BLURRED))
        assertEquals(
            "the small ones first, both on the thumbnail and the preview",
            0,
            read.count {
                it ==
                    "blur-but-large"
            },
        )
    }

    @Test
    fun `what was ruled out is told once, and not looked at again`() {
        add("blur1")
        add("sharp")
        add("huge")
        assertEquals("unreadable today", setOf("sharp"), look(Clutter.BLURRED, null).cleared)
        read.clear()
        val again = look(Clutter.BLURRED, null) { true }
        assertTrue(again.wasKnown && again.photos.isEmpty() && read.isEmpty())
        assertEquals(3, again.seen)
    }

    @Test
    fun `the small files come first, then the larger ones, and then it is over`() {
        cursor = "null"
        val second = look(Clutter.BLURRED, null).next
        assertEquals(Place(1), second)
        assertTrue(""""fileSizeInBytes":{"lt":1000000}""" in bodies.last())
        assertEquals(null, runBlocking { cleaning.look(Clutter.BLURRED, second!!) }.next)
        assertTrue(""""fileSizeInBytes":{"gte":1000000,"lt":3000000}""" in bodies.last())
    }

    @Test
    fun `a receipt has the words and the prices of one`() {
        add("till")
        add("menu")
        add("letter")
        texts["till"] = listOf("SUPER MARCHE", "Pain 1,20", "Lait 0,99", "TOTAL TTC 2,19", "Carte bancaire")
        texts["menu"] = listOf("Pizza 12.00", "Total bonheur", "Pasta 11.50", "Tiramisu 6.00")
        texts["letter"] = listOf("Facture", "montant", "total", "le 12.03")
        assertEquals(listOf("till"), found(Clutter.RECEIPTS))
    }

    @Test
    fun `a picture passed on has a few words, none of them for the family`() {
        look(Clutter.RECEIVED, null)
        val filter =
            Json
                .parseToJsonElement(bodies.last())
                .jsonObject
                .getValue("filter")
                .jsonObject
        assertEquals("""{"eq":null}""", filter.getValue("make").toString())
        assertEquals("six months", """{"lte":"2025-12-15T00:00:00Z"}""", filter.getValue("takenAt").toString())
        assertTrue("-WA" in filter.getValue("or").toString())
        val said =
            mapOf(
                "joke" to listOf("Quand tu arrives", "au bureau un lundi"),
                "wishes" to listOf("BONNE ANNÉE 2020", "Santé et bonheur"),
                "card" to listOf("Bonne fête mamie", "je t'aime très fort"),
                "birth" to listOf("Bienvenue à Louise", "née le 3 mai"),
                "landscape" to emptyList(),
                "word" to listOf("Super !"),
                "letter" to listOf((1..40).joinToString(" ") { "mot$it" }),
            )
        texts += said
        for (id in said.keys) add(id, "IMG-20200101-WA0001.jpg", make = null)
        assertEquals(listOf("joke", "wishes"), found(Clutter.RECEIVED))
    }

    @Test
    fun `a key without the right to look stops the cleaning`() {
        add("blur1")
        refused = 403
        assertThrows(ImmichException::class.java) { found(Clutter.RECEIPTS) }
    }

    private fun film(
        id: String,
        milliseconds: Int,
        name: String = "$id.mp4",
        size: Int = 900_000,
        more: String = "",
    ) = add(id, name, ""","originalMimeType":"video/mp4","duration":$milliseconds$more""", size, make = null)

    @Test
    fun `the videos are asked for as videos, the heaviest first where all is kept`() {
        cursor = "null"
        film("short", 1_400)
        film("long", 60_000)
        film("unknown", 0)
        assertEquals(listOf("short"), found(Clutter.VIDEO_SHORT))
        assertTrue(""""type":{"eq":"VIDEO"}""" in bodies.first())
        assertTrue(""""hasAlbums":{"eq":false}""" in bodies.first())
        assertEquals(listOf("short", "long", "unknown"), found(Clutter.VIDEO_LARGE))
        assertTrue(""""orderBy":{"direction":"desc","field":"fileSizeInBytes"}""" in bodies.last())
        assertFalse("kept once, it is still heavy", "tagIds" in bodies.last())
        assertTrue("nothing downloaded", read.isEmpty())
    }

    /** The iPhone films with each photo, and Immich does not always put the two together. */
    @Test
    fun `the moving part of a photo is no short video`() {
        cursor = "null"
        film("live", 2_900, "IMG_7002.MOV")
        film("alone", 1_400, "IMG_7003.MOV")
        add("photo", "IMG_7002.HEIC")
        add("other", "IMG_70031.HEIC")
        assertEquals(listOf("alone"), found(Clutter.VIDEO_SHORT))
        assertTrue(""""or":[{"originalFileName":{"startsWith":"IMG_7002."}}""" in bodies.last())
        // A video often gives its time in UTC.
        items[0] = items[0].replace("T10:00:00", "T08:00:01")
        assertEquals(listOf("alone"), found(Clutter.VIDEO_SHORT))
        // Years later the names of a camera start again.
        items[0] = items[0].replace("2020-01-01", "2023-01-01")
        assertEquals(listOf("live", "alone"), found(Clutter.VIDEO_SHORT))
    }

    /** Squares of a size of its own for each scene. In color: black on white would be a page. */
    private fun scene(square: Int) =
        Raster(
            64,
            64,
            IntArray(64 * 64) { if ((it % 64 / square + it / 64 / square) % 2 == 0) 0xC08040 else 0x204060 },
        )

    private val opened = Collections.synchronizedList(ArrayList<String>())
    private val everOpened = Collections.synchronizedSet(HashSet<String>())

    /** Done before each picture of a video is given. */
    private var onPicture: () -> Unit = {}
    private var unread = emptySet<String>()

    /** What each video shows, by the first letter of its name. */
    private val reader =
        FilmReader { id ->
            opened += id
            everOpened += id
            if (id in unread) {
                null
            } else {
                object : FilmPictures {
                    override fun at(time: Long): Raster? {
                        try {
                            onPicture()
                        } catch (_: IllegalStateException) {
                            return null
                        }
                        return scene(if (id.startsWith("a")) 8 else 5)
                    }

                    override fun close() {
                        opened -= id
                    }
                }
            }
        }

    /** To the end of the library, as the screen does. */
    private fun sets(
        clutter: Clutter,
        cleared: MutableSet<String> = HashSet(),
        known: Set<String> = emptySet(),
    ): Map<String, List<String>> =
        runBlocking {
            val cleaning = Cleaning(source, { id -> scene(if (id.startsWith("a")) 8 else 5) }, films = reader)
            val found = LinkedHashMap<String, List<String>>()
            var place: Place? = Place()
            var seen = 0
            while (place != null) {
                val finds = cleaning.look(clutter, place, isCleared = { it in cleared }) { it in known }
                cleared += finds.cleared
                seen += finds.seen
                finds.photos.groupBy { finds.better.getValue(it.id).id }.forEach { (best, others) ->
                    found[best] = others.map { it.id }
                }
                place = finds.next
            }
            assertEquals("the progress reaches the end", items.size, seen)
            assertEquals("all of them closed", emptyList<String>(), opened - unread)
            found
        }

    @Test
    fun `a copy comes with the version that stays, once its pictures were seen`() {
        cursor = "null"
        film("a-best", 9_000, size = 50_000_000)
        film("a-sent", 9_100, "VID-20200101-WA0001.mp4", size = 2_000_000)
        film("a-export", 8_400, size = 3_000_000)
        film("b-other", 9_050, size = 4_000_000)
        val cleared = HashSet<String>()
        assertEquals(
            mapOf("a-best" to setOf("a-sent", "a-export")),
            sets(Clutter.VIDEO_COPIES, cleared).mapValues {
                it.value.toSet()
            },
        )
        val pairs = setOf("a-best b-other", "=a-best a-sent", "=a-best a-export")
        assertEquals("not compared again another day", pairs, cleared)
        everOpened.clear()
        assertEquals(
            mapOf("a-best" to listOf("a-sent")),
            sets(Clutter.VIDEO_COPIES, cleared, known = setOf("a-export")),
        )
        assertEquals("compared while the phone charged", emptySet<String>(), everOpened)
    }

    /** Taken away for nothing, a video would be lost: then only what Immich says too, of the same length. */
    @Test
    fun `without its pictures, a video is a copy only for Immich and by its length`() {
        cursor = "null"
        film("a-best", 9_000, size = 50_000_000)
        film("a-sent", 9_100, size = 2_000_000)
        unread = setOf("a-sent")
        val cleared = HashSet<String>()
        assertEquals(emptyMap<String, List<String>>(), sets(Clutter.VIDEO_COPIES, cleared))
        assertEquals("tried again another day", emptySet<String>(), cleared)
        items.replaceAll { it.replace(""""duration"""", """"duplicateId":"g","duration"""") }
        opened.clear()
        assertEquals(mapOf("a-best" to listOf("a-sent")), sets(Clutter.VIDEO_COPIES))
    }

    @Test
    fun `both videos are read at the same time`() {
        cursor = "null"
        film("a-best", 9_000, size = 50_000_000)
        film("a-sent", 9_100, size = 2_000_000)
        val both = CyclicBarrier(2)
        onPicture = { both.await(5, TimeUnit.SECONDS) }
        assertEquals(mapOf("a-best" to listOf("a-sent")), sets(Clutter.VIDEO_COPIES))
    }

    /** Its decoders are few: a copy must not be missed for that. */
    @Test
    fun `a phone that cannot read two videos at once reads them one after the other`() {
        cursor = "null"
        film("a-best", 9_000, size = 50_000_000)
        film("a-sent", 9_100, size = 2_000_000)
        val isBusy = AtomicBoolean()
        val refused = AtomicInteger()
        onPicture = {
            if (!isBusy.compareAndSet(false, true)) {
                refused.incrementAndGet()
                error("No decoder left")
            }
            Thread.sleep(100)
            isBusy.set(false)
        }
        assertEquals(mapOf("a-best" to listOf("a-sent")), sets(Clutter.VIDEO_COPIES))
        assertTrue(refused.get() > 0)
    }

    @Test
    fun `takes of one scene come together, and no video is opened for it`() {
        cursor = "null"
        film("a1", 9_000)
        film("b1", 20_000)
        film("a2", 15_000)
        film("a-far", 15_000)
        items[3] = items[3].replace("2020-01-01", "2020-01-03")
        assertEquals(mapOf("a1" to listOf("a2")), sets(Clutter.VIDEO_ALIKE))
        assertFalse("kept as the best of its copies, it still has takes", "tagIds" in bodies.last { "VIDEO" in it })
        assertEquals(emptyList<String>(), opened)
        assertEquals(
            "looked over once",
            emptyMap<String, List<String>>(),
            sets(Clutter.VIDEO_ALIKE, hashSetOf("a1", "a2")),
        )
        items.replaceAll { it.replace(""""duration"""", """"duplicateId":"g","duration"""") }
        assertEquals("Immich said so", mapOf("a1" to listOf("b1", "a2", "a-far")), sets(Clutter.VIDEO_ALIKE))
    }

    @Test
    fun `a month holds what was taken in it, there`() {
        add("inside")
        val month = YearMonth.of(2020, 1)
        val finds = runBlocking { Cleaning(source, pictures, month).look(Clutter.MONTH, Place()) }
        assertEquals(listOf("inside"), finds.photos.map { it.id })
        assertTrue(""""takenAt":{"lte":"2020-02-02T00:00:00Z","gte":"2019-12-31T00:00:00Z"}""" in bodies.last())
        assertTrue(""""orderBy":{"direction":"asc","field":"localDateTime"}""" in bodies.last())
        assertEquals("more", finds.next?.cursor)
        val other = Cleaning(source, pictures, month.plusMonths(1))
        assertEquals(emptyList<String>(), runBlocking { other.look(Clutter.MONTH, Place()) }.photos.map { it.id })
    }

    private fun copies(
        cleared: MutableSet<String> = HashSet(),
        known: Set<String> = emptySet(),
    ): Map<String, List<String>> {
        val found =
            runBlocking {
                CopySearch(source, { id -> scene(if (id.startsWith("a")) 8 else 5) })
                    .run({
                        it in
                            cleared
                    }, { it in known })
                    .toList()
            }
        found.forEach { cleared += it.cleared }
        assertTrue("$bodies", bodies.none { "tagIds" in it })
        return found.flatMap { it.scenes }.associate { scene -> scene.best.id to scene.remove.toList() }
    }

    @Test
    fun `the poor version of a photo is found at any date, whatever was sorted`() {
        cursor = "null"
        add("a-good", size = 1_500_000)
        add("a-poor", size = 96_000, make = null)
        add("a-loved", more = ""","isFavorite":true""", size = 90_000, make = null)
        add("b-other", size = 80_000, make = null)
        add("a-hers", size = 70_000, make = null, owner = "somebody")
        items.replaceAll { it.replace(""""width"""", """"duplicateId":"g","width"""") }
        items[1] = items[1].replace("2020-01-01", "2020-01-09")
        val cleared = HashSet<String>()
        assertEquals(mapOf("a-good" to listOf("a-poor")), copies(cleared))
        assertTrue("$cleared", "=a-good a-poor" in cleared && "a-good b-other" in cleared)
        assertEquals("found again, without a look", mapOf("a-good" to listOf("a-poor")), copies(cleared))
        assertEquals("already going", emptyMap<String, List<String>>(), copies(cleared, known = setOf("a-poor")))
        assertEquals(
            "the good one is going",
            emptyMap<String, List<String>>(),
            copies(known = setOf("a-good", "a-loved")),
        )
        cleared += CopySearch.pair("a-poor", "a-good")
        assertEquals("both were kept", emptyMap<String, List<String>>(), copies(cleared))
    }

    @Test
    fun `without a copy the search ends with the list`() {
        cursor = "null"
        add("a")
        assertEquals(emptyMap<String, List<String>>(), copies())
    }
}
