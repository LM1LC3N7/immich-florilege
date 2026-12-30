package co.milcent.florilege

import co.milcent.florilege.engine.Photo
import co.milcent.florilege.immich.Album
import co.milcent.florilege.immich.Cleaning
import co.milcent.florilege.immich.Clutter
import co.milcent.florilege.immich.ClutterPage
import co.milcent.florilege.immich.LibraryCount
import co.milcent.florilege.immich.PhotoPage
import co.milcent.florilege.immich.PhotoSource
import co.milcent.florilege.immich.Place
import co.milcent.florilege.immich.Selection
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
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
            assertEquals(1 to 100L, tidying.state.value!!.run { gone to goneBytes })
            assertEquals(listOf(true, false, true), photos.map { it.id in log })
            assertEquals(photos, tidying.goBack())
            assertEquals(photos, tidying.state.value!!.page)
            assertEquals(0, tidying.state.value!!.gone)
            assertEquals(listOf("b"), open(again = false).found.map { it.id })
            assertEquals(photos, open(again = true).found)
            tidying.close()
        }

    /** Without the best one beside them, nothing would tell that they are copies. */
    @Test
    fun `the versions of a video come together, the best one first and the only one kept`() =
        runBlocking {
            val log = PhotoLog(File(folder.root, "log"))

            fun film(id: String) = Photo(id, "$id.mp4", 0, 10, 10, "video/mp4", fileSize = 100, duration = 9_000)
            val copies =
                object : PhotoSource by source {
                    override fun clutter(
                        clutter: Clutter,
                        place: Place,
                        size: Int,
                    ): ClutterPage {
                        val films = listOf("a2", "b2", "a3", "gone").map(::film)
                        return ClutterPage(
                            films,
                            null,
                            9,
                            better = films.associate { it.id to film(it.id.take(1) + "1") },
                        )
                    }

                    override fun count(clutter: Clutter) = 9
                }
            // The best one was kept another day, for another reason: still there to be compared.
            val taken = setOf("a1", "gone")
            val tidying =
                Tidying(this, awake = {}, isTaken = {
                    _,
                    id,
                    ->
                    id in taken
                }, cleared = { log }, onFailure = {})
            tidying.open(Clutter.VIDEO_COPIES, Cleaning(copies, { null }))
            val state = withTimeout(10_000) { tidying.state.first { it?.finished == true } }!!
            assertEquals(
                listOf(listOf("a1", "a2", "a3"), listOf("b1", "b2")),
                state.scenes.map { s ->
                    s.photos.map { it.id }
                },
            )
            assertEquals(listOf("a1", "b1"), state.scenes.map { it.best.id })
            assertEquals(setOf("a1", "b1"), state.kept)
            tidying.toggle("a1")
            tidying.toggle("a2")
            assertEquals(setOf("a2", "b1"), tidying.accept(state.page)?.second)
            assertEquals(3 to 300L, tidying.state.value!!.run { gone to goneBytes })
            assertEquals(state.page, tidying.goBack())
            assertEquals(state.scenes, tidying.state.value!!.scenes)
            tidying.close()
        }
}
