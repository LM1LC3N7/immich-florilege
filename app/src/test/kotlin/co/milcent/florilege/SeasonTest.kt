package co.milcent.florilege

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** With Robolectric: the countries of the time zones are those of Android. */
@RunWith(RobolectricTestRunner::class)
class SeasonTest {
    private fun year(zone: String) = (1..12).map { Season.of(LocalDate.of(2027, it, 1), zone) }

    private val north =
        listOf(Season.WINTER, Season.WINTER) +
            listOf(Season.SPRING, Season.SUMMER, Season.AUTUMN).flatMap { listOf(it, it, it) } +
            Season.WINTER

    @Test
    fun `whole months, in the north`() {
        for (zone in listOf("Europe/Paris", "America/Montreal", "Asia/Tokyo")) assertEquals(zone, north, year(zone))
        assertEquals(Season.WINTER, Season.of(LocalDate.of(2028, 2, 29), "Europe/Paris"))
        assertEquals(Season.SPRING, Season.of(LocalDate.of(2027, 5, 31), "Europe/Paris"))
        assertEquals(Season.SUMMER, Season.of(LocalDate.of(2027, 6, 1), "Europe/Paris"))
        assertEquals(Season.AUTUMN, Season.of(LocalDate.of(2027, 11, 30), "Europe/Paris"))
    }

    @Test
    fun `six months later in the south`() {
        for (zone in listOf(
            "Pacific/Auckland",
            "America/Argentina/Buenos_Aires",
            "Africa/Johannesburg",
            "Australia/Sydney",
        )) {
            assertEquals(zone, north.drop(6) + north.take(6), year(zone))
        }
    }

    @Test
    fun `nothing in the tropics nor in doubt`() {
        val zones =
            listOf("Indian/Reunion", "America/Martinique", "Asia/Bangkok", "Africa/Dakar", "America/Sao_Paulo") +
                listOf("Pacific/Honolulu", "Australia/Darwin", "UTC", "GMT+02:00", "Etc/GMT-2", "Mars/Olympus", "")
        for (zone in zones) for (month in 1..12) assertNull(zone, Season.of(LocalDate.of(2027, month, 15), zone))
    }
}
