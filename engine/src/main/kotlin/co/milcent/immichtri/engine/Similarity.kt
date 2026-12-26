package co.milcent.immichtri.engine

import kotlin.math.abs
import kotlin.math.sqrt

/** Compact description of a picture, kept in memory for the comparisons. */
class Fingerprint private constructor(
    private val gray: Gray,
    private val color: FloatArray,
) {
    /**
     * Resemblance in -1..1: the best correlation of the luminance over small shifts (a hand held
     * phone moves), lowered when the colors differ. Correlation ignores the exposure.
     */
    fun similarity(other: Fingerprint): Double {
        var best = -1.0
        for (dy in -SHIFT..SHIFT) for (dx in -SHIFT..SHIFT) best = maxOf(best, correlation(other, dx, dy))
        return best - colorPenalty(other)
    }

    private fun correlation(
        other: Fingerprint,
        dx: Int,
        dy: Int,
    ): Double {
        var n = 0
        var sa = 0.0
        var sb = 0.0
        var saa = 0.0
        var sbb = 0.0
        var sab = 0.0
        for (y in maxOf(0, -dy) until minOf(SIZE, SIZE - dy)) {
            for (x in maxOf(0, -dx) until minOf(SIZE, SIZE - dx)) {
                val a = gray[x, y].toDouble()
                val b = other.gray[x + dx, y + dy].toDouble()
                n++
                sa += a
                sb += b
                saa += a * a
                sbb += b * b
                sab += a * b
            }
        }
        val va = saa - sa * sa / n
        val vb = sbb - sb * sb / n
        // Two plain walls or night skies: nothing to correlate, so no claim that they look alike.
        if (va < n * MIN_VARIANCE || vb < n * MIN_VARIANCE) return 0.0
        return (sab - sa * sb / n) / sqrt(va * vb)
    }

    private fun colorPenalty(other: Fingerprint): Double {
        var sum = 0.0
        for (i in color.indices step 3) {
            // Red and blue against green: the hue without the brightness.
            val rg = (color[i] - color[i + 1]) - (other.color[i] - other.color[i + 1])
            val bg = (color[i + 2] - color[i + 1]) - (other.color[i + 2] - other.color[i + 1])
            sum += abs(rg) + abs(bg)
        }
        return sum / (color.size / 3) / 255.0
    }

    companion object {
        private const val SIZE = 32
        private const val SHIFT = 3
        private const val MIN_VARIANCE = 4.0

        fun of(image: Raster) = Fingerprint(image.grayExact(SIZE, SIZE), image.colorGrid(4))
    }
}
