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
    fun `https unless http is typed, at home too`() {
        assertEquals(listOf("https://immich.example.org"), ServerAddress.candidates("immich.example.org"))
        assertEquals(listOf("https://immich.lan"), ServerAddress.candidates("immich.lan"))
        assertEquals(listOf("https://192.168.1.20:2283"), ServerAddress.candidates("192.168.1.20:2283"))
    }

    @Test
    fun `http typed at home is followed, and the usual port is guessed after`() {
        assertEquals(
            listOf("http://immich.lan", "http://immich.lan:2283"),
            ServerAddress.candidates("http://immich.lan"),
        )
        assertEquals(listOf("http://nas.local:8080"), ServerAddress.candidates("http://nas.local:8080"))
    }

    @Test
    fun `http is only spoken of when it may help`() {
        for (text in listOf("192.168.1.20", "immich.lan:2283", "nas")) assertTrue(text, ServerAddress.mayNeedHttp(text))
        for (text in listOf("photos.example.org", "http://nas", "https://nas", "")) {
            assertFalse(text, ServerAddress.mayNeedHttp(text))
        }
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
