package co.milcent.florilege.immich

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

/**
 * A video read piece by piece, as the player asks for it: nothing is written on the phone. Read here and not by the player,
 * which would follow a redirect with the key.
 */
class Film(
    private val api: ImmichApi,
    private val id: String,
) {
    private class Piece(
        val from: Long,
        val bytes: ByteArray,
    )

    /** The picture and the sound are apart in some files: more than one place at a time. */
    private val pieces = ArrayDeque<Piece>()
    private var length = -1L

    @Volatile
    private var isClosed = false

    @Volatile
    private var current: HttpURLConnection? = null

    /** What is being read stops at once: the player waits for it before it leaves. */
    fun close() {
        isClosed = true
        current?.disconnect()
    }

    @get:Synchronized
    val size: Long
        @Throws(IOException::class)
        get() {
            if (length < 0) load(0)
            return length
        }

    /** How many bytes were written in [buffer], which may be fewer than asked for; -1 at the end. */
    @Synchronized
    @Throws(IOException::class)
    fun read(
        at: Long,
        buffer: ByteArray,
        offset: Int,
        count: Int,
    ): Int {
        if (count == 0) return 0
        if (at < 0 || at >= size) return -1
        val from = at - at % PIECE
        val piece = pieces.firstOrNull { it.from == from } ?: load(from)
        val start = (at - from).toInt()
        val taken = minOf(count, piece.bytes.size - start)
        if (taken <= 0) return -1
        piece.bytes.copyInto(buffer, offset, start, start + taken)
        return taken
    }

    /** Once more when the network was cut: moving to another room does not stop the video. */
    private fun load(from: Long): Piece =
        try {
            ask(from)
        } catch (e: ImmichException) {
            throw e
        } catch (e: IOException) {
            if (isClosed) throw e
            ask(from)
        }

    private fun ask(from: Long): Piece {
        val connection =
            URI(
                "${api.origin}/api/assets/$id/video/playback",
            ).toURL().openConnection() as HttpURLConnection
        try {
            current = connection
            if (isClosed) throw IOException("Closed")
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("Range", "bytes=$from-${from + PIECE - 1}")
            api.credential?.let { connection.setRequestProperty(it.header, it.value) }
            val status = connection.responseCode
            if (status !in 200..299) throw ImmichException(status)
            // Something on the way that gives the whole file each time: hours of it would not fit in the memory.
            val total = connection.getHeaderField("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
            if (status != PARTIAL || total == null || connection.contentLengthLong > PIECE) {
                throw ImmichException(status)
            }
            val bytes = connection.inputStream.use { it.readBytes() }
            length = total
            val piece = Piece(from, bytes)
            pieces.addLast(piece)
            if (pieces.size > KEPT) pieces.removeFirst()
            return piece
        } catch (e: IOException) {
            connection.disconnect()
            throw e
        } finally {
            current = null
        }
    }

    private companion object {
        const val PIECE = 1024 * 1024
        const val KEPT = 6
        const val PARTIAL = 206
    }
}
