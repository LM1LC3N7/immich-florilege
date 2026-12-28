package co.milcent.florilege

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class ReportTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val answer =
        SavedAnswer(
            confidence = "SURE",
            photos = listOf("a", "b"),
            advisedRemoval = listOf("b"),
            best = "a",
            reasons = emptyList(),
            details = mapOf("a" to SavedDetail("BEST", mapOf("SHARPNESS" to 0.123456789))),
            kept = listOf("a"),
            day = 20_000,
        )

    @Test
    fun `one file says it all, without the day nor the photos that did not serve`() {
        val journal = Journal()
        repeat(200) { journal.add("line $it") }
        val report = Report.of(context, Session(listOf(answer), setOf("unused1", "unused2")), journal, 2)
        val intent = Report.intent(context, report)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)!!
        val text = context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
        assertEquals(report.encode(), text)
        assertTrue("0.1235" in text && "line 199" in text && "\"nothing\":2" in text)
        assertTrue("\"day\"" !in text && "unused1" !in text && "line 49\"" !in text)
    }

    @Test
    fun `a failure leaves where it happened, never what it says, and Android still knows`() {
        fun endless(n: Int): Int = endless(n + 1) + 1
        val told = ArrayList<Throwable>()
        val file = Crash.file(context)
        val crash = Crash(file) { _, error -> told += error }
        val secret = IOException("https://photos.exemple.fr/noel.jpg")
        val error = IllegalStateException("Mamie", secret)
        crash.uncaughtException(Thread.currentThread(), error)
        val text = file.readText()
        assertTrue(text, text.startsWith(BuildConfig.VERSION_NAME) && "ReportTest.kt" in text)
        assertTrue(text, "java.lang.IllegalStateException" in text && "java.io.IOException" in text)
        assertTrue(text, "exemple" !in text && "Mamie" !in text)
        val report = Report.of(context, Session(), Journal(), 0, text).encode()
        assertTrue(report, "java.lang.IllegalStateException" in report)

        val deep = assertThrows(StackOverflowError::class.java) { endless(0) }
        crash.uncaughtException(Thread.currentThread(), deep)
        assertTrue("replaced, and short", file.readText().lines().size < 50 && "IOException" !in file.readText())

        Crash(context.filesDir) { _, last -> told += last }.uncaughtException(Thread.currentThread(), error)
        assertEquals("even when it cannot be written", listOf(error, deep, error), told)
    }
}
