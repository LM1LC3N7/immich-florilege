package co.milcent.florilege

import android.app.ActivityManager
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.math.roundToInt

/** The last lines of the log, for the report. The same rule holds: figures and types of errors only. */
class Journal {
    private val lines = ArrayDeque<String>()

    @Synchronized
    fun add(line: String) {
        if (lines.size == MAX_LINES) lines.removeFirst()
        lines += line
    }

    @Synchronized
    fun lines(): List<String> = lines.toList()

    private companion object {
        const val MAX_LINES = 150
    }
}

/**
 * What the person sends: one small file with all it takes to judge the choices and how the app holds up, so that
 * nobody has to look for the log of Android.
 */
@Serializable
class Report(
    val version: String,
    /** Why Android ended the app the last times (ApplicationExitInfo.REASON_*), the latest first. */
    val ends: List<Int>,
    /** Where it failed the last time: see [Crash]. */
    val crash: String?,
    val journal: List<String>,
    /** Photos compared without finding a scene: their number is enough. */
    val nothing: Int,
    val answers: List<SavedAnswer>,
) {
    fun encode(): String = Json.encodeToString(serializer(), this)

    companion object {
        fun of(
            context: Context,
            session: Session,
            journal: Journal,
            compared: Int,
            crash: String? = null,
        ) = Report(
            version = BuildConfig.VERSION_NAME,
            ends =
                context
                    .getSystemService(ActivityManager::class.java)
                    .getHistoricalProcessExitReasons(null, 0, 5)
                    .map { it.reason },
            crash = crash,
            journal = journal.lines(),
            nothing = compared,
            answers = session.answers.map(::light),
        )

        /** Without the day, which is nobody's business, nor decimals that mean nothing. */
        private fun light(answer: SavedAnswer) =
            answer.copy(
                day = null,
                years = emptySet(),
                details =
                    answer.details.mapValues { (_, detail) ->
                        detail.copy(values = detail.values.mapValues { (it.value * 10_000).roundToInt() / 10_000.0 })
                    },
            )

        /** Writes [report] where only the chosen application may read it, and gives the way to send it. */
        fun intent(
            context: Context,
            report: Report,
        ): Intent {
            val file = File(File(context.cacheDir, "report").apply { mkdirs() }, "florilege.txt")
            file.writeText(report.encode())
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.report", file)
            return Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .apply { clipData = ClipData.newRawUri(null, uri) }
        }
    }
}
