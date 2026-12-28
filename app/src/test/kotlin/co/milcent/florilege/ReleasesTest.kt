package co.milcent.florilege

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.net.InetSocketAddress
import java.security.MessageDigest

class ReleasesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val apk = ByteArray(200_000) { it.toByte() }
    private val digest = MessageDigest.getInstance("SHA-256").digest(apk).toHexString()
    private var status = 200
    private var answer = ""
    private var redirect: String? = null
    private val server =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                val target = redirect
                val body = if (exchange.requestURI.path == "/latest") answer.encodeToByteArray() else apk
                if (target != null && exchange.requestURI.path == "/moved") {
                    exchange.responseHeaders.add("Location", target)
                    exchange.sendResponseHeaders(302, -1)
                } else {
                    exchange.sendResponseHeaders(status, body.size.toLong())
                    exchange.responseBody.use { it.write(body) }
                }
                exchange.close()
            }
            start()
        }
    private val origin = "http://127.0.0.1:${server.address.port}"
    private val releases = Releases("$origin/latest")

    @After
    fun stop() = server.stop(0)

    private fun publish(
        tag: String,
        digest: String? = "sha256:${this.digest}",
    ) {
        val sum = digest?.let { "\"$it\"" }
        answer = """{"tag_name":"$tag","other":1,"assets":[{"name":"a.apk.sha256","browser_download_url":"x"},""" +
            """{"name":"a.apk","browser_download_url":"$origin/a.apk","digest":$sum}]}"""
    }

    @Test
    fun `only a later version is an update`() {
        publish("v0.2.0")
        assertEquals("0.2.0", releases.newerThan("0.1.9")?.version)
        assertNull(releases.newerThan("0.2.0"))
        assertNull(releases.newerThan("1.0.0"))
        assertTrue(Releases.isNewer("0.10.0", "0.9.0"))
        assertTrue(Releases.isNewer("0.2.0", "0.1.0-dev"))
        assertFalse(Releases.isNewer("0.2", "0.1.0"))
        assertFalse(Releases.isNewer("latest", "0.1.0"))
    }

    @Test
    fun `without a release or a digest there is no update`() {
        publish("v0.2.0", digest = null)
        assertNull(releases.newerThan("0.1.0"))
        status = 404
        assertNull(releases.newerThan("0.1.0"))
        status = 500
        assertThrows(IOException::class.java) { releases.newerThan("0.1.0") }
    }

    @Test
    fun `the file must be the published one`() {
        val file = folder.newFile()
        releases.download(Release("0.2.0", "$origin/a.apk", digest), file)
        assertArrayEquals(apk, file.readBytes())
        val other = Release("0.2.0", "$origin/a.apk", "0".repeat(64))
        assertThrows(IOException::class.java) { releases.download(other, file) }
    }

    @Test
    fun `an app from before the repository was renamed still finds the updates`() {
        publish("v0.2.0")
        redirect = "/latest"
        assertEquals("0.2.0", Releases("$origin/moved").newerThan("0.1.0")?.version)
    }

    @Test
    fun `a redirect to anywhere but GitHub is refused`() {
        val file = folder.newFile()
        val moved = Release("0.2.0", "$origin/moved", digest)
        val others = listOf("http://github.com/a", "https://github.com.example.org/a", "https://example.org/a")
        for (target in others) {
            redirect = target
            val error = assertThrows(IOException::class.java) { releases.download(moved, file) }
            assertEquals("Unexpected address", error.message)
        }
        redirect = "/a.apk"
        releases.download(moved, file)
        assertArrayEquals(apk, file.readBytes())
    }
}
