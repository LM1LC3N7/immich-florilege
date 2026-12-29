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
    private val visits = Visits(kept, Random(7))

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
        assertEquals(Visitor.entries.toSet(), visits.met().keys)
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
    fun `everyone comes in, stays on the ground and goes out on the other side`() {
        for (visitor in Visitor.entries) {
            val road = Road(visitor, 400f, 500f)
            val width = visitor.size.width.value
            assertEquals(-width, road.left(0f), 0.1f)
            assertEquals(400f, road.left(road.length), 0.1f)
            for (time in 0..100) {
                assertTrue(road.top(road.length * time / 100, null) in 0f..500f - visitor.size.height.value)
            }
            assertEquals("lands in the middle", 500f - visitor.size.height.value, road.top(road.length / 2, null), 0.1f)
        }
    }
}
