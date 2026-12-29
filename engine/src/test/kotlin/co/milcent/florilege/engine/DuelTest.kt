package co.milcent.florilege.engine

import co.milcent.florilege.engine.Duel.Answer.BOTH
import co.milcent.florilege.engine.Duel.Answer.LEFT
import co.milcent.florilege.engine.Duel.Answer.RIGHT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DuelTest {
    private fun scored(
        verdict: Verdict,
        score: Double,
    ) = Detail(verdict, mapOf(Criterion.EYES to score), mapOf(Criterion.EYES to 1.0))

    /** The best one, two that are close, and one that is clearly worse. */
    private fun advice(
        best: Photo = photo("best"),
        vararg more: Pair<Photo, Verdict>,
    ): Advice {
        val photos = listOf(photo("near"), best, photo("worse"), photo("nearer")) + more.map { it.first }
        val details =
            mapOf(
                "near" to scored(Verdict.KEPT_CLOSE, 0.80),
                "best" to scored(Verdict.BEST, 0.90),
                "worse" to scored(Verdict.REMOVED, 0.40),
                "nearer" to scored(Verdict.KEPT_NO_REASON, 0.85),
            ) + more.associate { (photo, verdict) -> photo.id to scored(verdict, 0.5) }
        return Advice(photos, best, setOf("worse"), Confidence.UNSURE, emptyList(), details)
    }

    private fun pair(vararg answers: Duel.Answer) =
        Duel(advice(), answers.toList()).let { listOf(it.left.id, it.right.id) }

    private fun kept(vararg answers: Duel.Answer) =
        Duel(advice(), answers.toList()).let {
            assertTrue(it.isOver)
            it.kept
        }

    @Test
    fun `the best one meets those that are as good, the closest first, and never the one that is worse`() {
        assertEquals(2, Duel(advice()).rounds)
        assertFalse(Duel(advice()).isOver)
        assertEquals(listOf("best", "nearer"), pair())
        assertEquals("who stays does not move", listOf("best", "near"), pair(LEFT))
        assertEquals(listOf("near", "nearer"), pair(RIGHT))
        assertEquals(listOf("best", "near"), pair(BOTH))
    }

    @Test
    fun `only who won stays, and both of those that were kept together`() {
        assertEquals(setOf("best"), kept(LEFT, LEFT))
        assertEquals(setOf("near"), kept(LEFT, RIGHT))
        assertEquals(setOf("nearer"), kept(RIGHT, RIGHT))
        assertEquals(setOf("near"), kept(RIGHT, LEFT))
        assertEquals(setOf("best", "nearer"), kept(BOTH, LEFT))
        assertEquals("kept for good", setOf("best", "nearer", "near"), kept(BOTH, RIGHT))
        assertEquals(setOf("near", "nearer"), kept(RIGHT, BOTH))
    }

    @Test
    fun `what the person marked stays, even when it loses`() {
        val loved = photo("best").copy(isFavorite = true)
        assertEquals(setOf("best", "near"), Duel(advice(loved), listOf(LEFT, RIGHT)).kept)
        val album = advice(photo("best"), photo("album") to Verdict.KEPT_ALBUM)
        assertEquals(setOf("album", "nearer"), Duel(album, listOf(RIGHT, RIGHT)).kept)
    }

    @Test
    fun `there is no duel without a doubt`() {
        val sure =
            advice().run {
                copy(
                    remove = setOf("near", "nearer", "worse"),
                    details =
                        details +
                            mapOf(
                                "near" to scored(Verdict.REMOVED, 0.1),
                                "nearer" to scored(Verdict.REMOVED, 0.1),
                            ),
                )
            }
        assertFalse(sure.isNarrow)
        assertThrows(IllegalArgumentException::class.java) { Duel(sure) }
    }
}
