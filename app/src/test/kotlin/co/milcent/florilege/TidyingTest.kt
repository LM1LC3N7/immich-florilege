package co.milcent.florilege

import co.milcent.florilege.engine.Photo
import co.milcent.florilege.engine.Raster
import co.milcent.florilege.immich.Album
import co.milcent.florilege.immich.Cleaning
import co.milcent.florilege.immich.Clutter
import co.milcent.florilege.immich.ClutterPage
import co.milcent.florilege.immich.FilmPictures
import co.milcent.florilege.immich.LibraryCount
import co.milcent.florilege.immich.PhotoPage
import co.milcent.florilege.immich.PhotoSource
import co.milcent.florilege.immich.Place
import co.milcent.florilege.immich.Selection
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

class TidyingTest {
    @get:Rule
    val folder = TemporaryFolder()

    /** What each subject finds. */
    private val subjects = listOf(listOf("tag", "both"), listOf("both", "screen"), listOf("blank"))

    private val source =
        object : PhotoSource {
            override fun knows(clutter: Clutter) = true

            override fun clutter(
                clutter: Clutter,
                place: Place,
                size: Int,
            ): ClutterPage {
                val photos = subjects[place.pass].map { Photo(it, "$it.jpg", 0, 10, 10) }
                return ClutterPage(photos, Place(place.pass + 1).takeIf { it.pass < subjects.size }, photos.size)
            }

            override fun text(id: String) = if (id == "blank") emptyList() else listOf("Pâtes", "1,20")

            override fun count(clutter: Clutter) = 0

            override fun count() = LibraryCount(0, 0)

            override fun photos(
                cursor: String?,
                selection: Selection?,
            ) = PhotoPage(emptyList())

            override fun memory(
                today: LocalDate,
                isOut: (String) -> Boolean,
            ): Photo? = null

            override fun albums() = emptyList<Album>()
        }

    /** The page could not even be drawn: each photo has its own place there. */
    @Test
    fun `a photo found twice is shown once`() =
        runBlocking {
            val log = PhotoLog(File(folder.root, "log"))
            val tidying = Tidying(this, awake = {}, isTaken = { _, _ -> false }, cleared = { log }, onFailure = {})
            tidying.open(Clutter.REMINDERS, Cleaning(source, { null }))
            val state = withTimeout(10_000) { tidying.state.first { it?.finished == true } }
            assertEquals(listOf("tag", "both", "screen"), state!!.found.map { it.id })
            assertTrue("blank" in log)
            tidying.close()
        }

    /** What stays is remembered here alone: it can still be compared with others. */
    @Test
    fun `in a month all stays but what is touched, and the page can come back`() =
        runBlocking {
            val log = PhotoLog(File(folder.root, "log"))
            val month = YearMonth.of(2020, 6)
            val photos = listOf("a", "b", "c").map { Photo(it, "$it.jpg", 0, 10, 10, fileSize = 100) }
            val ofMonth =
                object : PhotoSource by source {
                    override fun month(
                        month: YearMonth,
                        place: Place,
                        size: Int,
                    ) = ClutterPage(photos, null, 3)

                    override fun count(month: YearMonth) = 3
                }
            val tidying = Tidying(this, awake = {}, isTaken = { _, _ -> false }, cleared = { log }, onFailure = {})

            suspend fun open(again: Boolean): TidyState {
                tidying.open(Clutter.MONTH, Cleaning(ofMonth, { null }, month), month, again)
                return withTimeout(10_000) { tidying.state.first { it?.finished == true } }!!
            }
            val state = open(again = false)
            assertEquals(setOf("a", "b", "c"), state.kept)
            tidying.toggle("b")
            assertEquals(photos to setOf("a", "c"), tidying.accept(state.page))
            assertTrue(tidying.state.value!!.isOver)
            assertEquals(listOf(true, false, true), photos.map { it.id in log })
            assertEquals(photos, tidying.goBack())
            assertEquals(photos, tidying.state.value!!.page)
            assertEquals(listOf("b"), open(again = false).found.map { it.id })
            assertEquals(photos, open(again = true).found)
            tidying.close()
        }

