package co.milcent.florilege.immich

import co.milcent.florilege.engine.Raster
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.time.Instant
import java.util.concurrent.Executors
import kotlin.random.Random

/** One burst of 40 photos, the most recent, and 12 pairs, on a server that takes its time. */
class LargeGroupTest {
    private val threads = Executors.newCachedThreadPool()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val end = Instant.parse("2026-03-01T10:00:00Z")
    private val names =
        List(40) { "burst-$it" to end.minusSeconds(it.toLong()) } +
            List(24) { "pair${'a' + it / 2}-$it" to end.minusSeconds(86_400L * (1 + it / 2) + it % 2) }

    init {
        server.executor = threads
        server.createContext("/api/") { exchange ->
            exchange.requestBody.close()
            val list = exchange.requestURI.path.endsWith("search/metadata")
            if (!list) Thread.sleep(DELAY)
            val items =
                names.joinToString(",") { (name, time) ->
                    """{"id":"$name","ownerId":"me","originalFileName":"$name.jpg","localDateTime":"$time",""" +
                        """"fileCreatedAt":"$time","width":80,"height":60}"""
                }
            val answer = (if (list) """{"assets":{"items":[$items],"nextCursor":null}}""" else "[]").encodeToByteArray()
            exchange.sendResponseHeaders(200, answer.size.toLong())
            exchange.responseBody.use { it.write(answer) }
        }
        server.start()
    }

    @After
    fun stop() {
        server.stop(0)
        threads.shutdownNow()
    }

    private fun picture(id: String): Raster {
        val random = Random(id.substringBefore('-').hashCode())
        val patches = IntArray(48) { random.nextInt(0x1000000) or (0xFF shl 24) }
        return Raster(80, 60, IntArray(80 * 60) { patches[it / 80 / 10 * 8 + it % 80 / 10] })
    }

    @Test
    fun `a large group does not hold back the quick ones`() =
        runBlocking {
            val api = ImmichApi("http://127.0.0.1:${server.address.port}")
            val simulation =
                Simulation(ImmichSource(api, "me"), ::picture, { _, _ -> null }, now = { end.toEpochMilli() })
            val sizes = simulation.run(Order.RECENT).toList().map { it.photoIds.size }
            assertEquals(13, sizes.size)
            assertEquals(12, sizes.count { it == 2 })
            assertTrue("$sizes", sizes.indexOf(40) >= 5)
        }

    private companion object {
        const val DELAY = 10L
    }
}
