package co.milcent.florilege.engine

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class FilmCopiesTest {
    private val hashes =
        List(3) { seed -> ThumbHash.parse(Random(seed).nextBytes(24).also { it[3] = 7 })!! }

    private fun film(
        id: String,
        duration: Long = 12_000,
        takenAt: Long = 0,
        height: Int = 1080,
        size: Long = 80_000_000,
        look: Int = 0,
    ) = Photo(
        id,
        "$id.mp4",
        takenAt,
        height * 16 / 9,
        height,
        "video/mp4",
        size,
        thumbHash = hashes[look],
        duration = duration,
    )

    private fun copies(vararg films: Photo) =
        FilmCopies.find(films.toList()).entries.associate { (copy, better) -> copy.id to better.id }

    @Test
    fun `the lighter version goes, whatever its date`() {
        val best = film("PXL_1")
        val sent = film("VID-WA1", duration = 12_100, takenAt = 90 * DAY, height = 480, size = 3_000_000)
        val export = film("export", duration = 12_600, height = 720, size = 20_000_000)
        assertEquals(mapOf("VID-WA1" to "PXL_1", "export" to "PXL_1"), copies(sent, best, export))
    }

    @Test
    fun `two films are not copies when anything tells them apart`() {
        val best = film("a")
        assertEquals(emptyMap<String, String>(), copies(best, film("b", look = 1, height = 480)))
        assertEquals(emptyMap<String, String>(), copies(best, film("b", duration = 14_000, height = 480)))
        assertEquals(emptyMap<String, String>(), copies(best, film("b", height = 480).copy(width = 480)))
        assertEquals(emptyMap<String, String>(), copies(film("a", duration = 0), film("b", duration = 0, height = 480)))
    }

    @Test
    fun `a camera at the door films the same view every day`() {
        assertEquals(emptyMap<String, String>(), copies(*Array(5) { film("door$it", takenAt = it * DAY) }))
    }

    @Test
    fun `what the person cares about is no copy to remove`() {
        val loved = film("loved", height = 480, size = 3_000_000).copy(isFavorite = true)
        assertEquals(emptyMap<String, String>(), copies(film("a"), loved))
    }

    private companion object {
        const val DAY = 24 * 3_600_000L
    }
}
