package co.milcent.florilege.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RankingTest {
    private val ranking = Ranking()
    private val image = picture(1)

    private fun portrait(
        id: String,
        reading: FaceReading,
        box: FaceBox = face(),
    ) = shot(photo(id), image, listOf(box), listOf(reading))

    @Test
    fun `open eyes win over closed eyes`() {
        val advice = ranking.advise(listOf(portrait("shut", reading(eyes = 0.2)), portrait("open", reading())))
        assertEquals("open", advice.best.id)
        assertEquals(setOf("shut"), advice.remove)
        assertEquals(Confidence.LIKELY, advice.confidence)
        assertEquals(listOf(Reason.EYES_OPEN), advice.reasons)
    }

    @Test
    fun `each photo comes with its verdict and its points`() {
        val shots =
            listOf(
                portrait("open", reading()),
                portrait("shut", reading(eyes = 0.2)),
                portrait("near", reading(eyes = 0.85)),
                shot(photo("loved").copy(isFavorite = true), image, listOf(face()), listOf(reading(eyes = 0.1))),
            )
        val details = ranking.advise(shots).details
        assertEquals(
            mapOf(
                "open" to Verdict.BEST,
                "shut" to Verdict.REMOVED,
                "near" to Verdict.KEPT_CLOSE,
                "loved" to Verdict.KEPT_PROTECTED,
            ),
            details.mapValues { it.value.verdict },
        )
        val shut = details.getValue("shut")
        assertEquals(1.0, shut.weights.values.sum(), 1e-9)
        assertEquals(0.2 / 0.9, shut.values.getValue(Criterion.EYES), 1e-9)
        assertTrue(shut.score < details.getValue("open").score)
    }

    @Test
    fun `one person blinking is enough to lose in a group photo`() {
        fun group(
            id: String,
            second: Double,
        ) = shot(
            photo(id),
            image,
            listOf(face(0.2, "anna", 0.1), face(0.2, "leo", 0.6)),
            listOf(reading(), reading(eyes = second)),
        )
        assertEquals("both", ranking.advise(listOf(group("one", 0.1), group("both", 0.9))).best.id)
    }

    @Test
    fun `a sleeping baby changes nothing`() {
        val advice = ranking.advise(listOf(portrait("a", reading(eyes = 0.1)), portrait("b", reading(eyes = 0.1))))
        assertEquals(Confidence.UNSURE, advice.confidence)
        assertTrue(advice.remove.isEmpty())
        // One is chosen all the same, and it says that it was close.
        assertEquals(setOf(advice.best.id), advice.chosen)
        assertTrue(advice.isNarrow)
    }

    @Test
    fun `the blurred shot loses`() {
        val advice = ranking.advise(listOf(shot(photo("soft", 1.0), image.blurred()), shot(photo("sharp"), image)))
        assertEquals("sharp", advice.best.id)
        assertEquals(setOf("soft"), advice.remove)
        assertEquals(listOf(Reason.SHARPER), advice.reasons)
    }

    @Test
    fun `a favorite is never proposed, even blurred`() {
        val favorite = shot(photo("soft", 1.0).copy(isFavorite = true), image.blurred())
        val advice = ranking.advise(listOf(favorite, shot(photo("sharp"), image)))
        assertTrue(advice.remove.isEmpty())
        assertEquals(setOf("soft", "sharp"), advice.chosen)
    }

    @Test
    fun `a photo that somebody put in an album stays, unless the best one is in it too`() {
        fun scene(vararg albumsOfBest: String) =
            listOf(
                portrait("best", reading()).let { it.of(it.photo.copy(albums = albumsOfBest.toSet())) },
                portrait("second", reading(eyes = 0.3)).let { it.of(it.photo.copy(albums = setOf("holidays"))) },
                portrait("third", reading(eyes = 0.2)).let { it.of(it.photo.copy(albums = setOf("holidays"))) },
            )
        val advice = ranking.advise(scene())
        assertEquals(setOf("best", "second"), advice.chosen)
        assertEquals(Verdict.KEPT_ALBUM, advice.details.getValue("second").verdict)
        assertEquals(setOf("third"), advice.remove)
        assertEquals(setOf("best"), ranking.advise(scene("holidays", "other")).chosen)
    }

    @Test
    fun `one of two photos nearly the same is enough for two albums`() {
        // As large, from the same camera and under other names: nothing tells that one is a copy.
        fun scene(
            second: Raster,
            favorite: Boolean = false,
        ) = listOf(
            shot(photo("a").copy(fileName = "Camp (4).jpg", albums = setOf("one")), image),
            shot(
                photo("b", 2.0).copy(fileName = "camp 09 (4).jpg", albums = setOf("two"), isFavorite = favorite),
                second,
            ),
        )
        val advice = ranking.advise(scene(image))
        assertEquals(setOf(advice.best.id), advice.chosen)
        assertTrue(advice.isNarrow)
        assertEquals(setOf("a", "b"), ranking.advise(scene(image, favorite = true)).chosen)
        assertEquals(setOf("a", "b"), ranking.advise(scene(image.blurred())).chosen)
    }

    @Test
    fun `more is kept of somebody seldom seen, but no closed eyes and not a whole burst`() {
        fun rare(
            id: String,
            reading: FaceReading,
        ) = portrait(id, reading).let { it.of(it.photo.copy(isRare = true)) }
        val burst = List(6) { rare("n$it", reading(smile = 0.5 - it / 100.0)) } + rare("shut", reading(eyes = 0.1))
        val advice = ranking.advise(burst)
        assertEquals(setOf("n0", "n1", "n2"), advice.chosen)
        assertTrue(advice.isRare)
        assertEquals(setOf("shut"), advice.remove)
        assertEquals(1, ranking.advise(burst.map { it.of(it.photo.copy(isRare = false)) }).chosen.size)
    }

    @Test
    fun `a serious and a laughing face deserve a second look`() {
        val serious = portrait("serious", reading(smile = 0.1))
        assertTrue(ranking.advise(listOf(serious, portrait("laughing", reading(smile = 0.9)))).isVaried)
        assertFalse(ranking.advise(listOf(serious, portrait("same", reading(smile = 0.2)))).isVaried)
    }

    @Test
    fun `an unreadable face forbids face comparisons`() {
        val unread = shot(photo("a"), image, listOf(face()), listOf(null))
        val advice = ranking.advise(listOf(unread, portrait("b", reading())))
        assertEquals(Confidence.UNSURE, advice.confidence)
    }

    @Test
    fun `the original wins over its messaging copy`() {
        val copy = shot(photo("wa", 9e4, 1600, 1200).copy(camera = null, fileSize = 200_000), picture(1, 320, 240))
        val advice = ranking.advise(listOf(copy, shot(photo("original"), image)))
        assertEquals("original", advice.best.id)
        assertEquals(setOf("wa"), advice.remove)
        assertEquals(Confidence.SURE, advice.confidence)
        assertEquals(listOf(Reason.LARGER), advice.reasons)
    }

    @Test
    fun `a much smaller file does not win for looking sharper`() {
        // Not close enough to be called copies: only the ranking decides.
        val large = shot(photo("a"), picture(1, 1440, 1080).blurred(2))
        val reduced = picture(1, 1440, 1080, shift = 170).blurred(2).grayExact(683, 512)
        val pixels = IntArray(683 * 512) { reduced.values[it].toInt() * 0x010101 }
        val small = shot(photo("b", 1.0, 683, 512), Raster(683, 512, pixels))
        assertFalse(Grouping.isCopy(large, small))
        assertTrue(small.quality.sharpness > large.quality.sharpness)
        assertEquals("a", Ranking().advise(listOf(large, small)).best.id)
    }

    @Test
    fun `a file without a size is not blamed for it`() {
        val scene = listOf(shot(photo("a", 0.0, 0, 0), picture(1)), shot(photo("b", 1.0), picture(1)))
        val values = Ranking().advise(scene).details.values
        assertTrue(values.none { Criterion.SIZE in it.values })
    }

    @Test
    fun `an exposure bracket stays whole`() {
        val scene =
            listOf(0.01, 0.04, 0.0025).mapIndexed { i, t ->
                shot(photo("f$i").copy(fNumber = 2.0, iso = 100, exposureSeconds = t), image)
            }
        val advice = ranking.advise(scene)
        assertTrue(advice.remove.isEmpty())
        assertEquals(3, advice.chosen.size)
    }

    @Test
    fun `at least one photo always stays`() {
        val shots = (0..5).map { shot(photo("p$it", it.toDouble()), if (it == 3) image else image.blurred(it + 1)) }
        val advice = ranking.advise(shots)
        assertEquals("p3", advice.best.id)
        assertTrue("p3" in advice.keep)
    }

    @Test
    fun `the evaluation counts wanted photos that would be lost`() {
        val advice = ranking.advise(listOf(portrait("shut", reading(eyes = 0.2)), portrait("open", reading())))

        fun answer(vararg kept: String) =
            Answer(advice.confidence, setOf("shut", "open"), advice.remove, advice.best.id, kept.toSet())
        val score = Evaluation.score(listOf(answer("open"), answer("shut", "open"), answer("shut")))
        assertEquals(Score(3, 1, 2, 3, 2), score[Confidence.LIKELY])
    }
}
