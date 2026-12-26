package co.milcent.immichtri.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompositionTest {
    private val ranking = Ranking()
    private val image = picture(1)

    private fun portrait(
        id: String,
        box: FaceBox,
        eyes: Double = 0.9,
        composition: Composition = Composition(),
    ) = shot(photo(id), image, listOf(box), listOf(reading(eyes = eyes)), composition = composition)

    @Test
    fun `a leaning horizon is measured`() {
        for (tilt in listOf(-6.0, -2.0, 0.0, 3.0, 8.0)) {
            assertEquals(tilt, Composition.of(seaside(tilt)).tilt!!, 0.6)
        }
    }

    @Test
    fun `without a long line there is no horizon`() {
        for (seed in 1..6) assertNull(Composition.of(picture(seed)).tilt)
        assertNull("a slope, not a horizon", Composition.of(seaside(25.0)).tilt)
    }

    @Test
    fun `a subject cut by the edge has less room`() {
        val whole = Composition.of(seaside(ball = 320)).subject
        val cut = Composition.of(seaside(ball = 10)).subject
        assertNotNull(whole)
        assertEquals(1.0, whole!!.room, 0.0)
        assertTrue(cut!!.room < 0.5)
        assertTrue(whole.isSameAs(cut))
    }

    @Test
    fun `the straight shot is chosen, but the other is not called clearly worse`() {
        val advice = ranking.advise(listOf(shot(photo("leans"), seaside(6.0)), shot(photo("straight"), seaside())))
        assertEquals("straight", advice.best.id)
        assertEquals(setOf("straight"), advice.chosen)
        assertTrue(advice.remove.isEmpty())
    }

    @Test
    fun `the shot with the whole subject is chosen`() {
        val advice = ranking.advise(listOf(shot(photo("cut"), seaside(ball = 40)), shot(photo("whole"), seaside())))
        assertEquals("whole", advice.best.id)
    }

    @Test
    fun `a line that leans in every shot costs nothing`() {
        val leaning = Composition(tilt = 7.0)
        val shots = listOf("a", "b").map { portrait(it, face(), composition = leaning) }
        val details = ranking.advise(shots).details
        assertTrue(details.values.all { it.values.getValue(Criterion.LEVEL) == 1.0 })
    }

    @Test
    fun `what one shot does not show is not compared`() {
        val shots = listOf(portrait("a", face(), composition = Composition(tilt = 5.0)), portrait("b", face()))
        val detail = ranking.advise(shots).details.getValue("a")
        assertFalse(Criterion.LEVEL in detail.weights)
        assertEquals(1.0, detail.weights.values.sum(), 1e-9)
    }

    @Test
    fun `a face has its place`() {
        fun at(
            x: Double,
            y: Double,
        ) = placement(listOf(FaceBox(x - 0.1, y - 0.1, x + 0.1, y + 0.1)))
        assertEquals(1.0, at(0.5, 0.4), 0.0)
        assertEquals("on a third", 1.0, at(0.33, 0.4), 0.0)
        assertTrue("too low", at(0.5, 0.8) < 0.3)
        assertTrue("against the side", at(0.11, 0.4) < 0.5)
        assertTrue("against the top", at(0.5, 0.1) < 0.1)
        assertEquals("a close-up", 1.0, placement(listOf(FaceBox(0.1, 0.0, 0.9, 0.95))), 0.0)
    }

    @Test
    fun `the best composition never makes up for closed eyes`() {
        val open = portrait("open", FaceBox(0.0, 0.7, 0.2, 1.0), composition = Composition(tilt = 9.0))
        val shut = portrait("shut", FaceBox(0.4, 0.3, 0.6, 0.6), eyes = 0.3, composition = Composition(tilt = 0.0))
        assertEquals("open", ranking.advise(listOf(open, shut)).best.id)
    }
}
