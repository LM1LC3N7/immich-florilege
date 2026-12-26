package co.milcent.immichtri

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import co.milcent.immichtri.engine.Advice
import co.milcent.immichtri.engine.Confidence
import co.milcent.immichtri.engine.Criterion
import co.milcent.immichtri.engine.Detail
import co.milcent.immichtri.engine.Photo
import co.milcent.immichtri.engine.Reason
import co.milcent.immichtri.engine.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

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

    @Test
    fun `a damaged file is as good as none`() {
        File(context.noBackupFilesDir, "waiting.json").writeText("{")
        assertEquals(Found(), WaitingStore(context, "1").load())
    }
}
