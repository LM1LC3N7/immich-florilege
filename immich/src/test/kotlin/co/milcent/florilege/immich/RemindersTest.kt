package co.milcent.florilege.immich

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.time.Instant

/**
 * Against a small server that searches as Immich 4.0.1 does: the nearest first, no word of how near, and a cursor that is
 * only a distance. A photo shown by mistake may be lost: the doubt always keeps it out of here.
 */
class RemindersTest {
    /** How far a photo is from each search; [others] from those that are not said. */
    private class Shot(
        val id: String,
        val others: Double,
        val near: Map<String, Double>,
        val more: String,
        val owner: String,
        val caption: String?,
    )

    private val shots = ArrayList<Shot>()
    private val stacked = HashSet<String>()
    private val texts = HashMap<String, List<String>>()
    private val asked = ArrayList<JsonObject>()
    private var features = """{"smartSearch":true,"ocr":true}"""
    private var refused = 0

    /** What an Immich of another day may do. */
    private var cursorWorks = true
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val source =
        ImmichSource(ImmichApi("http://127.0.0.1:${server.address.port}"), "me", {
            Instant.parse("2026-06-15T00:00:00Z")
        })
    private val cleaning = Cleaning(source, { null })

    init {
        server.createContext("/api/") { exchange ->
            val path = exchange.requestURI.path.removePrefix("/api/")
            val body = exchange.requestBody.readBytes().decodeToString()
            val isSmart = path == "search/smart"
            val answer =
                when {
                    path == "tags" -> """[{"id":"t","value":"${Trash.TAG}"}]"""
                    path == "server/features" -> features
                    path.endsWith("/ocr") -> text(path.removePrefix("assets/").removeSuffix("/ocr"))
                    else -> search(Json.parseToJsonElement(body).jsonObject, isSmart)
                }.encodeToByteArray()
            exchange.sendResponseHeaders(if (isSmart && refused > 0) refused else 200, answer.size.toLong())
            exchange.responseBody.use { it.write(answer) }
        }
        server.start()
    }

    @After
    fun stop() = server.stop(0)

    private fun text(id: String) =
        (texts[id] ?: listOf("Pâtes", "Prix 1,20")).joinToString(",", "[", "]") { """{"text":"$it"}""" }

    private fun search(
        request: JsonObject,
        isSmart: Boolean,
    ): String {
        if (isSmart) asked += request
        val among =
            request.getValue("filter").jsonObject["or"]?.jsonArray?.map {
                it.jsonObject
                    .getValue("id")
                    .jsonObject
                    .getValue("eq")
                    .jsonPrimitive.content
            }
        val left = shots.filter { among == null || it.id in among }
        if (!isSmart) return page(left.filter { it.id !in stacked }, null)
        val words = request.getValue("query").jsonPrimitive.content
        val from =
            request["cursor"]
                ?.jsonPrimitive
                ?.contentOrNull
                ?.toDouble()
                ?.takeIf { cursorWorks }

        fun Shot.far() = near[words] ?: others
        val sorted = left.filter { from == null || it.far() > from }.sortedBy { it.far() }
        val size = request.getValue("size").jsonPrimitive.int
        return page(sorted.take(size), sorted.getOrNull(size - 1)?.far()?.takeIf { sorted.size > size })
    }

    private fun page(
        shots: List<Shot>,
        next: Double?,
    ) = """{"assets":{"items":[${shots.joinToString(
        ",",
        transform = ::item,
    )}],"nextCursor":${next?.let { "\"$it\"" }}}}"""

    private fun item(shot: Shot) =
        """{"id":"${shot.id}","ownerId":"${shot.owner}","originalFileName":"${shot.id}.jpg",""" +
            """"localDateTime":"2020-01-01T10:00:00Z","width":4000,"height":3000${shot.more},""" +
            """"exifInfo":{"make":"Pixel"""" +
            (shot.caption?.let { ""","description":"$it"""" } ?: "") + "}}"

    private fun add(
        id: String,
        vararg near: Pair<String, Double>,
        others: Double = 0.95,
        more: String = "",
        owner: String = "me",
        caption: String? = null,
    ) {
        shots += Shot(id, others, near.toMap(), more, owner, caption)
    }

