package co.milcent.florilege.engine

import kotlin.math.abs
import kotlin.math.sqrt

/** Raw measures of one picture. They only mean something against the other shots of the scene. */
data class Quality(
    /** Detail in the sharpest parts: a blurred background (portrait mode) is not a defect. */
    val sharpness: Double,
    /** 0..1, lowered by burnt highlights, blocked shadows and a very dark or bright picture. */
    val exposure: Double,
    /** The same on a small version: a reduced picture looks sharper than its original, point for point. */
    val coarseSharpness: Double = sharpness,
) {
    /**
     * Not one sharp part in the whole picture: blurred, black or empty. The only measure that means something alone;
     * sharp photos are above 12, and the slightest visible blur of the whole picture is below 4.
     */
    val isBlurred: Boolean get() = coarseSharpness < BLURRED

    companion object {
        private const val BLURRED = 4.0

        /** On a thumbnail, where the slightest visible blur gives less than 13. */
        private const val SHARP_THUMBNAIL = 14.0
        private const val SIDE = 1024
        private const val COARSE_SIDE = 512
        private const val TILES = 8

        fun of(image: Raster): Quality = of(image.gray(SIDE), image.gray(COARSE_SIDE))

        /** Once the pixels are read, with the other measures. */
        internal fun ask(grids: Grids): () -> Quality {
            val gray = grids.gray(SIDE)
            val coarse = grids.gray(COARSE_SIDE)
            return { of(gray(), coarse()) }
        }

        private fun of(
            gray: Gray,
            coarse: Gray,
        ) = Quality(sharpness(gray), exposure(gray), sharpness(coarse))

        /** A thumbnail is enough to tell that a photo is not [isBlurred]; the opposite takes a closer look. */
        fun isSharp(thumbnail: Raster): Boolean = sharpness(thumbnail.gray(COARSE_SIDE)) > SHARP_THUMBNAIL

        /** Mean gradient energy of the sharpest eighth of the tiles. */
        fun sharpness(
            gray: Gray,
            tiles: Int = TILES,
        ): Double {
            val scores = ArrayList<Double>(tiles * tiles)
            for (ty in 0 until tiles) {
                for (tx in 0 until tiles) {
                    val x0 = maxOf(1, tx * gray.width / tiles)
                    val x1 = minOf(gray.width - 1, (tx + 1) * gray.width / tiles)
                    val y0 = maxOf(1, ty * gray.height / tiles)
                    val y1 = minOf(gray.height - 1, (ty + 1) * gray.height / tiles)
                    if (x1 > x0 && y1 > y0) scores += laplacian(gray, x0, y0, x1, y1)
                }
            }
            if (scores.isEmpty()) return 0.0
            scores.sortDescending()
            return scores.take(maxOf(1, scores.size / 8)).average()
        }

        private fun laplacian(
            g: Gray,
            x0: Int,
            y0: Int,
            x1: Int,
            y1: Int,
        ): Double {
            var sum = 0.0
            for (y in y0 until y1) {
                for (x in x0 until x1) {
                    val l = 4 * g[x, y] - g[x - 1, y] - g[x + 1, y] - g[x, y - 1] - g[x, y + 1]
                    sum += l * l
                }
            }
            return sqrt(sum / ((x1 - x0) * (y1 - y0)))
        }

        private fun exposure(gray: Gray): Double {
            val n = gray.values.size.toDouble()
            val burnt = gray.values.count { it >= 250f } / n
            val blocked = gray.values.count { it <= 5f } / n
            val mean = gray.values.average() / 255
            val offCentre = (abs(mean - 0.47) - 0.17).coerceAtLeast(0.0)
            return (1 - 2 * burnt - blocked - 2 * offCentre).coerceIn(0.0, 1.0)
        }
    }
}
