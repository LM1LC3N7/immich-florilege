package co.milcent.immichtri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.UUID

class PhotoLogTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "log") }

    @Test
    fun `it is found again, and only new photos are written`() {
        val ids = List(100_000) { UUID.randomUUID().toString() }
        PhotoLog(file).apply {
            add(ids)
            flush()
            add(ids)
            flush()
        }
        assertEquals("eight bytes each", 800_000, file.length())
        val again = PhotoLog(file)
        assertEquals(ids.size, again.size)
        assertTrue(ids.all { it in again })
        assertFalse(UUID.randomUUID().toString() in again)
        again.clear()
        assertEquals(0, PhotoLog(file).size)
    }

    @Test
    fun `a write cut in the middle does not spoil the next ones`() {
        PhotoLog(file).apply {
            add(listOf("a", "b"))
            flush()
        }
        file.writeBytes(file.readBytes().copyOf(13))
        PhotoLog(file).apply {
            add(listOf("c"))
            flush()
        }
        val again = PhotoLog(file)
        assertTrue("a" in again && "b" !in again && "c" in again)
    }
}
