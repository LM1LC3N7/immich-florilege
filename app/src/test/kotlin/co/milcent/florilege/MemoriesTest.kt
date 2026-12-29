package co.milcent.florilege

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.immich.Clutter
import co.milcent.florilege.immich.ClutterPage
import co.milcent.florilege.immich.LibraryCount
import co.milcent.florilege.immich.PhotoPage
import co.milcent.florilege.immich.PhotoSource
import co.milcent.florilege.immich.Place
import co.milcent.florilege.immich.Selection
import co.milcent.florilege.immich.day
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.time.LocalDate

/** The old photos of the home screen: which ones, and those not to be shown again. */
@RunWith(RobolectricTestRunner::class)
class MemoriesTest {
    private val today = LocalDate.of(2026, 6, 10)
    private val options =
        ApplicationProvider.getApplicationContext<Application>().getSharedPreferences("t", Context.MODE_PRIVATE)
    private val out = HashSet<String>()
    private val failures = ArrayList<IOException>()
    private val asked = ArrayList<String>()

    /** Two photos of each June, and one of another day. */
    private var junes = listOf(2019, 2021, 2024)
    private var broken = false

    private val source =
        object : PhotoSource {
            override fun sameMonth(
                today: LocalDate,
                years: Int,
                isOut: (String) -> Boolean,
            ): Map<Int, List<Photo>> {
                asked += "month"
                if (broken) throw IOException()
                val found = junes.associateWith { year -> listOf("a$year", "b$year").filterNot(isOut).map(::photo) }
                return found.filterValues { it.isNotEmpty() }.takeIf { it.size >= years }.orEmpty()
            }

            override fun memory(
                today: LocalDate,
                isOut: (String) -> Boolean,
            ): Photo? {
                asked += "memory"
                return listOf("c2015", "d2016").firstOrNull { !isOut(it) }?.let(::photo)
            }

            override fun place(id: String): String? {
                asked += "place $id"
                if (broken) throw IOException()
                return "Quimper, France"
            }

            override fun photos(
                cursor: String?,
                selection: Selection?,
            ): PhotoPage = error("Not here")

            override fun clutter(
                clutter: Clutter,
                place: Place,
                size: Int,
            ): ClutterPage = error("Not here")

            override fun knows(clutter: Clutter): Boolean = error("Not here")

            override fun count(clutter: Clutter): Int = error("Not here")

            override fun count(): LibraryCount = error("Not here")

            override fun albums() = error("Not here")
        }

    private fun photo(id: String) =
        Photo(id, "$id.jpg", LocalDate.of(id.drop(1).toInt(), 6, 3).toEpochDay() * 86_400_000L, 4000, 3000)

    private val state = MutableStateFlow(UiState())

    /** As when the app is opened. */
    private fun memories(): Memories {
        state.value = UiState(memories = MemoryState(hidden = options.hiddenMemories()))
        val scope = CoroutineScope(Dispatchers.Unconfined)
        return Memories(scope, state, options, { it in out }) { failures += it }
    }

    private val shown get() =
        state.value.memories.photos
            .map { it.id }

    /** What is asked away from the main thread comes back a little later. */
    private fun waitFor(done: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000L
        while (!done() && System.nanoTime() < end) Thread.sleep(5)
        assertTrue(done())
    }

    private fun loaded() = memories().also { runBlocking { it.load(source, today) } }

    @Test
    fun `three years of this month, the oldest first`() {
        val memories = loaded()
        assertEquals(
            listOf(2019, 2021, 2024),
            state.value.memories.photos
                .map { it.day.year },
        )
        assertEquals("nothing about a photo before it is opened", listOf("month"), asked)
    }

    @Test
    fun `what the cleaning sends to the trash leaves the home screen`() {
        loaded().follow()
        val gone = shown.first()
        out += gone
        // No scene is concerned: only the count of the photos sorted tells it.
        state.update { it.copy(sorted = it.sorted + 1) }
        waitFor { gone !in shown }
        assertEquals(3, shown.size)
    }

    @Test
    fun `fewer years, and it is the memory of today`() {
        junes = listOf(2019, 2021)
        assertEquals(listOf("c2015"), loaded().let { shown })
    }

    @Test
    fun `what waits to be sorted or was not kept is no memory`() {
        out += "a2019"
        val memories = loaded()
        assertEquals("b2019", shown.first())
        // Found by the search a little later: only that one changes.
        out += "a2021"
        memories.refresh()
        assertEquals(listOf("b2019", "b2021", "a2024"), shown)
    }

    @Test
    fun `one that is hidden stays until its page is left, and never comes back`() {
        val memories = loaded()
        memories.see("a2021")
        memories.hide("a2021", true)
        assertEquals("the page does not move", listOf("a2019", "a2021", "a2024"), shown)
        memories.leave()
        assertEquals(listOf("a2019", "b2021", "a2024"), shown)
        assertEquals("at the next start too", listOf("a2019", "b2021", "a2024"), loaded().let { shown })
    }

    @Test
    fun `it can be taken back at once`() {
        val memories = loaded()
        memories.see("a2021")
        memories.hide("a2021", true)
        memories.hide("a2021", false)
        memories.leave()
        assertEquals(listOf("a2019", "a2021", "a2024"), shown)
        memories()
        assertEquals(emptySet<String>(), state.value.memories.hidden)
    }

    @Test
    fun `the memory of today can be hidden too`() {
        junes = emptyList()
        val memories = loaded()
        memories.see("c2015")
        memories.hide("c2015", true)
        memories.leave()
        waitFor { shown == listOf("d2016") }
    }

    @Test
    fun `another account starts with nothing hidden`() {
        val memories = loaded()
        memories.hide("a2021", true)
        memories.forget()
        memories()
        assertEquals(MemoryState(), state.value.memories)
    }

    @Test
    fun `one request for each photo that is opened`() {
        val memories = loaded()
        repeat(2) { memories.see("a2021") }
        waitFor {
            state.value.memories.places
                .isNotEmpty()
        }
        assertEquals("Quimper, France", state.value.memories.places["a2021"])
        assertEquals(listOf("month", "place a2021"), asked)
    }

    @Test
    fun `nothing is shown when it fails`() {
        broken = true
        assertEquals(emptyList<String>(), loaded().let { shown })
        assertEquals(1, failures.size)
    }
}
