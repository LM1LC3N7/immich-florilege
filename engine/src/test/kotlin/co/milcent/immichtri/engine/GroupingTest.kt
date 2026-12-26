package co.milcent.immichtri.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.random.Random

class GroupingTest {
    private val image = picture(1)

    private fun ids(scenes: List<List<Shot>>) = scenes.map { s -> s.map { it.photo.id }.toSet() }.toSet()

    @Test
    fun `a hand held burst is one scene, another view is not`() {
        val shots =
            listOf(
                shot(photo("a"), image),
                shot(photo("b", 1.0), picture(1, shift = 12)),
                shot(photo("c", 2.0), picture(1, gain = 0.8)),
                shot(photo("d", 3.0), picture(2)),
            )
        assertEquals(setOf(setOf("a", "b", "c"), setOf("d")), ids(Grouping.scenes(shots)))
    }

    @Test
    fun `a slow pan is not chained into one scene`() {
        val shots = (0..6).map { shot(photo("p$it", it.toDouble()), picture(1, shift = it * 60)) }
        val scenes = Grouping.scenes(shots)
        assertTrue(scenes.size > 1)
        assertFalse(scenes.any { s -> s.map { it.photo.id }.containsAll(listOf("p0", "p6")) })
    }

    @Test
    fun `other people, framing, place, text, shape or moment keep both photos`() {
        val moved = picture(1, shift = 25)
        val base = shot(photo("a"), image, listOf(face()))

        fun check(
            expected: Difference,
            other: Shot,
            reference: Shot = base,
        ) = assertEquals(expected, Grouping.difference(reference, other, 0.9))
        check(Difference.PEOPLE, shot(photo("b", 1.0), moved, listOf(face(person = "leo"))))
        check(Difference.FRAMING, shot(photo("b", 1.0), moved, listOf(face(size = 0.12))))
        check(Difference.SHAPE, shot(photo("b", 1.0, 3000, 4000), moved, listOf(face())))
        check(Difference.MOMENT, shot(photo("b", 3600.0), moved, listOf(face())))
        check(
            Difference.PLACE,
            shot(photo("b", 60.0).copy(latitude = 48.86, longitude = 2.35), moved),
            shot(photo("a").copy(latitude = 48.85, longitude = 2.35), image),
        )
        check(
            Difference.TEXT,
            shot(photo("b", 1.0), moved, text = "facture numéro deux total soixante euros garage martin"),
            shot(photo("a"), image, text = "recette gâteau chocolat farine beurre sucre oeufs"),
        )
        assertNull(Grouping.difference(base, shot(photo("b", 1.0), moved, listOf(face())), 0.9))
    }

    @Test
    fun `a missed face on a still frame does not split the scene`() {
        assertNull(Grouping.difference(shot(photo("a"), image, listOf(face())), shot(photo("b", 1.0), image), 0.99))
    }

    @Test
    fun `burst frames are not copies, a messaging version is`() {
        val original = shot(photo("a"), image)
        assertFalse(Grouping.isCopy(original, shot(photo("b", 0.2), image)))
        val received = photo("c", 90_000.0, 1600, 1200).copy(camera = null)
        assertTrue(Grouping.isCopy(original, shot(received, picture(1, 320, 240))))
    }

    /** Thick strokes on a white sheet, laid on a dark table that shows all around. */
    private fun drawing(
        seed: Int,
        shift: Int = 0,
    ): Raster {
        val random = Random(seed)
        val strokes = List(14) { List(4) { random.nextInt(50, 190) } }
        return Raster(
            320,
            240,
            IntArray(320 * 240) { i ->
                val x = i % 320 + shift
                val y = i / 320 + shift
                val table = x !in 30..290 || y !in 25..215
                val ink =
                    strokes.any { (a, b, c, d) ->
                        // Distance to the segment from (a, b) to (c, d), the sheet being wider than tall.
                        val dx = (c - a) * 1.4
                        val dy = (d - b).toDouble()
                        val px = x - a * 1.4 + 10
                        val py = y - b.toDouble()
                        val t = ((px * dx + py * dy) / (dx * dx + dy * dy).coerceAtLeast(1.0)).coerceIn(0.0, 1.0)
                        hypot(px - t * dx, py - t * dy) < 2.5
                    }
                val gray =
                    if (table) {
                        60 + y * 7 % 13
                    } else if (ink) {
                        110
                    } else {
                        235
                    }
                gray or (gray shl 8) or (gray shl 16) or (0xFF shl 24)
            },
        )
    }

    @Test
    fun `two drawings on the same table are not one scene, the same drawing twice is`() {
        val first = shot(photo("a"), drawing(1))
        val again = shot(photo("b", 4.0), drawing(1, shift = 5))
        val other = shot(photo("c", 8.0), drawing(2))
        assertTrue("they do look alike", first.fingerprint.similarity(other.fingerprint) > 0.85)
        assertEquals(setOf(setOf("a", "b"), setOf("c")), ids(Grouping.scenes(listOf(first, again, other))))
        // Received by message, without any camera data: not two copies of one picture either.
        val received = shot(photo("d", 90_000.0, 1600, 1200).copy(camera = null), drawing(2))
        assertFalse(Grouping.isCopy(first, received, 0.99))
    }

    @Test
    fun `an exposure bracket is recognized`() {
        fun frame(
            id: String,
            exposure: Double,
        ) = shot(photo(id).copy(fNumber = 2.0, iso = 100, exposureSeconds = exposure), image)
        assertTrue(Grouping.isBracket(listOf(frame("a", 0.01), frame("b", 0.04), frame("c", 0.0025))))
        assertFalse(Grouping.isBracket(listOf(frame("a", 0.01), frame("b", 0.011), frame("c", 0.009))))
    }

    @Test
    fun `candidates leave out raw twins, stacks and panoramas`() {
        val library =
            listOf(
                photo("a"),
                photo("b", 1.0),
                photo("img1", 100.0),
                photo("img1raw", 100.0).copy(fileName = "img1.dng", mimeType = "image/x-adobe-dng"),
                photo("s", 2.0).copy(isStacked = true),
                photo("p", 2.0).copy(isPanorama = true),
                photo("far", 10_000.0),
            )
        assertEquals(listOf(listOf("a", "b")), Candidates.find(library).map { g -> g.map { it.id } })
    }
}
