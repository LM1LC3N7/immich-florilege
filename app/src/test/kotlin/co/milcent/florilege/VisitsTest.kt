package co.milcent.florilege

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
class VisitsTest {
    private val kept =
        ApplicationProvider.getApplicationContext<Application>().getSharedPreferences("visits", Context.MODE_PRIVATE)
    private var season: Season? = null
    private var hour = 12

    /** The rare ones have tests of their own: the others count on who comes. */
    private var isLucky = false
    private val random =
        object : Random() {
            val real = Random(7)

            override fun nextBits(bitCount: Int) = real.nextBits(bitCount)

            override fun nextInt(until: Int) = if (until == Visits.SELDOM && !isLucky) 1 else real.nextInt(until)
        }
    private val visits = Visits(kept, random, { season }) { hour }

    @Test
    fun `somebody comes the first time, then now and then, never the same twice in a row`() {
        assertTrue(visits.opened() != null)
        var last: Visitor? = null
        val gaps = ArrayList<Int>()
        var gap = 0
        repeat(600) {
            gap++
            val visitor = visits.opened() ?: return@repeat
            assertNotEquals(last, visitor)
            visits.meet(visitor)
            last = visitor
            gaps += gap
            gap = 0
        }
        assertEquals("not always as long", setOf(1, 2, 3, 4), gaps.toSet())
        assertEquals("every two or three times", 2.5, gaps.average(), 0.3)
        assertEquals(Visitor.USUAL.toSet(), visits.met().keys)
        assertEquals(gaps.size, visits.met().values.sum())
    }

    @Test
    fun `one comes at the second OK, not a slow one, and more often until three were met`() {
        val gaps = ArrayList<Int>()
        var gap = 0
        while (visits.met().size < 3) {
            gap++
            val visitor = visits.sorted() ?: continue
            if (gaps.isEmpty()) assertTrue("$visitor", visitor.speed > 40f)
            visits.meet(visitor)
            gaps += gap
            gap = 0
        }
        assertEquals(2, gaps.first())
        assertTrue("$gaps", gaps.drop(1).all { it in 3..5 })
    }

    @Test
    fun `whoever sorted before and met nobody does not wait for long either`() {
        kept.edit().putInt("seriesToVisit", 11).commit()
        assertNull(visits.sorted())
        assertTrue(visits.sorted() != null)
    }

    @Test
    fun `sorting brings some too, less often`() {
        Visitor.entries.forEach(visits::meet)
        val came = (1..90).count { visits.sorted() != null }
        assertTrue("$came", came in 7..15)
    }

    @Test
    fun `turned off, nobody comes, and who was met is still known`() {
        visits.meet(Visitor.CAT)
        visits.isOn = false
        repeat(50) {
            assertNull(visits.opened())
            assertNull(visits.sorted())
        }
        assertEquals(mapOf(Visitor.CAT to 1), Visits(kept).met())
    }

    @Test
    fun `each season brings its own among the others, and they are gone with it`() {
        for (now in Season.entries) {
            season = now
            val came = List(400) { visits.opened()?.also(visits::meet) }.filterNotNull()
            val own = Visitor.entries.single { it.season == now }
            assertEquals((Visitor.USUAL + own).toSet(), came.toSet())
            // One among seven: it does not take the place of the others.
            assertTrue("$own", came.count { it == own } in came.size / 14..came.size / 4)
        }
        season = null
        assertTrue(List(400) { visits.opened()?.also(visits::meet) }.all { it?.season == null })
        assertEquals(
            "who was met stays in the notebook",
            Visitor.entries.filterNot { it.isRare }.toSet(),
            visits.met().keys,
        )
    }

    @Test
    fun `the rare ones come seldom, each at its time, and never to whoever hardly knows the others`() {
        isLucky = true
        val first = generateSequence { visits.opened()?.also(visits::meet) ?: Visitor.CAT }.take(400).toList()
        val rare = first.count { it.isRare }
        assertTrue("$rare", rare in 3..30)
        for ((time, others) in mapOf(3 to Visitor.BALLOON, 12 to Visitor.OWL, 20 to null, 22 to Visitor.BALLOON)) {
            hour = time
            kept.edit().clear().commit()
            val came = List(3_000) { visits.opened()?.also(visits::meet) }.filterNotNull()
            assertTrue(came.take(3).none { it.isRare })
            assertTrue("$time h", Visitor.FOX in came && others !in came)
            assertEquals("only at night", time < 6 || time > 20, Visitor.OWL in came)
            assertEquals("in the light", time in 8..18, Visitor.BALLOON in came)
        }
        assertTrue("nothing seems to be missing without them", Visitor.USUAL.none { it.isRare })
    }

    @Test
    fun `the first one of all is never of a season`() {
        for (now in Season.entries) {
            season = now
            repeat(50) {
                kept.edit().clear().commit()
                assertEquals(null, visits.opened()!!.season)
            }
        }
    }

    @Test
    fun `what version 0_5_1 has saved is still read`() {
        kept
            .edit()
            .putInt("met-CAT", 3)
            .putInt("met-DUCKS", 1)
            .putString("lastVisitor", "CAT")
            .putInt("openingsToVisit", 2)
            .putInt("seriesToVisit", 5)
            .putBoolean("visits", true)
            .commit()
        season = Season.WINTER
        assertEquals(mapOf(Visitor.CAT to 3, Visitor.DUCKS to 1), visits.met())
        assertNull(visits.opened())
        assertTrue(visits.opened() !in listOf(null, Visitor.CAT))
    }

    @Test
    fun `everyone comes in, stays on the ground and goes out on the other side`() {
        for (visitor in Visitor.entries) {
            val road = Road(visitor, 400f, 500f)
            val width = visitor.size.width.value
            assertEquals(-width, road.left(0f), 0.1f)
            assertEquals(400f, road.left(road.length), 0.1f)
            for (time in 0..100) {
                assertTrue(road.top(road.length * time / 100, null) in 0f..500f - visitor.size.height.value)
            }
            val ground = 500f - visitor.size.height.value
            if (visitor == Visitor.BALLOON) {
                assertTrue("never lands", (0..100).all { road.top(road.length * it / 100, null) < ground - 60 })
            } else {
                assertEquals("lands in the middle", ground, road.top(road.length / 2, null), 0.1f)
            }
        }
    }
}
