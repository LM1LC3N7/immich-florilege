package co.milcent.florilege.engine

import kotlin.math.max
import kotlin.math.sqrt

/**
 * The tiny blurred preview (about 25 bytes) that Immich sends with every photo.
 *
 * Its frequencies are compared directly, which finds look-alikes in the whole library without
 * downloading a single picture. It only selects candidates: the pixels always decide afterwards.
 */
class ThumbHash private constructor(
    private val shape: Int,
    private val coefficients: FloatArray,
) {
    /** Average brightness, 0..1, and average color, -1..1: cheap keys to compare neighbours only. */
    val brightness: Float get() = coefficients[0]
    val tint: Float get() = coefficients[1]
    val warmth: Float get() = coefficients[2]

    /** Pictures of different shapes are never compared. */
    fun distance(other: ThumbHash): Double {
        if (shape != other.shape || coefficients.size != other.coefficients.size) return Double.MAX_VALUE
        var sum = 0.0
        for (i in coefficients.indices) {
            val d = (coefficients[i] - other.coefficients[i]).toDouble()
            sum += d * d
        }
        return sqrt(sum)
    }

    /** Like [distance] at most [limit], but gives up as soon as it is more. */
    fun isWithin(
        limit: Double,
        other: ThumbHash,
    ): Boolean {
        if (shape != other.shape || coefficients.size != other.coefficients.size) return false
        var sum = 0.0
        for (i in coefficients.indices) {
            val d = (coefficients[i] - other.coefficients[i]).toDouble()
            sum += d * d
            if (sum > limit * limit) return false
        }
        return true
    }

    companion object {
        /** Layout of https://github.com/evanw/thumbhash; null when the bytes are not a thumbhash. */
        fun parse(bytes: ByteArray): ThumbHash? {
            if (bytes.size < 5) return null

            fun u(i: Int) = bytes[i].toInt() and 0xFF
            val h24 = u(0) or (u(1) shl 8) or (u(2) shl 16)
            val h16 = u(3) or (u(4) shl 8)
            val hasAlpha = h24 shr 23 != 0
            val landscape = h16 shr 15 != 0
            val long = if (hasAlpha) 5 else 7
            val lx = max(3, if (landscape) long else h16 and 7)
            val ly = max(3, if (landscape) h16 and 7 else long)
            val out = ArrayList<Float>()
            out += (h24 and 63) / 63f
            out += (h24 shr 6 and 63) / 31.5f - 1f
            out += (h24 shr 12 and 63) / 31.5f - 1f
            val first = if (hasAlpha) 6 else 5
            var index = 0

            fun channel(
                nx: Int,
                ny: Int,
                scale: Float,
            ): Boolean {
                for (cy in 0 until ny) {
                    var cx = if (cy == 0) 1 else 0
                    while (cx * ny < nx * (ny - cy)) {
                        val at = first + (index shr 1)
                        if (at >= bytes.size) return false
                        out += ((u(at) shr ((index and 1) shl 2) and 15) / 7.5f - 1f) * scale
                        index++
                        cx++
                    }
                }
                return true
            }
            val complete =
                channel(lx, ly, (h24 shr 18 and 31) / 31f) &&
                    channel(3, 3, (h16 shr 3 and 63) / 63f) &&
                    channel(3, 3, (h16 shr 9 and 63) / 63f)
            val shape = lx * 16 + ly + if (landscape) 256 else 0
            return if (complete) ThumbHash(shape, out.toFloatArray()) else null
        }
    }
}
