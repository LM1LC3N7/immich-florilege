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
            val tidying = Tidying(this, awake = {}, isTaken = { false }, cleared = { log }, onFailure = {})
            tidying.open(Clutter.REMINDERS, Cleaning(source) { null })
            val state = withTimeout(10_000) { tidying.state.first { it?.finished == true } }
            assertEquals(listOf("tag", "both", "screen"), state!!.found.map { it.id })
            assertTrue("blank" in log)
            tidying.close()
        }
}
