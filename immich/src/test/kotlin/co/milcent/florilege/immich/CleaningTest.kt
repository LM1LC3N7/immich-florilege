package co.milcent.florilege.immich

import co.milcent.florilege.engine.Raster
import com.sun.net.httpserver.HttpServer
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
import java.util.concurrent.CopyOnWriteArrayList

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

    @Test
    fun `a copy comes with the version that stays`() {
        cursor = "null"
        film("best", 9_000, size = 50_000_000)
        film("sent", 9_100, "VID-20200101-WA0001.mp4", size = 2_000_000)
        val finds = look(Clutter.VIDEO_COPIES, null)
        assertEquals(listOf("sent"), finds.photos.map { it.id })
        assertEquals("best", finds.better.getValue("sent").id)
        assertEquals(null, finds.next)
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
}
