package co.milcent.florilege.engine

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * How the picture is framed, from its pixels alone. Each measure is null when nothing in the picture gives
 * it clearly, and it only means something against the other shots of the scene.
 */
data class Composition(
    /** Angle of the longest nearly horizontal line, in degrees: the horizon, a table, a wall. */
    val tilt: Double? = null,
    val subject: Subject? = null,
    /** 0..1: the weight is in the middle, and little is cut by the edges. */
    val balance: Double = 1.0,
) {
    /** The one thing that stands out by its color. */
    data class Subject(
        /** Share of the picture. */
        val area: Double,
        val red: Double,
        val green: Double,
        val blue: Double,
        /** 1 when it has room all around, lower when it touches the edge, 0 when the edge cuts it widely. */
        val room: Double,
    ) {
        /** Close enough in color and size to be the same thing in another shot. */
        fun isSameAs(other: Subject): Boolean {
            val color = hypot(hypot(red - other.red, green - other.green), blue - other.blue)
            return color < 45 && max(area, other.area) < 2.5 * min(area, other.area)
        }
    }

    companion object {
        private const val SIDE = 256
        private const val MAX_TILT = 12.0
        private const val STEP = 0.5
        private const val GRID = 32

        fun of(image: Raster): Composition = of(image.gray(SIDE), image.colorGrid(GRID))

        /** Once the pixels are read, with the other measures. */
        internal fun ask(grids: Grids): () -> Composition {
            val gray = grids.gray(SIDE)
            val colors = grids.colorGrid(GRID)
            return { of(gray(), colors()) }
        }

        private fun of(
            gray: Gray,
            colors: FloatArray,
        ) = Composition(tilt(gray), subject(colors), balance(gray))

        /**
         * Where the details are. All on one side, the picture leans; many along the edges, something is cut there
         * and draws the eye out of the picture.
         */
        internal fun balance(gray: Gray): Double {
            val w = gray.width
            val h = gray.height
            val border = minOf(w, h) / 16
            if (border < 1) return 1.0
            var all = 0.0
            var aside = 0.0
            var edge = 0.0
            var edgeCells = 0
            for (y in 0 until h - 1) {
                for (x in 0 until w - 1) {
                    // Limited, so that one strong contrast does not count for a whole face.
                    val detail =
                        min(40f, abs(gray[x + 1, y] - gray[x, y]) + abs(gray[x, y + 1] - gray[x, y])).toDouble()
                    all += detail
                    aside += detail * (x + 0.5 - w / 2.0) / w
                    if (x < border || y < border || x >= w - 1 - border || y >= h - 1 - border) {
                        edge += detail
                        edgeCells++
                    }
                }
            }
            if (all < (w - 1) * (h - 1)) return 1.0
            val density = edge / edgeCells / (all / ((w - 1) * (h - 1)))
            // Even details everywhere give 1: neither good nor bad.
            val quiet = (1.6 - density).coerceIn(0.0, 1.0)
            val centered = 1 - (abs(aside / all) / 0.2).coerceIn(0.0, 1.0)
            return (quiet + centered) / 2
        }

        /** Hough transform kept to the nearly horizontal lines; null unless one crosses a third of the picture. */
        internal fun tilt(gray: Gray): Double? {
            val w = gray.width
            val h = gray.height
            if (w < 32 || h < 32) return null
            val dx = FloatArray(w * h)
            val dy = FloatArray(w * h)
            var sum = 0.0
            for (y in 1 until h - 1) {
                for (x in 1 until w - 1) {
                    val i = y * w + x
                    dx[i] = slope(gray, x + 1, y, 0, 1) - slope(gray, x - 1, y, 0, 1)
                    dy[i] = slope(gray, x, y + 1, 1, 0) - slope(gray, x, y - 1, 1, 0)
                    sum += hypot(dx[i], dy[i])
                }
            }
            val strong = max(24.0, sum / (w * h))
            val angles = (2 * MAX_TILT / STEP).roundToInt() + 1
            val reach = hypot(w.toDouble(), h.toDouble()).toInt() + 2
            val votes = Array(angles) { IntArray(2 * reach) }
            for (y in 2 until h - 2) {
                for (x in 1 until w - 1) {
                    val i = y * w + x
                    val rise = abs(dy[i])
                    // One point for each edge, however thick.
                    if (rise < strong || rise < abs(dy[i - w]) || rise <= abs(dy[i + w])) continue
                    val own = Math.toDegrees(atan2(-dx[i] * (if (dy[i] < 0) -1 else 1), rise).toDouble())
                    for (a in 0 until angles) {
                        val angle = -MAX_TILT + a * STEP
                        // The edge itself must run along the line: texture does not add up to a horizon.
                        if (abs(own - angle) > 4) continue
                        val t = Math.toRadians(angle)
                        votes[a][(y * cos(t) - x * sin(t)).roundToInt() + reach]++
                    }
                }
            }
            var longest = 0
            var tilt = 0.0
            for (a in 0 until angles) {
                for (r in 1 until 2 * reach - 1) {
                    val length = votes[a][r - 1] + votes[a][r] + votes[a][r + 1]
                    val angle = -MAX_TILT + a * STEP
                    if (length > longest || (length == longest && abs(angle) < abs(tilt))) {
                        longest = length
                        tilt = angle
                    }
                }
            }
            // At the limit, the real line may be steeper: a slope, not a horizon.
            return tilt.takeIf { longest >= w / 3 && abs(it) < MAX_TILT }
        }

        /** Half of a Sobel filter: three neighbours, the middle one twice. */
        private fun slope(
            gray: Gray,
            x: Int,
            y: Int,
            alongX: Int,
            alongY: Int,
        ) = gray[x - alongX, y - alongY] + 2 * gray[x, y] + gray[x + alongX, y + alongY]

        /**
         * The largest patch of cells far from the mean color (frequency-tuned saliency). A patch too small,
         * too large or running along several edges is a sky or a wall, not a subject.
         */
        internal fun subject(grid: FloatArray): Subject? {
            val n = GRID
            val mean = DoubleArray(3) { c -> (0 until n * n).sumOf { grid[it * 3 + c].toDouble() } / (n * n) }
            val far =
                DoubleArray(n * n) { i ->
                    sqrt((0..2).sumOf { c -> (grid[i * 3 + c] - mean[c]).let { it * it } })
                }
            val limit = max(30.0, 2 * far.average())
            val seen = BooleanArray(n * n) { far[it] < limit }
            var patch = emptyList<Int>()
            for (start in seen.indices) {
                if (seen[start]) continue
                val cells = mutableListOf(start)
                seen[start] = true
                var next = 0
                while (next < cells.size) {
                    val cell = cells[next++]
                    for (near in neighbours(cell)) {
                        if (!seen[near]) {
                            seen[near] = true
                            cells += near
                        }
                    }
                }
                if (cells.size > patch.size) patch = cells
            }
            val area = patch.size.toDouble() / (n * n)
            if (area !in 0.02..0.35) return null
            val edges =
                listOf(
                    patch.count { it % n == 0 },
                    patch.count { it % n == n - 1 },
                    patch.count { it < n },
                    patch.count { it >= n * (n - 1) },
                )
            if (edges.count { it > 0 } > 2 || edges.max() > n / 2) return null
            return Subject(
                area = area,
                red = patch.sumOf { grid[it * 3].toDouble() } / patch.size,
                green = patch.sumOf { grid[it * 3 + 1].toDouble() } / patch.size,
                blue = patch.sumOf { grid[it * 3 + 2].toDouble() } / patch.size,
                room = (1 - edges.sum() / sqrt(patch.size.toDouble())).coerceIn(0.0, 1.0),
            )
        }

        private fun neighbours(cell: Int): List<Int> {
            val x = cell % GRID
            return buildList(4) {
                if (x > 0) add(cell - 1)
                if (x < GRID - 1) add(cell + 1)
                if (cell >= GRID) add(cell - GRID)
                if (cell < GRID * (GRID - 1)) add(cell + GRID)
            }
        }
    }
}

