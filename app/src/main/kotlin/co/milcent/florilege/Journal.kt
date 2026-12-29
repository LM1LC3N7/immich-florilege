package co.milcent.florilege

import android.util.Log
import co.milcent.florilege.immich.ImmichException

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

    /** In the log of Android too. */
    internal fun note(line: String) {
        Log.i(TAG, line)
        add(line)
    }

    /** Types and status codes only: messages may hold the address of the home server. */
    internal fun log(
        what: String,
        cause: Throwable?,
    ) {
        val line = what + cause?.let { ": " + describe(it) }.orEmpty()
        Log.w(TAG, line)
        add(line)
    }

    private fun describe(error: Throwable): String {
        val status = (error as? ImmichException)?.status?.let { " $it" }.orEmpty()
        val causes = listOfNotNull(error.cause) + error.suppressed
        val inside =
            if (causes.isEmpty()) "" else causes.joinToString(prefix = " (", postfix = ")") { describe(it) }
        return error.javaClass.simpleName + status + inside
    }

    private companion object {
        const val MAX_LINES = 150
        const val TAG = "Florilege"
    }
}
