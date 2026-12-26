package co.milcent.immichtri.immich

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

class WeakNetworkTest {
    private val calls = AtomicInteger()
    private val statuses = ArrayDeque<Int>()
    private val server =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/api/") { exchange ->
                calls.incrementAndGet()
                exchange.requestBody.close()
                val answer = "[]".encodeToByteArray()
                exchange.sendResponseHeaders(statuses.removeFirstOrNull() ?: 200, answer.size.toLong())
                exchange.responseBody.use { it.write(answer) }
            }
            start()
        }
    private val api = ImmichApi("http://127.0.0.1:${server.address.port}", Credential.ApiKey("key"))

    @After
    fun stop() = server.stop(0)

    @Test
    fun `a busy server is asked again`() {
        statuses += 503
        assertEquals(0, api.duplicates().size)
        assertEquals(2, calls.get())
    }

    @Test
    fun `a refusal is not, nor what creates something`() {
        statuses += listOf(404, 503)
        assertThrows(ImmichException::class.java) { api.duplicates() }
        assertThrows(ImmichException::class.java) { api.createApiKey("phone", emptyList()) }
        assertEquals(2, calls.get())
    }
}