    /** Without the best one beside them, nothing would tell that they are copies. */
    @Test
    fun `the versions of a video come together, the best one first and the only one kept`() =
        runBlocking {
            val log = PhotoLog(File(folder.root, "log"))
            // By their length: two sets, and one that is alone.
            val films =
                listOf(
                    "a1" to 9_000L,
                    "a2" to 9_050L,
                    "a3" to 9_100L,
                    "gone" to 9_120L,
                    "b1" to 30_000L,
                    "b2" to 30_100L,
                ).mapIndexed { i, (id, length) ->
                    Photo(id, "$id.mp4", 0, 10, 10, "video/mp4", fileSize = 100L - i, duration = length)
                }
            val copies =
                object : PhotoSource by source {
                    override fun clutter(
                        clutter: Clutter,
                        place: Place,
                        size: Int,
                    ) = ClutterPage(films, null, films.size)

                    override fun count(clutter: Clutter) = films.size
                }
            val still =
                object : FilmPictures {
                    override fun at(time: Long) =
                        Raster(
                            64,
                            64,
                            IntArray(64 * 64) {
                                if ((it / 8 + it / 512) % 2 ==
                                    0
                                ) {
                                    -1
                                } else {
                                    0
                                }
                            },
                        )

                    override fun close() = Unit
                }
            // The best one was kept another day, for another reason: still there to be compared.
            val taken = setOf("a1", "gone")
            val tidying =
                Tidying(this, awake = {}, isTaken = { _, id -> id in taken }, cleared = { log }, onFailure = {})
            tidying.open(Clutter.VIDEO_COPIES, Cleaning(copies, { null }, films = { still }))
            val state = withTimeout(10_000) { tidying.state.first { it?.finished == true } }!!
            assertEquals(
                listOf(listOf("a1", "a2", "a3"), listOf("b1", "b2")),
                state.scenes.map { scene -> scene.photos.map { it.id } },
            )
            assertEquals(listOf("a1", "b1"), state.scenes.map { it.best.id })
            assertEquals(setOf("a1", "b1"), state.kept)
            tidying.toggle("a1")
            tidying.toggle("a2")
            assertEquals(setOf("a2", "b1"), tidying.accept(state.page)?.second)
            val reward = Reward(1, 5, 300, null, 5, trophies = setOf(Trophy.FIRST), isFilm = true)
            tidying.won(reward)
            tidying.won(reward.copy(sorted = 10, goal = 50, trophies = setOf(Trophy.LIGHT)))
            val won = Reward(2, 10, 600, null, 10, 50, setOf(Trophy.FIRST, Trophy.LIGHT), isFilm = true)
            assertEquals(won, tidying.state.value!!.won)
            assertEquals(state.page, tidying.goBack())
            assertEquals(null, tidying.state.value!!.won)
            assertEquals(state.scenes, tidying.state.value!!.scenes)
            tidying.close()
        }

    /** The photos are listed again each time, even those that were sorted. */
    @Test
    fun `two versions of a photo that are both kept do not come back`() =
        runBlocking {
            val log = PhotoLog(File(folder.root, "log"))
            val photos =
                listOf("good" to 1_500_000L, "poor" to 96_000L).map { (id, size) ->
                    Photo(id, "$id.jpg", 0, 4000, 3000, fileSize = size, serverGroup = "g")
                }
            val all =
                object : PhotoSource by source {
                    override fun clutter(
                        clutter: Clutter,
                        place: Place,
                        size: Int,
                    ) = ClutterPage(photos, null, photos.size)

                    override fun count(clutter: Clutter) = photos.size
                }
            val image = Raster(64, 64, IntArray(64 * 64) { if ((it / 8 + it / 512) % 2 == 0) 0xC08040 else 0x204060 })
            val tidying = Tidying(this, awake = {}, isTaken = { _, _ -> false }, cleared = { log }, onFailure = {})

            suspend fun open(): TidyState {
                tidying.open(Clutter.PHOTO_COPIES, Cleaning(all, { image }))
                return withTimeout(10_000) { tidying.state.first { it?.finished == true } }!!
            }
            val state = open()
            assertEquals(listOf(listOf("good", "poor")), state.scenes.map { scene -> scene.photos.map { it.id } })
            assertEquals(setOf("good"), state.kept)
            tidying.toggle("poor")
            assertEquals(setOf("good", "poor"), tidying.accept(state.page)?.second)
            assertEquals(emptyList<Photo>(), open().found)
            tidying.close()
        }

    /** A set takes a while to be found: the first page is not to be waited for, and the others are fuller. */
    @Test
    fun `the first page of videos is short, the next ones hold what was found meanwhile`() =
        runBlocking {
            val log = PhotoLog(File(folder.root, "log"))
            val films =
                List(8) { n ->
                    listOf("a$n", "b$n").map {
                        Photo(it, "$it.mp4", 0, 10, 10, "video/mp4", 100, serverGroup = "$n", duration = 9_000)
                    }
                }.flatten()
            val takes =
                object : PhotoSource by source {
                    override fun clutter(
                        clutter: Clutter,
                        place: Place,
                        size: Int,
                    ) = ClutterPage(films, null, films.size)
                }
            val tidying = Tidying(this, awake = {}, isTaken = { _, _ -> false }, cleared = { log }, onFailure = {})
            tidying.open(Clutter.VIDEO_ALIKE, Cleaning(takes, { null }))
            val first = withTimeout(10_000) { tidying.state.first { it?.finished == true } }!!
            assertEquals(3, first.scenes.size)
            assertTrue(first.isReady)
            tidying.accept(first.page)
            assertEquals(
                5,
                tidying.state.value!!
                    .scenes.size,
            )
            tidying.goBack()
            assertEquals(first.scenes, tidying.state.value!!.scenes)
            tidying.close()
        }

