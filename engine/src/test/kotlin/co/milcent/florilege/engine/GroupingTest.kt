package co.milcent.florilege.engine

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
    fun `new colors on another day are the same picture, if the server says so too`() {
        fun later(
            image: Raster,
            group: String? = "g",
        ) = shot(photo("b", 90_000.0).copy(serverGroup = group), image)
        val base = shot(photo("a").copy(serverGroup = "g"), image)
        val brighter = picture(1, gain = 1.15)
        assertNull(Grouping.difference(base, later(brighter)))
        assertEquals(1, Grouping.scenes(listOf(base, later(brighter))).size)
        assertEquals("our word alone", Difference.MOMENT, Grouping.difference(base, later(brighter, null)))
        assertEquals("its word alone", Difference.MOMENT, Grouping.difference(base, later(picture(2))))
        // Somebody moved in the lower left corner.
        val other = picture(3)
        val moved =
            Raster(
                640,
                480,
                IntArray(640 * 480) {
                    if (it % 640 < 260 &&
                        it / 640 > 260
                    ) {
                        other.rgb[it]
                    } else {
                        image.rgb[it]
                    }
                },
            )
        assertEquals("taken again", Difference.MOMENT, Grouping.difference(base, later(moved)))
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

    private fun table(
        id: String,
        seconds: Double,
        people: List<String?>,
        shift: Int = 0,
    ) = shot(
        photo(id, seconds),
        picture(1, shift = shift),
        people.mapIndexed { n, person -> face(0.12, person, 0.02 + 0.16 * n) },
    )

    @Test
    fun `around a table, a head turned away or without a name does not split the scene`() {
        val all = listOf("anna", "leo", "zoe", "max", "eva")
        val shots =
            listOf(
                table("a", 0.0, all),
                table("b", 20.0, all - "zoe", 20),
                table("c", 45.0, listOf("anna", null, "zoe", "max", "eva"), 35),
                table("d", 90.0, all, 50),
            )
        assertEquals(setOf(setOf("a", "b", "c", "d")), ids(Grouping.scenes(shots)))
        // Who joins two others, or takes the place of somebody, is worth a photo.
        val two = table("e", 0.0, listOf("anna", "leo"))
        assertEquals(Difference.PEOPLE, Grouping.difference(two, table("f", 9.0, listOf("anna", "leo", "zoe")), 0.9))
        assertEquals(Difference.PEOPLE, Grouping.difference(two, table("f", 9.0, listOf("anna", "zoe")), 0.95))
    }

    @Test
    fun `one weak pair does not cut a scene, unless it shows something else`() {
        // Each step is close to the next one; the ends are a little below the limit.
        val shots =
            (0..3).map {
                shot(
                    photo("p$it", it * 4.0),
                    picture(1, shift = it * 41),
                    listOf(face(person = null)),
                )
            }
        val ends = shots.first().fingerprint.similarity(shots.last().fingerprint)
        assertTrue("$ends", ends < 0.6)
        assertEquals(1, Grouping.scenes(shots).size)
    }

    @Test
    fun `a long party is cut where time passes, not in the middle of a scene`() {
        // Bursts of 7 photos every 100 seconds.
        val library = (0 until 70).map { photo("p$it", it / 7 * 100.0 + it % 7) }
        val groups = Candidates.find(library)
        assertTrue(groups.size > 1)
        assertTrue(groups.all { it.size <= 40 && it.size % 7 == 0 })
    }

    @Test
    fun `burst frames are not copies, a messaging version is`() {
        val original = shot(photo("a"), image)
        assertFalse(Grouping.isCopy(original, shot(photo("b", 0.2), image)))
        val received = photo("c", 90_000.0, 1600, 1200).copy(camera = null)
        assertTrue(Grouping.isCopy(original, shot(received, picture(1, 320, 240))))
    }

    @Test
    fun `a camera gives another name to another shot, whatever became of the date`() {
        val named = photo("a").copy(fileName = "DSC_0110.jpg")
        val other = photo("b", 3_600.0).copy(fileName = "DSC_0110.JPG", fileSize = 2_900_000)
        assertTrue(Grouping.isCopy(shot(named, image), shot(other, image)))
        assertFalse("the counter started again", Grouping.isCopy(shot(named, image), shot(other, picture(2))))
        val unnamed = other.copy(fileName = "image.jpg")
        assertFalse(Grouping.isCopy(shot(named.copy(fileName = "image.jpg"), image), shot(unnamed, image)))
    }

    @Test
    fun `the same picture gets the same mark, whatever faces the server saw in each file`() {
        val seen = listOf(face(person = null))
        val more = listOf(face(left = 0.31), FaceBox(0.0, 0.7, 0.2, 0.95))
        val scene = listOf(shot(photo("a"), image, seen), shot(photo("b", 1.0), image, more))
        val same = Grouping.withSameFaces(scene)
        assertEquals(listOf(2, 2), same.map { it.faces.size })
        assertEquals("the name is kept", listOf("anna", "anna"), same.map { it.faces[0].personId })

        fun marks(shots: List<Shot>) =
            Ranking()
                .advise(shots.map { it.read(image) { _, _ -> reading() } })
                .details.values
                .map { it.score }
        assertEquals("as it was", 2, marks(scene).distinct().size)
        assertEquals(1, marks(same).distinct().size)

        val another = shot(photo("c", 2.0), picture(2), seen)
        assertEquals("another picture keeps its own", 1, Grouping.withSameFaces(scene + another)[2].faces.size)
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
    fun `two pages of a document are never compared, however alike`() {
        val header = List(40) { "formulaire$it" }

        fun page(
            id: String,
            words: List<String>,
            photo: Photo = photo(id),
        ) = shot(photo, image, text = words.joinToString(" "))
        val first = page("a", header + "dupont")
        val second = page("b", header + "martin", photo("b", 8.0))
        assertEquals(Difference.TEXT, Grouping.difference(first, second, 0.99))
        assertEquals(setOf(setOf("a"), setOf("b")), ids(Grouping.scenes(listOf(first, second))))
        // Received by message, the next page has the size of a copy.
        val sent = photo("c", 60.0, 1600, 1200).copy(camera = null)
        assertFalse(Grouping.isCopy(first, page("c", header.take(20) + List(20) { "suite$it" }, sent), 0.99))
        // The same page, sent again: there, one is too many.
        assertTrue(Grouping.isCopy(first, page("c", header + "dupont", sent), 0.99))
        // A few words behind people change nothing.
        val sign = header.take(12).joinToString(" ")
        assertNull(
            Grouping.difference(shot(photo("a"), image, text = sign), shot(photo("b", 1.0), image, text = sign), 0.9),
        )
    }

    @Test
    fun `a page is known by its look when nobody read its words`() {
        val first = shot(photo("a"), table(1))
        val second = shot(photo("b", 6.0), table(2))
        assertTrue(first.isPaper && second.isPaper)
        assertEquals(setOf(setOf("a"), setOf("b")), ids(Grouping.scenes(listOf(first, second))))
        for (other in listOf(image, drawing(1), seaside())) assertFalse(Paper.isPage(other))
        // The very same file twice is still one too many.
        val same = { id: String -> shot(photo(id).copy(checksum = "x"), table(1)) }
        assertTrue(Grouping.isCopy(same("a"), same("b")))
    }

    /** White page, lines, and words that depend on [page]; [clock] changes a corner, as the time does. */
    private fun table(
        page: Int,
        clock: Int = 0,
    ): Raster {
        val words = Random(page)
        val ink = BooleanArray(60 * 40) { words.nextInt(3) == 0 }
        return Raster(
            600,
            800,
            IntArray(600 * 800) { i ->
                val x = i % 600
                val y = i / 600
                val word = y % 20 in 6..13 && x % 100 in 10..80 && ink[y / 20 * 60 + x / 10]
                val gray =
                    when {
                        y < 12 && x < 30 -> if ((x / 6 + clock) % 2 == 0) 40 else 250
                        x % 100 == 0 || y % 20 == 0 -> 120
                        word -> 60
                        else -> 250
                    }
                gray or (gray shl 8) or (gray shl 16)
            },
        )
    }

    @Test
    fun `the rest of a table is not a copy of its beginning`() {
        fun screen(
            id: String,
            seconds: Double,
            image: Raster,
            height: Int = 2400,
        ) = shot(photo(id, seconds, 1080, height).copy(camera = null, fileName = "Screenshot_$id.png"), image)
        val first = screen("a", 0.0, table(1))
        val rest = screen("b", 5.0, table(2), 2398)
        val again = screen("c", 9.0, table(1, clock = 1))
        assertFalse(Grouping.isCopy(first, rest, 0.99))
        assertEquals(setOf(setOf("a", "c"), setOf("b")), ids(Grouping.scenes(listOf(first, rest, again))))
        assertTrue(photo("d").copy(camera = null, fileName = "Capture d’écran 1.jpg").isScreenshot)
        assertFalse(photo("d").copy(fileName = "Screenshot.png").isScreenshot)
    }

    @Test
    fun `reduced versions with their own dates do not cut a scene in two`() {
        val small = picture(1, 320, 240)
        val shots =
            listOf(
                shot(photo("a"), image),
                shot(photo("b", 60.0), picture(1, shift = 12)),
                shot(photo("a2", 3_000.0, 683, 512), small),
                shot(photo("b2", 9_000.0, 683, 512), picture(1, 320, 240, shift = 6)),
            )
        val scene = Grouping.scenes(shots).single()
        val advice = Ranking().advise(scene)
        assertTrue(advice.best.id in setOf("a", "b"))
        assertTrue(advice.remove.containsAll(listOf("a2", "b2")))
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
