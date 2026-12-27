package co.milcent.florilege

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Photos dealt with once and for all. The library grows for years: eight bytes for each photo, added at the end of the
 * file, where a list of identifiers written again each time would take megabytes.
 */
class PhotoLog(
    private val file: File,
) {
    private val known = HashSet<Long>()

    /** Not written yet. */
    private val fresh = ArrayList<Long>()

    init {
        try {
            if (file.exists()) {
                // The last one may have been cut in the middle.
                val bytes = file.readBytes().let { it.copyOf(it.size - it.size % Long.SIZE_BYTES) }
                DataInputStream(bytes.inputStream()).use { input ->
                    repeat(bytes.size / Long.SIZE_BYTES) { known += input.readLong() }
                }
                if (bytes.size.toLong() != file.length()) file.writeBytes(bytes)
            }
        } catch (_: IOException) {
            // Only work done again.
        }
    }

    val size: Int @Synchronized get() = known.size

    @Synchronized
    operator fun contains(id: String): Boolean = hash(id) in known

    /** In memory only, until [flush]. */
    @Synchronized
    fun add(ids: Collection<String>) {
        ids.forEach { id -> hash(id).let { if (known.add(it)) fresh += it } }
    }

    @Synchronized
    @Throws(IOException::class)
    fun flush() {
        if (fresh.isEmpty()) return
        val bytes = ByteArrayOutputStream(fresh.size * Long.SIZE_BYTES)
        DataOutputStream(bytes).use { out -> fresh.forEach(out::writeLong) }
        FileOutputStream(file, true).use {
            it.write(bytes.toByteArray())
            it.fd.sync()
        }
        fresh.clear()
    }

    @Synchronized
    fun clear() {
        known.clear()
        fresh.clear()
        file.delete()
    }

    private companion object {
        /** FNV-1a: among a million photos, two with the same value would be a chance in thirty million. */
        fun hash(id: String): Long =
            id.fold(-0x340d631b7bdddcdbL) { hash, c ->
                (hash xor c.code.toLong()) *
                    0x100000001b3L
            }
    }
}