    /** Put together by the server: nothing to download. */
    private fun pairs(count: Int): Cleaning {
        val films =
            List(count) { n ->
                listOf("a$n", "b$n").map {
                    Photo(it, "$it.mp4", 0, 10, 10, "video/mp4", 100L, serverGroup = "$n", duration = 9_000)
                }
            }.flatten()
        val takes =
            object : PhotoSource by source {
                override fun clutter(
                    clutter: Clutter,
                    place: Place,
                    size: Int,
                ) = ClutterPage(films, null, films.size)
            }
        return Cleaning(takes, { null })
    }

    /** Two sets were found, the third one never was: nothing could be answered. */
    @Test
    fun `after a while what was found can be answered, and the search goes on`() =
        runBlocking {
            val log = PhotoLog(File(folder.root, "log"))
            val hold = CompletableDeferred<Unit>()
            var looks = 0
            val awake = suspend { if (looks++ == 2) hold.await() }
            val tidying = Tidying(this, awake, { _, _ -> false }, { log }, onFailure = {}, patience = 300)
            tidying.open(Clutter.VIDEO_ALIKE, pairs(20))

            suspend fun until(isSo: (TidyState) -> Boolean) =
                withTimeout(10_000) { tidying.state.first { it != null && isSo(it) } }!!
            assertFalse(until { it.ahead == 2 }.isReady)
            val page = until { it.isReady }
            assertEquals(2, page.scenes.size)
            assertFalse(page.finished)
            // What is found meanwhile does not move what is on screen, and nothing is waited for.
            hold.complete(Unit)
            val all = until { it.finished }
            assertEquals(20, all.ahead)
            assertEquals(page.page, all.page)
            assertEquals(4, tidying.accept(all.page)?.first?.size)
            assertEquals(
                TidyState.FILMS,
                tidying.state.value!!
                    .scenes.size,
            )
            tidying.close()
        }

    @Test
    fun `sets are answered one by one, and their page has an end`() =
        runBlocking {
            val log = PhotoLog(File(folder.root, "log"))
            val tidying = Tidying(this, awake = {}, isTaken = { _, _ -> false }, cleared = { log }, onFailure = {})
            tidying.open(Clutter.VIDEO_ALIKE, pairs(5))
            val first = withTimeout(10_000) { tidying.state.first { it?.finished == true } }!!
            val reward = Reward(1, 2, 100, null, 2, isFilm = true)

            fun names() =
                tidying.state.value!!
                    .scenes
                    .map { it.photos[0].id }
            assertEquals(listOf("a0", "a1", "a2"), names())
            tidying.toggle("b1")
            tidying.toggle("b2")
            assertEquals(setOf("a1"), tidying.accept(first.scenes[1].photos)?.second)
            assertEquals("not over", null, tidying.won(reward))
            assertEquals("a second touch", null, tidying.accept(first.scenes[1].photos))
            assertEquals("not filled up", listOf("a0", "a2"), names())
            assertEquals("the other choice is still there", setOf("a0", "b0", "a2"), tidying.state.value!!.kept)
            // Taken back alone.
            assertEquals(first.scenes[1].photos, tidying.goBack())
            assertEquals(3, names().size)
            for (scene in first.scenes) {
                tidying.accept(scene.photos)
                val whole = tidying.won(reward)
                assertEquals(6.takeIf { scene == first.scenes.last() }, whole?.photos)
            }
            assertEquals(listOf("a3", "a4"), names())
            tidying.accept(tidying.state.value!!.page)
            assertEquals("only this page", 2, tidying.won(reward)?.photos)
            assertEquals(
                8,
                tidying.state.value!!
                    .won
                    ?.photos,
            )
            assertTrue(tidying.state.value!!.isOver)
            tidying.close()
        }

    @Test
    fun `takes of one scene all stay but what is touched, and are not shown again`() =
        runBlocking {
            val log = PhotoLog(File(folder.root, "log"))
            val films =
                listOf(
                    "a",
                    "b",
                ).map { Photo(it, "$it.mp4", 0, 10, 10, "video/mp4", 100, serverGroup = "g", duration = 9_000) }
            val takes =
                object : PhotoSource by source {
                    override fun clutter(
                        clutter: Clutter,
                        place: Place,
                        size: Int,
                    ) = ClutterPage(films, null, 2)
                }
            val tidying = Tidying(this, awake = {}, isTaken = { _, _ -> false }, cleared = { log }, onFailure = {})

            suspend fun open(): TidyState {
                tidying.open(Clutter.VIDEO_ALIKE, Cleaning(takes, { null }))
                return withTimeout(10_000) { tidying.state.first { it?.finished == true } }!!
            }
            val state = open()
            assertEquals(listOf(films), state.scenes.map { it.photos })
            assertEquals(setOf("a", "b"), state.kept)
            tidying.accept(state.page)
            assertTrue(open().isOver)
            tidying.close()
        }
}
