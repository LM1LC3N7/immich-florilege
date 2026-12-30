package co.milcent.florilege.immich

import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.net.InetSocketAddress
import java.time.Duration
import java.time.Instant

class FamilyTest {
    private class Said(
        val id: String,
        val user: String,
        val text: String,
        val at: Instant,
    )

    private val comments = ArrayList<Said>()
    private val removed = ArrayList<String>()
    private var next = 0
    private var writable = true
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val api = ImmichApi("http://127.0.0.1:${server.address.port}")
    private val family = Family(api, "me", "album")

    /** Their names, and who says a score there; null when Immich no longer shows them. */
    private val albums = LinkedHashMap<String, List<String>?>()

    init {
        server.createContext("/api/albums") { exchange ->
            val answer =
                albums.keys
                    .joinToString(",", "[", "]") {
                        """{"id":"$it","albumName":"$it","shared":true,"isActivityEnabled":true,"albumUsers":[{},{}]}"""
                    }.encodeToByteArray()
            exchange.sendResponseHeaders(200, answer.size.toLong())
            exchange.responseBody.use { it.write(answer) }
        }
        server.createContext("/api/") { exchange ->
            val body = exchange.requestBody.readBytes().decodeToString()
            var code = 200
            val album =
                exchange.requestURI.query
                    ?.substringAfter("albumId=")
                    ?.substringBefore('&')
            if (album in albums) {
                comments.clear()
                albums[album]?.forEach { say(it, score(10, 1)) } ?: run { code = 400 }
            }
            when (exchange.requestMethod) {
                "POST" -> {
                    val request = Json.parseToJsonElement(body).jsonObject.mapValues { it.value.jsonPrimitive.content }
                    assertEquals("album", request["albumId"])
                    assertEquals("comment", request["type"])
                    if (writable) say("me", request.getValue("comment")) else code = 400
                }

                "DELETE" -> {
                    val id = exchange.requestURI.path.substringAfterLast('/')
                    removed += id
                    comments.removeIf { it.id == id }
                }
            }
            val answer =
                comments
                    .joinToString(",", "[", "]") {
                        """{"id":"${it.id}","createdAt":"${it.at}","type":"comment","comment":"${it.text}",""" +
                            """"user":{"id":"${it.user}","name":"${it.user.uppercase()}"}}"""
                    }.encodeToByteArray()
            exchange.sendResponseHeaders(code, answer.size.toLong())
            exchange.responseBody.use { it.write(answer) }
        }
        server.start()
    }

    @After
    fun stop() = server.stop(0)

    private fun say(
        user: String,
        text: String,
        ago: Duration = Duration.ZERO,
    ) {
        comments += Said("${next++}", user, text, Instant.now().minus(ago))
    }

    private fun score(
        photos: Int,
        week: Int,
    ) = Family.write(photos, 1_250_000_000, week)

    @Test
    fun `the words are the same in every language, and are read back`() {
        assertEquals("🌸 Florilège · 📷 312 · 💾 1.2 GB · 🔥 40", score(312, 40))
        say("her", score(312, 40))
        assertEquals(listOf(FamilyScore("her", "HER", 312, 1_200_000_000, 40)), family.scores())
    }

    @Test
    fun `what is no score is left out`() {
        listOf(
            "Quelle belle photo",
            "🌸 Florilège · 📷 99999999999 · 💾 1.2 GB · 🔥 40",
            "🌸 Florilège · 📷 -5 · 💾 1.2 GB · 🔥 40",
            score(1, 1) + " !",
        ).forEach { say("her", it) }
        assertEquals(emptyList<FamilyScore>(), family.scores())
    }

    @Test
    fun `the best week comes first, and an old one is over`() {
        say("a", score(9_000, 300), Duration.ofDays(8))
        say("b", score(100, 20))
        say("c", score(50, 30))
        assertEquals(listOf("c" to 30, "b" to 20, "a" to 0), family.scores().map { it.userId to it.week })
    }

    @Test
    fun `one comment for each person, the last one`() {
        say("her", score(10, 10), Duration.ofDays(1))
        say("her", score(20, 5))
        assertEquals(listOf(20), family.scores().map { it.photos })
    }

    @Test
    fun `mine is replaced, those of the others and my other words stay`() {
        say("me", "Bravo à tous")
        say("me", score(10, 10))
        say("her", score(20, 5))
        family.share(12, 1_250_000_000, 12)
        assertEquals(listOf("1"), removed)
        assertEquals(listOf("Bravo à tous", score(20, 5), score(12, 12)), comments.map { it.text })
    }

    @Test
    fun `nothing is written twice`() {
        family.share(12, 1_250_000_000, 12)
        family.share(12, 1_250_000_000, 12)
        assertEquals(1, next)
        // Its week is nearly over: the same words must be said again.
        comments.clear()
        say("me", score(12, 12), Duration.ofDays(6).plusHours(1))
        family.share(12, 1_250_000_000, 12)
        assertEquals(3, next)
        assertEquals(listOf("1"), removed)
    }

    @Test
    fun `the last score stays when the new one is refused`() {
        say("me", score(10, 10))
        writable = false
        assertThrows(ImmichException::class.java) { family.share(12, 0, 12) }
        assertEquals(1, comments.size)
    }

    @Test
    fun `the album of the family is where scores are, else the one with the name of the app`() {
        albums += mapOf("Vacances" to emptyList(), "Mariage" to emptyList())
        assertNull("figures do not belong in any album", Family.find(api))
        albums["FLORILÈGES"] = emptyList()
        assertEquals("FLORILÈGES", Family.find(api)?.name)
        albums["Famille"] = listOf("her")
        assertEquals("Famille", Family.find(api)?.name)
        albums["Cousins"] = listOf("her", "him")
        assertEquals("Cousins", Family.find(api)?.name)
        albums["Cousins"] = null
        assertEquals("Famille", Family.find(api)?.name)
    }

    @Test
    fun `leaving takes back the scores only`() {
        say("me", "Bravo à tous")
        say("me", score(10, 10))
        say("her", score(20, 5))
        family.leave()
        assertEquals(listOf("Bravo à tous", score(20, 5)), comments.map { it.text })
        assertNull(family.scores().find { it.userId == "me" })
    }
}
