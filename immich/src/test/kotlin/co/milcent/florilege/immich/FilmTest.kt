package co.milcent.florilege.immich

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException
import java.net.InetSocketAddress
import kotlin.random.Random

class FilmTest {
    private val bytes = Random(1).nextBytes(2_500_000)
    private val asked = ArrayList<String>()
    private var status = 206
    private var cuts = 0
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val film =
        Film(ImmichApi("http://127.0.0.1:${server.address.port}", Credential.ApiKey("secret")), "film")

    init {
        server.createContext("/api/assets/film/video/playback") { exchange ->
            val (from, to) =
                exchange.requestHeaders
                    .getFirst(
                        "Range",
                    ).removePrefix("bytes=")
                    .split('-')
                    .map { it.toInt() }
            asked += "$from ${exchange.requestHeaders.getFirst("x-api-key")}"
            if (cuts > 0) {
                cuts--
                exchange.close()
                return@createContext
            }
            val part = bytes.copyOfRange(from, minOf(to + 1, bytes.size))
            if (status == 302) exchange.responseHeaders["Location"] = "https://example.org/"
            if (status == 206) {
                exchange.responseHeaders["Content-Range"] = "bytes $from-${from + part.size - 1}/${bytes.size}"
            }
            exchange.sendResponseHeaders(status, part.size.toLong())
            exchange.responseBody.use { it.write(part) }
        }
        server.start()
    }

    @After
    fun stop() = server.stop(0)

    @Test
    fun `the whole film is read by pieces, each one asked for once`() {
        assertEquals(bytes.size.toLong(), film.size)
        val read = ByteArray(bytes.size)
        var at = 0
        while (true) {
            val count = film.read(at.toLong(), read, at, minOf(65_536, read.size - at).coerceAtLeast(1))
            if (count < 0) break
            at += count
        }
        assertArrayEquals(bytes, read)
        assertEquals(listOf("0 secret", "1048576 secret", "2097152 secret"), asked)
        assertEquals(-1, film.read(bytes.size.toLong(), read, 0, 10))
        assertEquals(0, film.read(0, read, 0, 0))
    }

    @Test
    fun `a cut is tried once more, not when the film is closed`() {
        val read = ByteArray(10)
        cuts = 1
        assertEquals(10, film.read(0, read, 0, 10))
        assertEquals(2, asked.size)
        cuts = 9
        assertThrows(IOException::class.java) { film.read(1_048_576, read, 0, 10) }
        film.close()
        asked.clear()
        assertThrows(IOException::class.java) { film.read(1_048_576, read, 0, 10) }
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun `a whole file, a redirect and a refusal are no film`() {
        for (answer in listOf(200, 302, 403)) {
            status = answer
            assertThrows(IOException::class.java) { film.size }
        }
        assertEquals("nothing followed", 3, asked.size)
    }
}
