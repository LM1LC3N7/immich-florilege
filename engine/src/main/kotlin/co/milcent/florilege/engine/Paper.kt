package co.milcent.florilege.engine

import kotlin.math.abs

/**
 * Tells a page of a document from a photo by its look, for when nobody read its words: on the phone alone, or when
 * Immich does not read texts. A page is pale paper with rows of small dark marks nearly everywhere.
 */
object Paper {
    fun isPage(image: Raster): Boolean = written(image) >= PAGE

    /** The share of the picture, 0..1, that looks written. */
    fun written(image: Raster): Double = written(image.grayExact(SIZE, SIZE), image.colorGrid(CELLS))

    /** Whether it is a page, once the pixels are read, with the other measures. */
    internal fun ask(grids: Grids): () -> Boolean {
        val gray = grids.grayExact(SIZE, SIZE)
        val colors = grids.colorGrid(CELLS)
        return { written(gray(), colors()) >= PAGE }
    }

    private fun written(
        gray: Gray,
        colors: FloatArray,
    ): Double {
        val cells = (0 until CELLS * CELLS).count { isPale(colors, it) && isWritten(gray, it % CELLS, it / CELLS) }
        return cells.toDouble() / (CELLS * CELLS)
    }

    /** Yellow under a lamp, blue in the shade, but never a real color. */
    private fun isPale(
        colors: FloatArray,
        cell: Int,
    ): Boolean {
        val color = colors.slice(cell * 3 until cell * 3 + 3)
        return color.max() > DARK && color.min() > PALE * color.max()
    }

    private fun isWritten(
        gray: Gray,
        cx: Int,
        cy: Int,
    ): Boolean {
        val side = SIZE / CELLS
        val values = FloatArray(side * side) { gray[cx * side + it % side, cy * side + it / side] }
        val sorted = values.sortedArray()
        val paper = sorted[sorted.size * 9 / 10]
        val ink = sorted[sorted.size / 20]
        if (paper < DARK || paper - ink < CONTRAST) return false
        // Paper is plain and ink covers little of it: half of what is there is pale, unlike gravel or grass.
        if (paper - sorted[sorted.size / 2] > PLAIN * (paper - ink)) return false
        val mean = values.average().toFloat()
        val rows = (0 until side).sumOf { y -> turns(FloatArray(side) { values[y * side + it] }, mean) }
        val columns = (0 until side).sumOf { x -> turns(FloatArray(side) { values[it * side + x] }, mean) }
        return maxOf(rows, columns) >= TURNS * side
    }

    /** How many times a line goes from paper to ink or back, small wrinkles left out. */
    private fun turns(
        line: FloatArray,
        mean: Float,
    ): Int {
        var turns = 0
        var side = 0
        for (value in line) {
            if (abs(value - mean) < CONTRAST / 4) continue
            val now = if (value > mean) 1 else -1
            if (side != 0 && now != side) turns++
            side = now
        }
        return turns
    }

    private const val SIZE = 384
    private const val CELLS = 12
    private const val DARK = 90f
    private const val PALE = 0.6f
    private const val CONTRAST = 16f

    /** Measured: text stays below, grass and gravel above. */
    private const val PLAIN = 0.25f
    private const val TURNS = 2.0

    /** Measured: 0.44 at least for 33 pages (letters, forms, books, handwriting), 0.26 at most for 36 other pictures. */
    private const val PAGE = 0.35
}
