package co.milcent.florilege.immich

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerAddressTest {
    @Test
    fun `a public name is only tried encrypted`() {
        val expected = listOf("https://photos.example.org")
        assertEquals(expected, ServerAddress.candidates(" photos.example.org/ "))
        assertEquals(expected, ServerAddress.candidates("http://photos.example.org"))
        assertEquals(expected, ServerAddress.candidates("https://photos.example.org/auth/login?x=1"))
    }

    @Test
    fun `at home the usual port is guessed`() {
        assertEquals(
            listOf("https://192.168.1.20", "http://192.168.1.20:2283", "http://192.168.1.20"),
            ServerAddress.candidates("192.168.1.20"),
        )
        assertEquals(listOf("http://nas.local:8080"), ServerAddress.candidates("http://nas.local:8080"))
    }

    @Test
    fun `https typed at home is never lowered to http`() {
        assertEquals(listOf("https://192.168.1.20"), ServerAddress.candidates("https://192.168.1.20"))
        assertEquals(listOf("https://nas.local:8443"), ServerAddress.candidates("HTTPS://nas.local:8443/"))
    }

    @Test
    fun `nonsense gives nothing`() {
        for (text in listOf("", "   ", "ma maison", "ftp://nas", "https://user:pw@nas")) {
            assertEquals(text, emptyList<String>(), ServerAddress.candidates(text))
        }
    }

    @Test
    fun `lookalike public names are not home`() {
        assertFalse(ServerAddress.isHome("192.168.1.20.example.org"))
        assertFalse(ServerAddress.isHome("8.8.8.8"))
        assertFalse(ServerAddress.isHome("172.32.0.1"))
        assertTrue(ServerAddress.isHome("172.20.0.1"))
        assertTrue(ServerAddress.isHome("nas"))
    }
}
