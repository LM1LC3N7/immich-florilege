package co.milcent.florilege.immich

import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress

class FigureNotesTest {
    /** The sorted photos, the oldest first, and what is written on each: its keys, and when. */
    private val sorted = ArrayList<String>()
    private val written = HashMap<String, HashMap<String, Pair<Int, JsonObject>>>()
    private val changes = ArrayList<String>()
    private var time = 0
    private var refused = 0
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val api = ImmichApi("http://127.0.0.1:${server.address.port}")

    init {
        server.createContext("/api/") { exchange ->
            val method = exchange.requestMethod
            val path = exchange.requestURI.path.removePrefix("/api/")
            val body = exchange.requestBody.readBytes().decodeToString()
            if (method == "PUT" || method == "DELETE") changes += "$method $path"
            val answer = if (refused > 0) "" else answer(method, path, body)
            val code =
                if (refused > 0) {
                    refused
                } else if (answer == null) {
                    400
                } else {
                    200
                }
            val bytes = answer.orEmpty().encodeToByteArray()
            exchange.sendResponseHeaders(code, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
    }

    private fun answer(
        method: String,
        path: String,
        body: String,
    ): String? {
        if (path == "tags") return """[{"id":"t","value":"${Trash.TAG}"}]"""
        if (path == "search/metadata") {
            val request = Json.parseToJsonElement(body).jsonObject
            assertEquals("""{"direction":"asc","field":"fileCreatedAt"}""", request["orderBy"].toString())
            val size =
                request
                    .getValue("size")
                    .jsonPrimitive.content
                    .toInt()
            val items =
                sorted.take(size).joinToString(",") {
                    """{"id":"$it","ownerId":"me","originalFileName":"$it.jpg","localDateTime":"2020-01-01T10:00:00Z"}"""
                }
            return """{"assets":{"items":[$items],"nextCursor":null}}"""
        }
        val (photo, key) = Regex("assets/([^/]+)/metadata/?(.*)").matchEntire(path)!!.destructured
        if (photo == "gone") return null
        val there = written.getOrPut(photo) { HashMap() }
        when (method) {
            "PUT" -> {
                Json.parseToJsonElement(body).jsonObject.getValue("items").jsonArray.forEach {
                    val item = it.jsonObject
                    there[item.getValue("key").jsonPrimitive.content] = time++ to item.getValue("value").jsonObject
                }
            }

            "DELETE" -> {
                there -= key
            }
        }
        return there.entries.joinToString(",", "[", "]") { (key, value) ->
            """{"key":"$key","value":${value.second},"updatedAt":"2026-01-01T00:00:${"%02d".format(
                value.first,
            )}.000Z"}"""
        }
    }

    @After
    fun stop() = server.stop(0)

    private fun figures(count: Int) = JsonObject(mapOf("photos" to JsonPrimitive(count)))

    private fun keys(photo: String) =
        written[photo]
            .orEmpty()
            .keys
            .map { it.removePrefix("co.milcent.florilege.") }
            .toSet()

    @Test
    fun `nothing to write on, then three photos are enough`() {
        assertFalse(FigureNotes(api).write("a", figures(1), emptyMap()))
        sorted += listOf("1", "2", "3", "4")
        assertTrue(FigureNotes(api).write("a", figures(2), emptyMap()))
        assertEquals(setOf("1", "2", "3"), written.filterValues { it.isNotEmpty() }.keys)
        assertEquals(mapOf("a" to figures(2)), FigureNotes(api).read())
    }

    @Test
    fun `the counter of another installation is never written again`() {
        sorted += listOf("1", "2", "3")
        FigureNotes(api).write("a", figures(5), emptyMap())
        val old = FigureNotes(api).read()
        // The other phone went on meanwhile.
        FigureNotes(api).write("a", figures(9), emptyMap())
        FigureNotes(api).write("b", figures(1), old)
        assertEquals(mapOf("a" to figures(9), "b" to figures(1)), FigureNotes(api).read())
    }

    @Test
    fun `older photos take over, and nothing is left behind`() {
        sorted += listOf("5", "6", "7")
        FigureNotes(api).write("a", figures(5), emptyMap())
        val notes = FigureNotes(api)
        val others = notes.read()
        sorted.addAll(0, listOf("1", "2", "3"))
        notes.write("b", figures(1), others)
        for (photo in listOf("1", "2", "3")) assertEquals(setOf("a", "b"), keys(photo))
        for (photo in listOf("5", "6", "7")) assertEquals(emptySet<String>(), keys(photo))
    }

    @Test
    fun `the latest one counts when some are out of date`() {
        sorted += listOf("5", "6", "7")
        FigureNotes(api).write("a", figures(5), emptyMap())
        // Tagged by hand in Immich; the app was started again since, and does not know the first ones.
        sorted.addAll(0, listOf("1", "2", "3"))
        FigureNotes(api).write("a", figures(8), emptyMap())
        assertEquals(mapOf("a" to figures(8)), FigureNotes(api).read())
    }

    @Test
    fun `a holder that is gone stops nothing`() {
        sorted += listOf("5", "6", "7")
        val notes = FigureNotes(api)
        notes.write("a", figures(5), emptyMap())
        sorted.clear()
        sorted += "8"
        written["5"]!!.clear()
        assertTrue(notes.write("a", figures(6), emptyMap()))
        assertEquals(mapOf("a" to figures(6)), FigureNotes(api).read())
    }

    @Test
    fun `what other apps wrote is left alone`() {
        sorted += "1"
        written["1"] = hashMapOf("mobile-app" to (0 to figures(7)))
        val notes = FigureNotes(api)
        assertEquals(emptyMap<String, JsonObject>(), notes.read())
        notes.write("a", figures(1), emptyMap())
        sorted.clear()
        sorted += "2"
        notes.write("a", figures(2), emptyMap())
        assertEquals(setOf("mobile-app"), written["1"]!!.keys)
    }

    @Test
    fun `without the right, it says so`() {
        sorted += "1"
        refused = 403
        assertEquals(403, assertThrows(ImmichException::class.java) { FigureNotes(api).read() }.status)
        assertTrue(changes.isEmpty())
    }
}
