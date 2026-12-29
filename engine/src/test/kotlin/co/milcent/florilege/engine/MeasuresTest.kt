package co.milcent.florilege.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/** One reading of the picture must give, to the last bit, what a reading for each grid gave: thresholds were measured on it. */
class MeasuresTest {
    /** As it was computed when every threshold was measured. Never to be changed with the real one. */
    private class Before(
        val image: Raster,
    ) {
        fun gray(maxSide: Int): Gray {
            val scale = min(1.0, maxSide.toDouble() / max(image.width, image.height))
            return grayExact(
                max(1, (image.width * scale).roundToInt()),
                max(1, (image.height * scale).roundToInt()),
            )
        }

        fun grayExact(
            w: Int,
            h: Int,
        ): Gray {
            val out = FloatArray(w * h)
            cells(w, h) { cell, xs, ys ->
                var sum = 0f
                for (y in ys) {
                    for (x in xs) {
                        val p = image.rgb[y * image.width + x]
                        sum += 0.299f * (p shr 16 and 0xFF) + 0.587f * (p shr 8 and 0xFF) + 0.114f * (p and 0xFF)
                    }
                }
                out[cell] = sum / (xs.count() * ys.count())
            }
            return Gray(w, h, out)
        }

        fun colorGrid(n: Int): FloatArray {
            val out = FloatArray(n * n * 3)
            cells(n, n) { cell, xs, ys ->
                val sums = LongArray(3)
                for (y in ys) {
                    for (x in xs) {
                        val p = image.rgb[y * image.width + x]
                        for (c in 0..2) sums[c] += (p shr (16 - 8 * c) and 0xFF).toLong()
                    }
                }
                for (c in 0..2) out[cell * 3 + c] = sums[c] / (xs.count() * ys.count()).toFloat()
            }
            return out
        }

        private fun cells(
            w: Int,
            h: Int,
            action: (Int, IntRange, IntRange) -> Unit,
        ) {
            for (cy in 0 until h) {
                for (cx in 0 until w) action(cy * w + cx, pixels(cx, w, image.width), pixels(cy, h, image.height))
            }
        }

        private fun pixels(
            cell: Int,
            count: Int,
            length: Int,
        ): IntRange {
            val from = (cell.toLong() * length / count).toInt()
            return from until min(length, max(from + 1, ((cell + 1).toLong() * length / count).toInt()))
        }
    }

    /** Any color, so that the order of the sums shows in the last bits. */
    private fun noise(
        width: Int,
        height: Int,
    ): Raster {
        val random = Random(width * 31 + height)
        return Raster(width, height, IntArray(width * height) { random.nextInt() })
    }

    private val images =
        listOf(1 to 1, 7 to 5, 250 to 188, 1920 to 1440, 1440 to 1920, 1080 to 9000, 1441 to 1083)
            .map { (width, height) -> "$width x $height" to { noise(width, height) } } +
            listOf("picture" to { picture(3) }, "seaside" to { seaside(4.0) })

    /** The bits: 0 and -0, or two results that are not numbers, are not taken for one another. */
    private fun bits(values: FloatArray) = IntArray(values.size) { values[it].toRawBits() }

    @Test
    fun `each grid is the same to the last bit`() {
        for ((name, make) in images) {
            val image = make()
            val before = Before(image)
            val grids = Grids(image)
            val exact = listOf(32, 128, 256, 384).associateWith { grids.grayExact(it, it) }
            val fitted = listOf(1024, 512, 256).associateWith { grids.gray(it) }
            val colors = listOf(4, 12, 32).associateWith { grids.colorGrid(it) }
            grids.read()

            fun same(
                what: String,
                old: Gray,
                vararg new: Gray,
            ) = new.forEach {
                assertEquals("$name, $what", old.width to old.height, it.width to it.height)
                assertArrayEquals("$name, $what", bits(old.values), bits(it.values))
            }
            for ((n, gray) in exact) same("exactly $n", before.grayExact(n, n), gray(), image.grayExact(n, n))
            for ((n, gray) in fitted) same("at most $n", before.gray(n), gray(), image.gray(n))
            for ((n, color) in colors) {
                val old = bits(before.colorGrid(n))
                assertArrayEquals("$name, $n colors", old, bits(color()))
                assertArrayEquals("$name, $n colors", old, bits(image.colorGrid(n)))
            }
        }
    }

    @Test
    fun `measured together or one by one, it is the same`() {
        for ((name, make) in images) {
            val image = make()
            val all = Measures.of(image)
            assertEquals(name, Quality.of(image), all.quality)
            assertEquals(name, Composition.of(image), all.composition)
            assertEquals(name, Paper.isPage(image), all.isPaper)
            val alone = Fingerprint.of(image)
            assertArrayEquals(name, bits(alone.gray.values), bits(all.fingerprint.gray.values))
            assertArrayEquals(name, bits(alone.color), bits(all.fingerprint.color))
            assertArrayEquals(name, bits(alone.fine.values), bits(all.fingerprint.fine.values))
            assertArrayEquals(name, alone.screen, all.fingerprint.screen)
        }
    }
}
