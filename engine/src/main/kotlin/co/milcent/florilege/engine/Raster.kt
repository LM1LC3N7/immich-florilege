package co.milcent.florilege.engine

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A decoded picture, upright, as packed RGB: the same on Android and on the JVM. */
class Raster(
    val width: Int,
    val height: Int,
    val rgb: IntArray,
) {
    init {
        require(width > 0 && height > 0 && rgb.size == width * height) { "Bad raster $width x $height" }
    }

    fun luma(
        x: Int,
        y: Int,
    ): Float = luma(rgb[y * width + x])

    /** Luminance of a region, averaged down (never up) so that its long side is at most [maxSide]. */
    fun gray(
        maxSide: Int,
        left: Int = 0,
        top: Int = 0,
        right: Int = width,
        bottom: Int = height,
    ): Gray {
        val (w, h) = fit(maxSide, right - left, bottom - top)
        return grayExact(w, h, left, top, right, bottom)
    }

    /** The size of [gray]. */
    internal fun fit(
        maxSide: Int,
        width: Int = this.width,
        height: Int = this.height,
    ): Pair<Int, Int> {
        val scale = min(1.0, maxSide.toDouble() / max(width, height))
        return max(1, (width * scale).roundToInt()) to max(1, (height * scale).roundToInt())
    }

    /** Luminance averaged into exactly [w] x [h] cells. */
    fun grayExact(
        w: Int,
        h: Int,
        left: Int = 0,
        top: Int = 0,
        right: Int = width,
        bottom: Int = height,
    ): Gray {
        val out = FloatArray(w * h)
        forEachCell(w, h, left, top, right, bottom) { cell, x0, y0, x1, y1 ->
            var sum = 0f
            for (y in y0 until y1) for (x in x0 until x1) sum += luma(x, y)
            out[cell] = sum / ((x1 - x0) * (y1 - y0))
        }
        return Gray(w, h, out)
    }

    /** Mean color of a [n] x [n] grid, as r, g, b triplets in 0..255. */
    fun colorGrid(n: Int): FloatArray {
        val out = FloatArray(n * n * 3)
        forEachCell(n, n, 0, 0, width, height) { cell, x0, y0, x1, y1 ->
            var r = 0L
            var g = 0L
            var b = 0L
            for (y in y0 until y1) {
                for (x in x0 until x1) {
                    val p = rgb[y * width + x]
                    r += p shr 16 and 0xFF
                    g += p shr 8 and 0xFF
                    b += p and 0xFF
                }
            }
            val count = ((x1 - x0) * (y1 - y0)).toFloat()
            out[cell * 3] = r / count
            out[cell * 3 + 1] = g / count
            out[cell * 3 + 2] = b / count
        }
        return out
    }

    private inline fun forEachCell(
        w: Int,
        h: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        action: (cell: Int, x0: Int, y0: Int, x1: Int, y1: Int) -> Unit,
    ) {
        for (cy in 0 until h) {
            val y0 = top + (cy.toLong() * (bottom - top) / h).toInt()
            val y1 = max(y0 + 1, top + ((cy + 1).toLong() * (bottom - top) / h).toInt())
            for (cx in 0 until w) {
                val x0 = left + (cx.toLong() * (right - left) / w).toInt()
                val x1 = max(x0 + 1, left + ((cx + 1).toLong() * (right - left) / w).toInt())
                action(cy * w + cx, x0, y0, min(x1, width), min(y1, height))
            }
        }
    }
}

internal fun luma(p: Int): Float = 0.299f * (p shr 16 and 0xFF) + 0.587f * (p shr 8 and 0xFF) + 0.114f * (p and 0xFF)

class Gray(
    val width: Int,
    val height: Int,
    val values: FloatArray,
) {
    operator fun get(
        x: Int,
        y: Int,
    ): Float = values[y * width + x]
}
