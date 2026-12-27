package co.milcent.immichtri.immich

import co.milcent.immichtri.engine.Photo
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class SelectionTest {
    private val august = Selection.of(LocalDate.of(2025, 8, 31), LocalDate.of(2025, 8, 1))

    private fun holds(date: String) = august.holds(Photo("a", "", Instant.parse(date).toEpochMilli(), 1, 1))

    @Test
    fun `both days are included, on the clock of the photo`() {
        assertEquals(true, holds("2025-08-01T00:00:00Z"))
        assertEquals(true, holds("2025-08-31T23:59:59Z"))
        assertEquals(false, holds("2025-07-31T23:59:59Z"))
        assertEquals(false, holds("2025-09-01T00:00:00Z"))
    }

    @Test
    fun `the server is asked for a little more, for the other side of the world`() {
        assertEquals("2025-07-31T00:00:00Z", august.taken()?.gte)
        assertEquals("2025-09-02T00:00:00Z", august.taken()?.lte)
        assertEquals(null, Selection(Album("a", "Holidays")).taken())
    }
}
