package co.milcent.florilege.immich

import com.sun.net.httpserver.HttpServer
import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.KeyStore
import java.util.concurrent.ConcurrentHashMap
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
    private val bodies = ConcurrentHashMap<String, String>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val address = "http://127.0.0.1:${server.address.port}"

    init {
        server.createContext("/") { exchange ->
            val call = "${exchange.requestMethod} ${exchange.requestURI.path.removePrefix("/api/")}"
            calls += call
            val sent = exchange.requestBody.readBytes()
            check(sent.size < 10_000)
            bodies[call] = sent.decodeToString()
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
        // What Immich 4.0.1 answers when it takes no password.
        answers["GET server/features"] = 200 to """{"trash":true,"passwordLogin":false}"""
        check("POST auth/login", 401, "", ConnectionProblem.PASSWORD_LOGIN_OFF)
        answers["GET server/features"] = 200 to """{"trash":true,"passwordLogin":true}"""
        check("POST auth/login", 401, "", ConnectionProblem.WRONG_PASSWORD)
        check("POST auth/login", 500, "", ConnectionProblem.REFUSED)
        check("POST auth/login", 200, "<html>", ConnectionProblem.NOT_FOUND)
        check("GET server/ping", 200, "<html>router</html>", ConnectionProblem.NOT_FOUND)
        check("GET server/version", 200, """{"major":3,"minor":9,"patch":9}""", ConnectionProblem.TOO_OLD)
        check("POST api-keys", 403, "", ConnectionProblem.REFUSED)
    }

    private fun startSso(canTrash: Boolean = false): Sso {
        answers.putIfAbsent("GET server/features", 200 to """{"trash":false,"oauth":true}""")
        answers.putIfAbsent("POST oauth/authorize", 201 to """{"url":"https://sso.example/login"}""")
        answers.putIfAbsent("POST oauth/callback", 201 to """{"accessToken":"t","userId":"me","name":"Mamie"}""")
        return Connector("phone").startSso(address, canTrash)
    }

    private fun sent(
        call: String,
        name: String,
    ) = Json
        .parseToJsonElement(bodies.getValue(call))
        .jsonObject
        .getValue(name)
        .jsonPrimitive.content

    @Test
    fun `what an Immich accepts is known before the sign in`() {
        fun find() = Connector("phone").find(address)
        answers["GET server/features"] = 200 to """{"trash":true,"oauth":true,"passwordLogin":false}"""
        assertEquals(Server(address, takesPassword = false, hasSso = true), find())
        answers["GET server/features"] = 200 to """{"trash":true,"oauth":false,"passwordLogin":true}"""
        assertEquals(Server(address, takesPassword = true, hasSso = false), find())
        // Not told: both are offered, and the sign in will tell.
        answers["GET server/features"] = 500 to ""
        assertEquals(Server(address), find())
        answers["GET server/ping"] = 500 to ""
        val failure = assertThrows(ConnectionFailure::class.java) { find() }
        assertEquals(ConnectionProblem.NOT_FOUND, failure.problem)
        assertTrue(calls.none { it.startsWith("POST") })
    }

    @Test
    fun `through the browser too, only a key of this phone is left`() {
        val sso = startSso()
        assertEquals("https://sso.example/login", sso.page)
        assertEquals("app.immich:///oauth-callback", sent("POST oauth/authorize", "redirectUri"))
        val state = sent("POST oauth/authorize", "state")
        // Browsers write this address with one slash or three.
        val answer = "app.immich:/oauth-callback?code=c%2F1&state=$state"
        assertEquals(Connection(address, "key", "me", "Mamie"), Connector("phone").finishSso(sso, answer))
        assertEquals("app.immich:///oauth-callback?code=c%2F1&state=$state", sent("POST oauth/callback", "url"))
        assertEquals(state, sent("POST oauth/callback", "state"))
        val verifier = sent("POST oauth/callback", "codeVerifier")
        assertEquals(challenge(verifier), sent("POST oauth/authorize", "codeChallenge"))
        assertTrue("DELETE api-keys/old" in calls)
        assertEquals("POST auth/logout", calls.last())
    }

    @Test
    fun `an answer that was not asked for never reaches Immich`() {
        val sso = startSso()
        val state = sent("POST oauth/authorize", "state")
        for (answer in listOf(
            "app.immich:///oauth-callback?code=c&state=other",
            "app.immich:///oauth-callback?code=c",
            "app.immich:///oauth-callback?error=access_denied&state=$state",
            "app.immich:///elsewhere?code=c&state=$state",
            "https://sso.example/oauth-callback?code=c&state=$state",
            "app.immich:///oauth-callback?code=a b&state=$state",
        )) {
            val failure = assertThrows(ConnectionFailure::class.java) { Connector("phone").finishSso(sso, answer) }
            assertEquals(answer, ConnectionProblem.SSO_REFUSED, failure.problem)
        }
        assertTrue("POST oauth/callback" !in calls)
    }

    @Test
    fun `each failure of the browser sign in is told apart`() {
        fun starts(canTrash: Boolean = false) =
            assertThrows(ConnectionFailure::class.java) { startSso(canTrash) }.problem
        answers["GET server/config"] = 200 to """{"trashDays":30}"""
        assertEquals(ConnectionProblem.TRASH_OFF, starts(canTrash = true))
        answers["GET server/features"] = 200 to """{"trash":true,"oauth":false}"""
        assertEquals(ConnectionProblem.SSO_OFF, starts())
        answers["GET server/features"] = 200 to """{"trash":true,"oauth":true}"""
        answers["POST oauth/authorize"] = 201 to """{"url":"intent://evil"}"""
        assertEquals(ConnectionProblem.REFUSED, starts())
        answers["POST oauth/authorize"] = 500 to ""
        assertEquals(ConnectionProblem.REFUSED, starts())
        answers.remove("POST oauth/authorize")
        val sso = startSso()
        val answer = "app.immich:///oauth-callback?code=c&state=${sent("POST oauth/authorize", "state")}"
        for ((status, problem) in listOf(400 to ConnectionProblem.SSO_REFUSED, 500 to ConnectionProblem.REFUSED)) {
            answers["POST oauth/callback"] = status to ""
            val failure = assertThrows(ConnectionFailure::class.java) { Connector("phone").finishSso(sso, answer) }
            assertEquals(problem, failure.problem)
        }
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
