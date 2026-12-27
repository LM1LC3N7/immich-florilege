package co.milcent.immichtri

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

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
}