/**
 * 1 for faces with a natural place in the picture, lower when they are pushed to a side, low or against the top, or
 * when they look out of the picture. [turn] is the one of all of them: people who face each other look nowhere.
 */
internal fun placement(
    faces: List<FaceBox>,
    turn: Double = 0.0,
): Double {
    val left = faces.minOf { it.left }
    val right = faces.maxOf { it.right }
    val top = faces.minOf { it.top }
    val bottom = faces.maxOf { it.bottom }
    // A close-up fills the picture: there is no place to choose.
    if (bottom - top > 0.5 || right - left > 0.7) return 1.0
    val low = ((top + bottom) / 2 - 0.5) / 0.35
    val high = (0.06 - top) / 0.06
    // Centered or on a third are both fine.
    val aside = (abs((left + right) / 2 - 0.5) - 0.18) / 0.25
    return 1 - maxOf(low, high, aside, cramped(left, 1 - right, turn)).coerceIn(0.0, 1.0)
}

/** More room behind the head than in front of the eyes; only once the head is clearly turned. */
private fun cramped(
    left: Double,
    right: Double,
    turn: Double,
): Double {
    val lack = if (turn > 0) left - right else right - left
    return ((lack - 0.1) / 0.5).coerceIn(0.0, 1.0) * ((abs(turn) - 0.2) / 0.3).coerceIn(0.0, 1.0)
}
