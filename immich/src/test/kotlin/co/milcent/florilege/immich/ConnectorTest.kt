package co.milcent.florilege.immich

import com.sun.net.httpserver.HttpServer
import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.KeyStore
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

/** Everything that can go wrong at the sign in has its own words on the screen. */
class ConnectorTest {
    private val answers =
        hashMapOf(
            "GET server/ping" to (200 to """{"res":"pong"}"""),
            "GET server/version" to (200 to """{"major":4,"minor":0,"patch":1}"""),
            "POST auth/login" to (201 to """{"accessToken":"t","userId":"me","new":true}"""),
            "GET api-keys" to (200 to """[{"id":"old","name":"phone"},{"id":"other","name":"tablet"}]"""),
            "POST api-keys" to (201 to """{"id":"new","secret":"key"}"""),
            "DELETE api-keys/old" to (204 to ""),
            "POST auth/logout" to (200 to "{}"),
        )
    private val calls = CopyOnWriteArrayList<String>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val address = "http://127.0.0.1:${server.address.port}"

    init {
        server.createContext("/") { exchange ->
            val call = "${exchange.requestMethod} ${exchange.requestURI.path.removePrefix("/api/")}"
            calls += call
            check(exchange.requestBody.readBytes().size < 10_000)
            val (status, body) = answers[call] ?: (404 to "")
            if (status in 300..399) exchange.responseHeaders.add("Location", "$address/elsewhere")
            exchange.sendResponseHeaders(status, if (body.isEmpty()) -1 else body.length.toLong())
            exchange.responseBody.use { it.write(body.encodeToByteArray()) }
        }
        server.start()
    }

    @After
    fun stop() = server.stop(0)

    private fun connect() = Connector("phone").connect(address, " mamie@exemple.fr ", "secret")

    private fun problem() = assertThrows(ConnectionFailure::class.java) { connect() }.problem

    @Test
    fun `the key of this phone replaces the previous one, and the session is closed`() {
        assertEquals(Connection(address, "key", "me", ""), connect())
        assertTrue("DELETE api-keys/old" in calls)
        assertTrue("DELETE api-keys/other" !in calls)
        assertEquals("POST auth/logout", calls.last())
    }

    @Test
    fun `each failure is told apart`() {
        fun check(
            call: String,
            status: Int,
            body: String,
            expected: ConnectionProblem,
        ) {
            val before = answers.put(call, status to body)
            assertEquals("$call $status", expected, problem())
            answers[call] = before!!
        }
        check("POST auth/login", 401, "", ConnectionProblem.WRONG_PASSWORD)
        check("POST auth/login", 400, "", ConnectionProblem.WRONG_PASSWORD)
        check("POST auth/login", 403, "", ConnectionProblem.PASSWORD_LOGIN_OFF)
        check("POST auth/login", 500, "", ConnectionProblem.REFUSED)
        check("POST auth/login", 200, "<html>", ConnectionProblem.NOT_FOUND)
        check("GET server/ping", 200, "<html>router</html>", ConnectionProblem.NOT_FOUND)
        check("GET server/version", 200, """{"major":3,"minor":9,"patch":9}""", ConnectionProblem.TOO_OLD)
        check("POST api-keys", 403, "", ConnectionProblem.REFUSED)
    }

    @Test
    fun `the password does not follow a redirect`() {
        answers["POST auth/login"] = 307 to ""
        assertEquals(ConnectionProblem.REFUSED, problem())
        assertTrue(calls.none { "elsewhere" in it })
    }

    @Test
    fun `an address that is none, or a server that is off`() {
        val bad = assertThrows(ConnectionFailure::class.java) { Connector("phone").connect("mes photos", "a", "b") }
        assertEquals(ConnectionProblem.BAD_ADDRESS, bad.problem)
        server.stop(0)
        assertEquals(ConnectionProblem.NOT_FOUND, problem())
    }

    @Test
    fun `a certificate that nobody vouches for is told apart from a server without https`() {
        fun problemAt(port: Int) =
            assertThrows(
                ConnectionFailure::class.java,
            ) { Connector("phone").connect("https://localhost:$port", "a", "b") }
                .problem
        val secure = HttpsServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        secure.httpsConfigurator = HttpsConfigurator(selfSigned())
        secure.start()
        try {
            assertEquals(ConnectionProblem.UNKNOWN_CERTIFICATE, problemAt(secure.address.port))
        } finally {
            secure.stop(0)
        }
        assertEquals(ConnectionProblem.NOT_FOUND, problemAt(server.address.port))
    }

    /** Made by the tool of the JDK for each test: no key in the repository. */
    private fun selfSigned(): SSLContext {
        val folder = Files.createTempDirectory("keys").toFile()
        try {
            val file = folder.resolve("test.p12")
            val command =
                "${System.getProperty(
                    "java.home",
                )}/bin/keytool -genkeypair -alias test -keyalg EC -dname CN=localhost " +
                    "-ext san=dns:localhost -storetype PKCS12 -storepass password -keystore $file"
            assertEquals(0, ProcessBuilder(command.split(" ")).inheritIO().start().waitFor())
            val keys = KeyStore.getInstance(file, "password".toCharArray())
            val managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
            managers.init(keys, "password".toCharArray())
            return SSLContext.getInstance("TLS").apply { init(managers.keyManagers, null, null) }
        } finally {
            folder.deleteRecursively()
        }
    }

    private fun withKey(
        canTrash: Boolean = false,
        key: String = " mine ",
    ) = Connector("phone").connect(address, key, canTrash)

    private fun rights(rights: List<String>) {
        val list = rights.joinToString(",") { "\"$it\"" }
        answers["GET api-keys/me"] = 200 to """{"id":"k","name":"n","permissions":[$list]}"""
        answers["GET users/me"] = 200 to """{"id":"me","name":"Mamie"}"""
        answers["GET server/features"] = 200 to """{"trash":true}"""
        answers["GET server/config"] = 200 to """{"trashDays":30}"""
    }

    @Test
    fun `a key made by hand is used as it is`() {
        rights(Connector.needed(canTrash = false))
        assertEquals(Connection(address, "mine", "me", "Mamie"), withKey())
        rights(listOf("all"))
        assertEquals(Connection(address, "mine", "me", "Mamie", canTrash = true), withKey())
        assertTrue("nothing is made nor removed", calls.all { it.startsWith("GET") })
    }

    @Test
    fun `the rights that lack are named, the trash ones only when it is wanted`() {
        rights(Connector.needed(canTrash = false) - "face.read")
        val failure = assertThrows(ConnectionFailure::class.java) { withKey() }
        assertEquals(ConnectionProblem.MISSING_RIGHTS, failure.problem)
        assertEquals(listOf("face.read"), failure.missing)
        rights(Connector.needed(canTrash = false))
        assertEquals(Connector.CHANGE, assertThrows(ConnectionFailure::class.java) { withKey(true) }.missing)
        rights(Connector.needed(canTrash = true))
        assertTrue(withKey(true).canTrash)
    }

    @Test
    fun `a wrong key is told apart`() {
        answers["GET api-keys/me"] = 401 to ""
        assertEquals(ConnectionProblem.WRONG_KEY, assertThrows(ConnectionFailure::class.java) { withKey() }.problem)
        val broken = assertThrows(ConnectionFailure::class.java) { withKey(key = "two\nlines") }
        assertEquals(ConnectionProblem.WRONG_KEY, broken.problem)
    }
}
