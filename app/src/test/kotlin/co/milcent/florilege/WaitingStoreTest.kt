package co.milcent.florilege

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.Confidence
import co.milcent.florilege.engine.Criterion
import co.milcent.florilege.engine.Detail
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.engine.Reason
import co.milcent.florilege.engine.Verdict
import co.milcent.florilege.immich.Order
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.LocalDate
import kotlin.coroutines.CoroutineContext

@RunWith(RobolectricTestRunner::class)
class WaitingStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val photos = listOf("a", "b").map { Photo(it, "", 1_545_696_000_000, 4000, 3000) }
    private val advice =
        Advice(
            photos,
            photos[0],
            setOf("b"),
            Confidence.LIKELY,
            listOf(Reason.SHARPER),
            mapOf(
                "a" to Detail(Verdict.BEST, mapOf(Criterion.SHARPNESS to 0.9), mapOf(Criterion.SHARPNESS to 1.0)),
                "b" to Detail(Verdict.REMOVED, mapOf(Criterion.SHARPNESS to 0.2), mapOf(Criterion.SHARPNESS to 1.0)),
            ),
        )

    @Test
    fun `the scenes come back at the next start`() {
        val found = Found(listOf(advice), later = listOf(advice.copy(confidence = Confidence.UNSURE)))
        WaitingStore(context, "1").save(found)
        assertEquals(found, WaitingStore(context, "1").load())
    }

    @Test
    fun `the changes come back too, not those of scenes already answered`() {
        WaitingStore(context, "1").save(Found(listOf(advice), changes = mapOf("a" to emptySet(), "gone" to setOf("x"))))
        assertEquals(mapOf("a" to emptySet<String>()), WaitingStore(context, "1").load().changes)
    }

    @Test
    fun `a disk that is late does not bring back what was answered`() {
        WaitingStore(context, installedAt(context)).save(Found(listOf(advice)))
        val state = MutableStateFlow(UiState(waiting = listOf(advice)))
        // Nothing is ever written.
        val late =
            object : CoroutineDispatcher() {
                override fun dispatch(
                    context: CoroutineContext,
                    block: Runnable,
                ) = Unit
            }
        val options = context.getSharedPreferences("options", Context.MODE_PRIVATE)
        val waiting = WaitingScenes(context, state, options, CoroutineScope(late), Journal())
        assertEquals("of the last start", listOf(advice), waiting.load().next)
        state.value = UiState()
        waiting.save()
        assertEquals(Found(), waiting.load())
    }

    @Test
    fun `another version of the app compares again`() {
        WaitingStore(context, "1").save(Found(listOf(advice)))
        assertEquals(Found(), WaitingStore(context, "2").load())
    }

    @Test
    fun `the names and places of the photos are not written`() {
        val named = photos.map { it.copy(fileName = "anniversaire.jpg", latitude = 48.85, longitude = 2.35) }
        WaitingStore(context, "1").save(Found(listOf(advice.copy(photos = named, best = named[0]))))
        val text = File(context.noBackupFilesDir, "waiting.json").readText()
        assertFalse("anniversaire" in text || "48.85" in text)
    }

    /** Two hundred series may wait since the last charge. */
    @Test
    fun `with the recent photos first, those of today do not go behind all that waits`() {
        val today = LocalDate.of(2026, 8, 1)

        fun scene(day: Int) =
            photos.map { it.copy(id = "$day${it.id}", takenAt = (today.toEpochDay() + day) * 86_400_000L) }.let {
                advice.copy(photos = it, best = it[0], remove = setOf(it[1].id))
            }
        val waiting = listOf(-1, -2, -8, -9, -10).map(::scene)
        val new = listOf(0, -3, -200).map(::scene)
        val state = UiState(today = today, seriesSize = 2, order = Order.RECENT, waiting = waiting)

        fun order(state: UiState) =
            state.found(new).waiting.map {
                it.photos[0]
                    .id
                    .dropLast(1)
                    .toInt()
            }
        assertEquals("the series on screen stays", listOf(-1, -2, 0, -3, -8, -9, -10, -200), order(state))
        val surprise = listOf(-1, -2, -8, -9, -10, 0, -3, -200)
        assertEquals(surprise, order(state.copy(order = Order.SURPRISE)))
    }

    @Test
    fun `a damaged file is as good as none`() {
        File(context.noBackupFilesDir, "waiting.json").writeText("{")
        assertEquals(Found(), WaitingStore(context, "1").load())
    }
}
