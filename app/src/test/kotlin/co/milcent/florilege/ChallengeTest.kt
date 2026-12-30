package co.milcent.florilege

import co.milcent.florilege.engine.Photo
import co.milcent.florilege.immich.Clutter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChallengeTest {
    private val photo = Photo("copy", "copy.mp4", 0, 10, 10, "video/mp4", 60_000_000)

    /** Days of the four challenges, in their order. */
    private val sort = 20_000L
    private val space = sort + 1
    private val month = sort + 2
    private val tidy = sort + 3

    @Test
    fun `each day has its own, and it can always be won`() {
        val quests = (sort..tidy).map { Challenge.of(it, Session(), hasTrash = true).quest }
        assertEquals(Quest.entries, quests)
        assertEquals(
            setOf(Quest.SORT),
            (sort..tidy).map { Challenge.of(it, Session(), hasTrash = false).quest }.toSet(),
        )
    }

    @Test
    fun `only what was done that day counts`() {
        val answer = SavedAnswer(photo, isKept = false, Clutter.VIDEO_LARGE, space)
        val session = Session(answers = listOf(answer))
        assertTrue(Challenge.of(space, session, hasTrash = true).isWon)
        assertFalse(Challenge.of(space + 4, session, hasTrash = true).isWon)
        assertEquals(1f / 12, Challenge.of(tidy, Session(listOf(answer.copy(day = tidy))), true).progress)
        assertTrue(Challenge.of(month, Session().withMonth("2020-06", month), hasTrash = true).isWon)
    }

    /** The better version is kept by the same answer: with it gone, nothing would be removed. */
    @Test
    fun `a copy goes for the sake of the better one`() {
        val answer = SavedAnswer(photo, isKept = false, Clutter.VIDEO_COPIES, space, better = photo.copy(id = "best"))
        assertEquals(setOf("best"), answer.decision.kept)
        assertEquals(setOf("copy"), answer.decision.spare)
        assertEquals(60_000_000L, answer.spareBytes)
        assertEquals(1, Session(listOf(answer)).cleaned)
        val both = SavedAnswer(photo, isKept = true, Clutter.VIDEO_COPIES, space, better = photo.copy(id = "best"))
        assertEquals(emptySet<String>(), both.spare)
    }

    @Test
    fun `months and challenges won add up with those of another phone`() {
        val here = Session().withMonth("2020-06", 5).withMonth("2020-06", 9).withWin(5)
        assertEquals(mapOf("2020-06" to 5L), here.months)
        val all = here.copy(elsewhere = Past(months = mapOf("2020-06" to 3L, "2021-01" to 4L), wins = setOf(4, 5)))
        assertEquals(mapOf("2020-06" to 5L, "2021-01" to 4L), all.months)
        assertEquals(setOf(4L, 5L), all.wins)
        // Kept when the old answers leave.
        assertEquals(here.months, (here.past + emptyList<SavedAnswer>()).months)
        assertTrue(Trophy.ONE_MONTH in Trophy.of(all))
    }
}
