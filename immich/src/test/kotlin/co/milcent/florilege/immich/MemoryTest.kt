package co.milcent.florilege.immich

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.time.LocalDate
import kotlin.random.Random

class MemoryTest {
    private val today = LocalDate.parse("2026-03-10")
    private var listed = ""
    private var drawn = ""

    /** The photos of each month that has some, and what was asked. */
    private var months = emptyMap<String, String>()
    private val calls = ArrayList<String>()
    private val server =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/api/") { exchange ->
                val body = exchange.requestBody.readBytes().decodeToString()
                val path = exchange.requestURI.path.removePrefix("/api/")
                calls += "$path $body".trim()
                val answer =
                    when {
                        path == "timeline/buckets" -> {
                            months.keys.joinToString(",", "[", "]") { """{"timeBucket":"$it-01","count":3}""" }
                        }

                        path.startsWith("assets/") -> {
                            item(
                                "a",
                                "2019-06-05",
                            ).replace(""""make"""", """"city":"Quimper","country":"France","make"""")
                        }

                        path.endsWith("random") && "gte" in body -> {
                            val from = LocalDate.parse(body.substringAfter(""""gte":"""").take(10))
                            "[${months["${from.plusDays(1)}".take(7)]}]"
                        }

                        path.endsWith("random") -> {
                            "[$drawn]"
                        }

                        else -> {
                            """{"assets":{"items":[$listed]}}"""
                        }
                    }.encodeToByteArray()
                exchange.sendResponseHeaders(200, answer.size.toLong())
                exchange.responseBody.use { it.write(answer) }
            }
            start()
        }
    private val api = ImmichApi("http://127.0.0.1:${server.address.port}", Credential.ApiKey("key"))

    @After
    fun stop() = server.stop(0)

    private fun item(
        id: String,
        day: String,
        owner: String = "me",
        camera: String = "Pixel",
    ) = """{"id":"$id","ownerId":"$owner","originalFileName":"$id.jpg","localDateTime":"${day}T12:00:00Z",""" +
        """"exifInfo":{"make":"$camera"}}"""

    private fun memory() = api.memory("me", today, Random(1))?.id

    @Test
    fun `a photo of this day in another year`() {
        listed =
            listOf(
                item("theirs", "2019-03-10", owner = "partner"),
                item("received", "2019-03-10", camera = ""),
                item("mine", "2019-03-09"),
                item("before", "2019-02-01"),
            ).joinToString(",")
        assertEquals("mine", memory())
    }

    @Test
    fun `else any old photo, never a recent one`() {
        drawn = listOf(item("recent", "2026-01-01"), item("old", "2015-07-14")).joinToString(",")
        assertEquals("old", memory())
    }

    private fun june(
        years: Int = 3,
        isOut: (String) -> Boolean = { false },
    ) = api
        .sameMonth("me", LocalDate.parse("2026-06-10"), years, Random(1), isOut)
        .mapValues { (_, photos) -> photos.map { it.id } }
        .toSortedMap()

    @Test
    fun `this month in past years, one request for each`() {
        months =
            mapOf(
                "2026-06" to item("now", "2026-06-01"),
                "2024-06" to item("a", "2024-06-30"),
                "2024-05" to item("may", "2024-05-02"),
                "2021-06" to
                    listOf(
                        item("theirs", "2021-06-10", owner = "partner"),
                        item("received", "2021-06-10", camera = ""),
                        // In the day more that is asked for on each side.
                        item("july", "2021-07-01"),
                        item("b", "2021-06-10"),
                    ).joinToString(","),
                "2019-06" to item("c", "2019-06-01"),
            )
        assertEquals(mapOf(2019 to listOf("c"), 2021 to listOf("b"), 2024 to listOf("a")), june())
        assertEquals(4, calls.size)
        val asked = calls.filter { "random" in it }
        assertTrue(asked.all { """"trashedAt":{"eq":null}""" in it && """"make":{"ne":null}""" in it })
        assertEquals("too few without it", emptyMap<Int, List<String>>(), june { it == "c" })
    }

    @Test
    fun `too few years cost a single request`() {
        months = mapOf("2024-06" to item("a", "2024-06-30"), "2021-06" to item("b", "2021-06-10"))
        assertEquals(emptyMap<Int, List<String>>(), june())
        assertEquals(listOf("timeline/buckets"), calls)
    }

    @Test
    fun `many years do not cost more requests`() {
        months = (2000..2020).associate { "$it-06" to item("$it", "$it-06-10") }
        assertEquals(3, june().size)
        assertEquals(4, calls.size)
        calls.clear()
        june { true }
        assertEquals(6, calls.size)
    }

    @Test
    fun `the town and the country`() = assertEquals("Quimper, France", api.place("a"))

    @Test
    fun `none in a new library`() = assertNull(memory())
}
