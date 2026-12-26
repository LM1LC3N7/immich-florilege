package co.milcent.immichtri.immich

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.InetSocketAddress
import java.time.LocalDate
import kotlin.random.Random

class MemoryTest {
    private val today = LocalDate.parse("2026-03-10")
    private var listed = ""
    private var drawn = ""
    private val server =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/api/") { exchange ->
                exchange.requestBody.close()
                val answer =
                    if (exchange.requestURI.path.endsWith("random")) {
                        "[$drawn]"
                    } else {
                        """{"assets":{"items":[$listed]}}"""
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

    @Test
    fun `none in a new library`() = assertNull(memory())
}
