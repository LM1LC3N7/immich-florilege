package co.milcent.florilege.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    private fun candidates(vararg films: Photo) =
        FilmCopies.candidates(films.toList()).associate { set -> set.better.id to set.others.map { it.id }.toSet() }

    private val none = emptyMap<String, Set<String>>()

    @Test
    fun `the lighter version may be the copy, whatever its date`() {
        val best = film("PXL_1")
        val sent = film("VID-WA1", duration = 12_100, takenAt = 90 * DAY, height = 480, size = 3_000_000)
        val export = film("export", duration = 12_600, height = 720, size = 20_000_000)
        assertEquals(mapOf("PXL_1" to setOf("VID-WA1", "export")), candidates(sent, best, export))
    }

    @Test
    fun `two films are not even looked at when anything tells them apart`() {
        val best = film("a")
        assertEquals(none, candidates(best, film("b", look = 1, height = 480)))
        assertEquals(none, candidates(best, film("b", duration = 14_000, height = 480)))
        assertEquals(none, candidates(best, film("b", height = 480).copy(width = 480)))
        assertEquals(none, candidates(film("a", duration = 0), film("b", duration = 0, height = 480)))
    }

    /** It looks at the meaning of one picture: another cut or other colors do not mislead it. */
    @Test
    fun `what Immich takes for one is looked at, however different the thumbnail is`() {
        val best = film("a").copy(serverGroup = "g")
        val sent = film("b", look = 1, height = 480, duration = 12_700, takenAt = 9 * DAY).copy(serverGroup = "g")
        assertEquals(mapOf("a" to setOf("b")), candidates(best, sent))
        assertEquals(none, candidates(best, sent.copy(duration = 20_000)))
        assertFalse(FilmCopies.isSureUnseen(best, sent))
        assertTrue(FilmCopies.isSureUnseen(best, sent.copy(duration = 12_100)))
        assertFalse(FilmCopies.isSureUnseen(film("a"), film("b")))
    }

    @Test
    fun `a camera at the door films the same view every day`() {
        assertEquals(none, candidates(*Array(5) { film("door$it", takenAt = it * DAY).copy(serverGroup = "g") }))
    }

    @Test
    fun `what the person cares about is no copy to remove`() {
        val loved = film("loved", height = 480, size = 3_000_000).copy(isFavorite = true)
        assertEquals(none, candidates(film("a"), loved))
    }

    @Test
    fun `the same instants are looked at, whichever end was cut`() {
        val whole = film("a", duration = 11_000)
        assertEquals(1, FilmCopies.places(whole, film("b", duration = 11_100)).size)
        val (start, end) = FilmCopies.places(whole, film("b", duration = 10_000))
        assertEquals(listOf(1_500L to 1_500L, 5_000L to 5_000L, 8_500L to 8_500L), start)
        assertEquals(listOf(2_500L to 1_500L, 6_000L to 5_000L, 9_500L to 8_500L), end)
    }

    @Test
    fun `takes are filmed a few minutes one after the other`() {
        val films =
            listOf(film("late", takenAt = DAY), film("b", takenAt = 60_000), film("a"), film("c", takenAt = 600_000))
        assertEquals(listOf(listOf("a", "b", "c")), FilmCopies.neighbours(films).map { run -> run.map { it.id } })
    }

    private companion object {
        const val DAY = 24 * 3_600_000L
    }
}
