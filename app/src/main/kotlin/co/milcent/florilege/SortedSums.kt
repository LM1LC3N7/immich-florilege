package co.milcent.florilege

import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * What was sorted without Immich, by SHA-1 of the file: the day the phone is linked to Immich, the same photos are known
 * there, and are not sorted again. One line for each, the last one wins.
 */
class SortedSums(
    private val file: File,
) {
    private val known = HashMap<String, Boolean>()

    init {
        try {
            if (file.exists()) file.forEachLine(action = ::read)
        } catch (_: IOException) {
            // Only work done again.
        }
    }

    val isEmpty: Boolean @Synchronized get() = known.isEmpty()

    /** True when it was kept, false when it was put aside, null when it was not sorted. */
    @Synchronized
    fun isKept(sum: String): Boolean? = known[sum]

    @Throws(IOException::class)
    fun add(
        sums: Collection<String>,
        isKept: Boolean,
    ) = write(sums, if (isKept) KEPT else ASIDE)

    @Throws(IOException::class)
    fun forget(sums: Collection<String>) = write(sums, FORGOTTEN)

    @Synchronized
    fun clear() {
        known.clear()
        file.delete()
    }

    @Synchronized
    private fun write(
        sums: Collection<String>,
        sign: Char,
    ) {
        if (sums.isEmpty()) return
        val lines = sums.map { "$sign$it" }
        FileOutputStream(file, true).use {
            // Alone on its line even after one that was cut in the middle.
            it.write(lines.joinToString("\n", "\n", "\n").encodeToByteArray())
            it.fd.sync()
        }
        lines.forEach(::read)
    }

    private fun read(line: String) {
        if (line.length != LENGTH) return
        val sum = line.drop(1)
        when (line[0]) {
            KEPT -> known[sum] = true
            ASIDE -> known[sum] = false
            FORGOTTEN -> known -= sum
        }
    }

    private companion object {
        const val KEPT = '+'
        const val ASIDE = '-'
        const val FORGOTTEN = '?'

        /** The sign, and 20 bytes in base 64. */
        const val LENGTH = 29
    }
}
