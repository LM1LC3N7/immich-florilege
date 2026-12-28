package co.milcent.florilege

import android.content.Context
import java.io.File

/**
 * Keeps where the app failed the last time, for the [Report] that the person sends by hand. Never what the error says: it
 * may hold an address or a name. Android then ends the app as usual.
 */
class Crash(
    private val file: File,
    private val next: Thread.UncaughtExceptionHandler?,
) : Thread.UncaughtExceptionHandler {
    override fun uncaughtException(
        thread: Thread,
        error: Throwable,
    ) {
        try {
            file.writeText(trace(error))
        } catch (_: Throwable) {
            // No room or no memory left: a second failure must not hide the first one.
        } finally {
            next?.uncaughtException(thread, error)
        }
    }

    companion object {
        /** An endless recursion has a thousand frames, all the same. */
        private const val FRAMES = 40
        private const val CAUSES = 5

        fun file(context: Context) = File(context.noBackupFilesDir, "crash.txt")

        /** Once for the whole process: a turned screen starts the activity again. */
        fun watch(context: Context) {
            val next = Thread.getDefaultUncaughtExceptionHandler()
            if (next !is Crash) Thread.setDefaultUncaughtExceptionHandler(Crash(file(context), next))
        }

        /** With the version: the report may be sent after an update. */
        private fun trace(error: Throwable) =
            generateSequence(error) { it.cause }
                .take(CAUSES)
                .flatMap { listOf(it.javaClass.name) + it.stackTrace.take(FRAMES) }
                .joinToString("\n", "${BuildConfig.VERSION_NAME}\n")
    }
}
