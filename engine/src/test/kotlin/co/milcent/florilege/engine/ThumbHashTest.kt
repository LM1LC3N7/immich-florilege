package co.milcent.florilege.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Base64

class ThumbHashTest {
    @Test
    fun `parses the examples of the reference implementation`() {
        // https://evanw.github.io/thumbhash/
        for (text in listOf(
            "1QcSHQRnh493V4dIh4eXh1h4kJUI",
            "3PcNNYSFeXh/d3eld0iHZoZgVwh2",
            "HBkSHYSIeHiPiHh8eJd4eTN0EEQG",
        )) {
            val hash = ThumbHash.parse(Base64.getDecoder().decode(text))
            assertNotNull(text, hash)
            assertEquals(0.0, hash!!.distance(hash), 0.0)
        }
    }

    @Test
    fun `rejects anything else`() {
        assertNull(ThumbHash.parse(ByteArray(3)))
        assertNull(ThumbHash.parse(byteArrayOf(1, 2, 3, 4, 5, 6)))
    }
}