    /** Near both ways to say it. */
    private fun label(
        id: String,
        far: Double = 0.80,
        vararg near: Pair<String, Double>,
        more: String = "",
        owner: String = "me",
        caption: String? = null,
    ) = add(id, LABEL.query to far, LABEL.other to far, *near, more = more, owner = owner, caption = caption)

    /** Nothing in particular: nearer to something dear than to any reminder. */
    private fun family(count: Int) =
        repeat(count) { n ->
            add(
                "family$n",
                *Reminders.Subject.entries
                    .map { it.query to 0.90 + n * 1e-4 }
                    .toTypedArray(),
                PEOPLE to 0.7,
            )
        }

    private fun look(place: Place = Place()) = runBlocking { cleaning.look(Clutter.REMINDERS, place) }

    private fun found(place: Place = Place()) = look(place).photos.map { it.id }

    /** All the subjects, page after page, as the screen does. */
    private fun all(): List<String> {
        val all = ArrayList<String>()
        var place: Place? = Place()
        while (place != null) {
            val finds = look(place)
            all += finds.photos.map { it.id }
            place = finds.next
        }
        return all
    }

    @Test
    fun `a library without any reminder gives nothing, and stops at once`() {
        family(400)
        assertEquals(emptyList<String>(), all())
        val pages = asked.count { "or" !in it.getValue("filter").jsonObject }
        assertEquals("one page for each subject", Reminders.Subject.entries.size, pages)
    }

    @Test
    fun `a photo nearer to something dear than the page is to its words stays out`() {
        family(100)
        label("label")
        label("scan", 0.80, "an ultrasound scan of a baby" to 0.85)
        label("recipe", 0.80, "a handwritten letter or a recipe" to 0.79)
        add("once", LABEL.query to 0.80)
        assertEquals(listOf("label"), found())
    }

    @Test
    fun `each dear thing is looked for`() {
        family(100)
        Reminders.DEAR.forEachIndexed { n, dear -> label("dear$n", 0.80, dear to 0.80) }
        label("label")
        assertEquals(listOf("label"), found())
    }

    @Test
    fun `it goes on after a page that gave something, and to the next subject after one that did not`() {
        family(100)
        repeat(60) { label("label$it", 0.70 + it * 1e-4) }
        val first = look()
        assertEquals(50, first.photos.size)
        assertEquals(0, first.next!!.pass)
        val second = look(first.next)
        assertEquals((50..59).map { "label$it" }, second.photos.map { it.id })
        assertEquals(0, second.next!!.pass)
        assertEquals("nothing there", Place(1), look(second.next).next)
    }

    @Test
    fun `a page answered another day does not end a subject`() {
        family(100)
        repeat(60) { label("label$it", 0.70 + it * 1e-4) }
        val finds = runBlocking { cleaning.look(Clutter.REMINDERS, Place()) { true } }
        assertTrue(finds.photos.isEmpty() && finds.wasKnown)
        assertEquals(0, finds.next!!.pass)
        assertEquals(10, look(finds.next).photos.size)
    }

    @Test
    fun `what the text rules out also ends a subject`() {
        family(100)
        label("mute")
        texts["mute"] = emptyList()
        val finds = look()
        assertTrue(finds.photos.isEmpty())
        assertEquals(Place(1), finds.next)
        assertEquals("not read again another day", setOf("mute"), finds.cleared)
    }

    @Test
    fun `what was ruled out another day still ends a subject`() {
        family(100)
        label("mute")
        texts["mute"] = emptyList()
        val again = runBlocking { cleaning.look(Clutter.REMINDERS, Place(), isCleared = { it in look().cleared }) }
        assertTrue(again.photos.isEmpty() && again.wasKnown)
        assertEquals(Place(1), again.next)
    }

    @Test
    fun `the last page is left alone, as nothing says how far it is`() {
        repeat(Reminders.SIZE) { label("label$it") }
        assertEquals(emptyList<String>(), all())
    }

