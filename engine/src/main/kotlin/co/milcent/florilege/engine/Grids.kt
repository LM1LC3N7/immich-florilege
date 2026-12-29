package co.milcent.florilege.engine

import kotlin.math.max
import kotlin.math.min

/**
 * Several small versions of a whole picture, filled in one reading of its pixels: they are what costs the most. Each one
 * is, to the last bit, what [Raster.grayExact] and [Raster.colorGrid] give, which the thresholds were measured on. That is
 * why the sums are kept in Float and in the same order, and why no grid is made from a finer one.
 */
internal class Grids(
    private val image: Raster,
) {
    private val grays = ArrayList<GraySums>()
    private val colors = ArrayList<ColorSums>()

    /** As [Raster.gray]. What is given back is to be called once everything is asked for and [read]. */
    fun gray(maxSide: Int): () -> Gray = image.fit(maxSide).let { (w, h) -> grayExact(w, h) }

    fun grayExact(
        w: Int,
        h: Int,
    ): () -> Gray = GraySums(Cells(w, image.width), Cells(h, image.height)).also(grays::add)::means

    fun colorGrid(n: Int): () -> FloatArray =
        ColorSums(Cells(n, image.width), Cells(n, image.height)).also(colors::add)::means

    /** Line by line: the gray of a whole picture would take as much memory as the picture. */
    fun read() {
        val width = image.width
        val rgb = image.rgb
        val gray = FloatArray(width)
        val red = IntArray(width + 1)
        val green = IntArray(width + 1)
        val blue = IntArray(width + 1)
        for (y in 0 until image.height) {
            val start = y * width
            for (x in 0 until width) gray[x] = luma(rgb[start + x])
            for (sums in grays) sums.add(y, gray)
            var r = 0
            var g = 0
            var b = 0
            for (x in 0 until width) {
                val p = rgb[start + x]
                r += p shr 16 and 0xFF
                g += p shr 8 and 0xFF
                b += p and 0xFF
                red[x + 1] = r
                green[x + 1] = g
                blue[x + 1] = b
            }
            for (sums in colors) sums.add(y, red, green, blue)
        }
    }

    private class GraySums(
        private val across: Cells,
        private val down: Cells,
    ) {
        private val sums = FloatArray(across.count * down.count)

        fun add(
            y: Int,
            line: FloatArray,
        ) = down.forEachOver(y) { row -> add(line, row * across.count) }

        private fun add(
            line: FloatArray,
            first: Int,
        ) {
            val from = across.from
            val to = across.to
            for (cell in from.indices) {
                var sum = sums[first + cell]
                for (x in from[cell] until to[cell]) sum += line[x]
                sums[first + cell] = sum
            }
        }

        fun means(): Gray {
            for (i in sums.indices) sums[i] /= across.size(i % across.count) * down.size(i / across.count)
            return Gray(across.count, down.count, sums)
        }
    }

    /** Whole numbers: the sums since the start of the line give those of any cell. */
    private class ColorSums(
        private val across: Cells,
        private val down: Cells,
    ) {
        private val sums = LongArray(across.count * down.count * 3)

        fun add(
            y: Int,
            red: IntArray,
            green: IntArray,
            blue: IntArray,
        ) = down.forEachOver(y) { row ->
            for (cell in 0 until across.count) {
                val i = (row * across.count + cell) * 3
                val from = across.from[cell]
                val to = across.to[cell]
                sums[i] += (red[to] - red[from]).toLong()
                sums[i + 1] += (green[to] - green[from]).toLong()
                sums[i + 2] += (blue[to] - blue[from]).toLong()
            }
        }

        fun means(): FloatArray =
            FloatArray(sums.size) { i ->
                val cell = i / 3
                sums[i] / (across.size(cell % across.count) * down.size(cell / across.count)).toFloat()
            }
    }
}

/** How [length] pixels are shared between [count] cells; they overlap when there are more cells than pixels. */
internal class Cells(
    val count: Int,
    length: Int,
) {
    val from = IntArray(count) { (it.toLong() * length / count).toInt() }
    val to = IntArray(count) { min(length, max(from[it] + 1, ((it + 1).toLong() * length / count).toInt())) }

    /** Before this one, the cells are over: the pixels come in order. */
    private var next = 0

    fun size(cell: Int) = to[cell] - from[cell]

    inline fun forEachOver(
        pixel: Int,
        action: (Int) -> Unit,
    ) {
        while (next < count && to[next] <= pixel) next++
        var cell = next
        while (cell < count && from[cell] <= pixel) action(cell++)
    }
}
