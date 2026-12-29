package co.milcent.florilege.engine

import kotlin.math.abs
import kotlin.math.sqrt

/** Compact description of a picture, kept in memory for the comparisons. */
class Fingerprint private constructor(
    internal val gray: Gray,
    internal val color: FloatArray,
    internal val fine: Gray,
    internal val screen: ByteArray,
) {
    /**
     * Resemblance in -1..1: the best correlation of the luminance over small shifts (a hand held
     * phone moves), lowered when the colors differ. Correlation ignores the exposure.
     */
    fun similarity(other: Fingerprint): Double {
        val (dx, dy) = shift(other)
        return correlation(other, dx, dy) - colorPenalty(other)
    }

    private fun shift(other: Fingerprint): Pair<Int, Int> {
        var best = Double.NEGATIVE_INFINITY
        var shift = 0 to 0
        for (dy in -SHIFT..SHIFT) {
            for (dx in -SHIFT..SHIFT) {
                val value = correlation(other, dx, dy)
                if (value > best) {
                    best = value
                    shift = dx to dy
                }
            }
        }
        return shift
    }

    /**
     * How much of the drawing itself is common, 0..1; null when there is too little to compare. Two sheets
     * on the same table resemble each other as a whole: only piece by piece does another drawing show.
     */
    fun commonDetails(other: Fingerprint): Double? {
        val (dx, dy) = shift(other)
        val one = found(other, dx * SCALE, dy * SCALE) ?: return null
        val two = other.found(this, -dx * SCALE, -dy * SCALE) ?: return null
        return minOf(one, two)
    }

    /**
     * The very same screen, but for a clock or an icon. No shift is allowed: the rest of a table has the same
     * lines at the same places, and only the words differ.
     */
    fun isSameScreen(other: Fingerprint): Boolean {
        val changed =
            screen.indices.count {
                abs((screen[it].toInt() and 0xFF) - (other.screen[it].toInt() and 0xFF)) >
                    SCREEN_STEP
            }
        return changed < SCREEN_CHANGE * screen.size
    }

    /** The share of the tiles that show something and are found again in [other], near the same place. */
    private fun found(
        other: Fingerprint,
        dx: Int,
        dy: Int,
    ): Double? {
        var tiles = 0
        var same = 0
        for (y in 0 until FINE step TILE) {
            for (x in 0 until FINE step TILE) {
                val tile = Tile(fine, x, y)
                if (tile.deviation < TILE_DEVIATION) continue
                val rows = (y + dy - REACH..y + dy + REACH).filter { it in 0..FINE - TILE }
                val columns = (x + dx - REACH..x + dx + REACH).filter { it in 0..FINE - TILE }
                // Out of the other picture: nothing to say.
                if (rows.isEmpty() || columns.isEmpty()) continue
                tiles++
                if (rows.any { v -> columns.any { u -> tile.matches(other.fine, u, v) } }) same++
            }
        }
        return if (tiles < MIN_TILES) null else same.toDouble() / tiles
    }

    /** A small square of the picture, ready to be looked for in another one. */
    private class Tile(
        image: Gray,
        x: Int,
        y: Int,
    ) {
        private val values = DoubleArray(TILE * TILE) { image[x + it % TILE, y + it / TILE].toDouble() }
        val deviation: Double

        init {
            val mean = values.average()
            for (i in values.indices) values[i] -= mean
            deviation = sqrt(values.sumOf { it * it } / values.size)
        }

        fun matches(
            image: Gray,
            x: Int,
            y: Int,
        ): Boolean {
            var sum = 0.0
            var squares = 0.0
            var product = 0.0
            for (i in values.indices) {
                val value = image[x + i % TILE, y + i / TILE]
                sum += value
                squares += value * value
                product += value * values[i]
            }
            val variance = squares / values.size - (sum / values.size) * (sum / values.size)
            if (variance < FLAT) return false
            return product / values.size / (deviation * sqrt(variance)) > TILE_MATCH
        }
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
        private const val COLORS = 4
        private const val SHIFT = 3
        private const val MIN_VARIANCE = 4.0

        private const val SCALE = 4
        private const val FINE = SIZE * SCALE
        private const val TILE = 16

        /** How far a tile may have moved, once the whole picture is aligned: the hand turns and leans. */
        private const val REACH = 6
        private const val TILE_DEVIATION = 6.0
        private const val TILE_MATCH = 0.7
        private const val MIN_TILES = 8
        private const val FLAT = 2.0

        private const val SCREEN = 256
        private const val SCREEN_STEP = 16
        private const val SCREEN_CHANGE = 0.005

        fun of(image: Raster) =
            of(
                image.grayExact(SIZE, SIZE),
                image.colorGrid(COLORS),
                image.grayExact(FINE, FINE),
                image.grayExact(SCREEN, SCREEN),
            )

        /** Once the pixels are read, with the other measures. */
        internal fun ask(grids: Grids): () -> Fingerprint {
            val gray = grids.grayExact(SIZE, SIZE)
            val color = grids.colorGrid(COLORS)
            val fine = grids.grayExact(FINE, FINE)
            val screen = grids.grayExact(SCREEN, SCREEN)
            return { of(gray(), color(), fine(), screen()) }
        }

        private fun of(
            gray: Gray,
            color: FloatArray,
            fine: Gray,
            screen: Gray,
        ) = Fingerprint(gray, color, fine, ByteArray(screen.values.size) { screen.values[it].toInt().toByte() })
    }
}