    @Test
    fun `an Immich whose cursor means something else shows nothing`() {
        family(100)
        label("label")
        assertEquals(listOf("label"), found())
        cursorWorks = false
        assertEquals(emptyList<String>(), found())
    }

    @Test
    fun `only the photos of the person, and none that is dear`() {
        family(100)
        label("mine")
        label("partner", owner = "her")
        label("loved", more = ""","isFavorite":true""")
        label("edited", more = ""","isEdited":true""")
        label("captioned", caption = "Le prix du chalet")
        label("stacked")
        stacked += "stacked"
        assertEquals(listOf("mine"), found())
        val filter = asked.first().getValue("filter").jsonObject
        for (kind in listOf("isFavorite", "hasAlbums", "hasPeople")) {
            assertEquals("""{"eq":false}""", filter.getValue(kind).toString())
        }
        assertEquals("""{"none":["t"]}""", filter.getValue("tagIds").toString())
        assertEquals("""{"eq":null}""", filter.getValue("trashedAt").toString())
        assertEquals("""{"ne":null}""", filter.getValue("make").toString())
        assertEquals("six months", """{"lte":"2025-12-15T00:00:00Z"}""", filter.getValue("takenAt").toString())
        assertTrue(
            "each search has them",
            asked.all {
                it
                    .getValue("filter")
                    .jsonObject.keys
                    .containsAll(filter.keys)
            },
        )
    }

    @Test
    fun `an Immich without this search has no reminders, and no failure`() {
        family(100)
        label("label")
        for (status in listOf(400, 403, 404, 500)) {
            refused = status
            val finds = look()
            assertTrue(finds.photos.isEmpty())
            assertNull("$status", finds.next)
        }
        refused = 401
        assertThrows("the key is gone", ImmichException::class.java) { look() }
        refused = 503
        assertThrows("it will be back", ImmichException::class.java) { look() }
    }

    @Test
    fun `they are known only where both the search and the text are on`() {
        assertTrue(source.knows(Clutter.REMINDERS))
        for (off in listOf("""{"smartSearch":true,"ocr":false}""", """{"smartSearch":false,"ocr":true}""", "{}")) {
            features = off
            assertFalse(off, source.knows(Clutter.REMINDERS))
            assertTrue(source.knows(Clutter.RECEIPTS))
        }
    }

    @Test
    fun `where the car was left needs no number, unless the car is what matters`() {
        family(100)
        val garage = Reminders.Subject.GARAGE
        val near = arrayOf(garage.query to 0.80, garage.other to 0.80)
        add("garage", *near)
        add("diploma", *near)
        garage.but.forEachIndexed { n, words -> add("car$n", *near, words to 0.80) }
        texts["garage"] = emptyList()
        texts["diploma"] = listOf("Certificat de garantie")
        assertEquals(listOf("garage"), found(Place(garage.ordinal)))
    }

    @Test
    fun `something to read, but no page, no receipt, and nothing that lasts`() {
        fun isReminder(vararg lines: String) = Cleaning.isReminder(lines.toList())
        assertTrue(isReminder("Mini Gurken", "2.99"))
        assertTrue("a parking space", isReminder("P3", "-2"))
        assertTrue(isReminder("Les prix ne changent pas"))
        assertFalse(isReminder())
        assertFalse("one word", isReminder("Bienvenue"))
        assertTrue("shown well enough", Cleaning.isReminder(emptyList(), isPlain = true))
        assertFalse("still a key", Cleaning.isReminder(listOf("Code 1234"), isPlain = true))
        assertFalse("a page", isReminder((1..30).joinToString(" ") { "mot$it" }))
        assertFalse(isReminder("SUPER MARCHE", "Pain 1,20", "Lait 0,99", "TOTAL TTC 2,19", "Carte bancaire"))
        for (lasting in listOf(
            "N° de série 12345",
            "Mot de passe : tulipe 12",
            "WPA2 key 12ab",
            "Ordonnance du 12",
            "Née le 12 mai",
        )) {
            assertFalse(lasting, isReminder(lasting))
        }
    }

    private companion object {
        val LABEL = Reminders.Subject.LABEL
        const val PEOPLE = "a photo of people"
    }
}
