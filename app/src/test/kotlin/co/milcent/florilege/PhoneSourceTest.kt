package co.milcent.florilege

import android.content.IntentSender
import android.graphics.Bitmap
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.immich.Album
import co.milcent.florilege.immich.Clutter
import co.milcent.florilege.immich.Decision
import co.milcent.florilege.immich.Place
import co.milcent.florilege.immich.Selection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.Base64

/** The phone may hold the only copy: each doubt leaves a photo where it is. */
class PhoneSourceTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val photos = LinkedHashMap<String, PhonePhoto>()
    private val read = ArrayList<String>()
    private val gallery =
        object : Gallery {
            override val canRead = true
            override val canManage = true

            override fun all() = photos.values.filter { !it.isTrashed }.sortedByDescending { it.photo.takenAt }

            override fun get(ids: Collection<String>) = photos.filterKeys { it in ids }

            override fun detailed(photo: Photo) = photo

            override fun picture(
                id: String,
                side: Int,
            ): Bitmap? = null

            override fun find(
                size: Long,
                inTrash: Boolean,
            ) = error("Not here")

            override fun sha1(photo: String): ByteArray {
                read += photo
                return ByteArray(20) { photo[0].code.toByte() }
            }

            override fun request(
                photos: List<String>,
                toTrash: Boolean,
            ): IntentSender = error("Not here")
        }
    private val file by lazy { File(folder.root, "sums") }
    private val sums by lazy { SortedSums(file) }
    private val bin by lazy { PhoneBin(gallery, sums) }
    private val source get() = PhoneSource(gallery) { Instant.parse("2026-06-15T00:00:00Z").toEpochMilli() }

    private fun sum(name: String) = Base64.getEncoder().encodeToString(gallery.sha1(name))

    private fun add(
        id: String,
        day: String = "2020-01-01",
        size: Long = id.hashCode().toLong(),
        name: String = "$id.jpg",
        camera: String? = "camera",
        folder: String = "camera",
        isFavorite: Boolean = false,
        isTrashed: Boolean = false,
    ) {
        val time = Instant.parse("${day}T10:00:00Z").toEpochMilli()
        val photo =
            Photo(id, name, time, 4000, 3000, fileSize = size, camera = camera, isFavorite = isFavorite)
        photos[id] = PhonePhoto(photo, folder, folder.uppercase(), isTrashed)
    }

    @Test
    fun `the first page is short, and the second holds the rest`() {
        repeat(300) { add("p$it", LocalDate.of(2020, 1, 1).plusDays(it.toLong()).toString()) }
        val first = source.photos(null, null)
        val second = source.photos(first.next, null)
        assertEquals("p299", first.photos.first().id)
        assertEquals(photos.keys, (first.photos + second.photos).mapTo(HashSet()) { it.id })
        assertEquals(300, first.photos.size + second.photos.size)
        assertEquals(null, second.next)
    }

    @Test
    fun `a folder is an album`() {
        add("a", "2020-01-01")
        add("b", "2021-01-01")
        add("c", folder = "received")
        assertEquals(mapOf("CAMERA" to 2, "RECEIVED" to 1), source.albums().associate { it.name to it.assetCount })
        assertEquals(listOf("b", "a"), source.photos(null, Selection(Album("camera", ""))).photos.map { it.id })
        assertEquals("the latest shows it", "b", source.albums().first { it.name == "CAMERA" }.cover)
        assertEquals(1, source.years()[2021])
    }

    @Test
    fun `the same file twice is a copy, and only those of the same size are read`() {
        add("a1", size = 10)
        add("a2", size = 10)
        add("b1", size = 10)
        add("c1", size = 11)
        val copies = source.copies()
        assertEquals(copies["a1"], copies["a2"])
        assertTrue(copies["a1"] != copies["b1"])
        assertFalse("c1" in read)
    }

    @Test
    fun `the cleaning takes old screenshots and small photos, page after page`() {
        add("s1", name = "Screenshot_1.png", camera = null)
        add("s2", "2026-06-10", name = "Screenshot_2.png", camera = null)
        add("large", size = 5_000_000)
        add("small", size = 200_000)
        add("tiny", size = 100_000)
        assertEquals(listOf("s1"), source.clutter(Clutter.SCREENSHOTS, Place(), 10).photos.map { it.id })
        val page = source.clutter(Clutter.BLURRED, Place(), 1)
        assertEquals(listOf("tiny"), page.photos.map { it.id })
        assertEquals(listOf("small"), source.clutter(Clutter.BLURRED, page.next!!, 1).photos.map { it.id })
        assertEquals(2, source.count(Clutter.BLURRED))
        assertEquals("nothing reads text", 0, source.count(Clutter.RECEIPTS))
        assertFalse("nor knows what is on a photo", source.knows(Clutter.REMINDERS))
        assertTrue(source.clutter(Clutter.REMINDERS, Place(), 10).photos.isEmpty())
    }

    @Test
    fun `the same month of past years, from the camera only`() {
        add("june 2020", "2020-06-01")
        add("june 2021", "2021-06-30")
        add("july", "2022-07-01")
        add("received", "2022-06-10", camera = null)
        add("trashed", "2023-06-10", isTrashed = true)
        add("this year", "2026-06-02")
        val today = LocalDate.of(2026, 6, 15)

        fun years(out: String? = null) =
            source.sameMonth(today, 2) { it == out }.mapValues { (_, photos) -> photos.map { it.id } }
        assertEquals(mapOf(2020 to listOf("june 2020"), 2021 to listOf("june 2021")), years())
        assertEquals("too few years", emptyMap<Int, List<String>>(), years(out = "june 2020"))
    }

    @Test
    fun `the memory is of these days in another year`() {
        add("winter", "2020-01-01")
        add("same days", "2021-06-13")
        add("today", "2026-06-15")
        assertEquals("same days", source.memory(LocalDate.of(2026, 6, 15))?.id)
        photos -= "same days"
        assertEquals("winter", source.memory(LocalDate.of(2026, 6, 15))?.id)
    }

    @Test
    fun `nothing goes when a photo to keep is gone, nor when it became a favorite`() {
        add("a")
        add("b")
        add("c", isFavorite = true)
        val scene = Decision(setOf("a"), setOf("b", "c"))
        assertEquals(setOf("b"), bin.apply(scene).trashed)
        assertEquals(1, bin.apply(scene).spared)
        photos -= "a"
        assertEquals(emptySet<String>(), bin.apply(scene).trashed)
        add("a", isTrashed = true)
        assertEquals("in the trash is gone too", emptySet<String>(), bin.apply(scene).trashed)
        assertEquals("days later", emptyList<String>(), bin.move(listOf("b"), true) { listOf("a") }.photos)
        add("a")
        assertEquals(listOf("b"), bin.move(listOf("b", "c", "unknown"), true) { listOf("a") }.photos)
    }

    @Test
    fun `only what is in the trash comes back`() {
        add("a")
        add("b", isTrashed = true)
        assertEquals(listOf("b"), bin.move(listOf("a", "b"), false) { error("Not asked") }.photos)
        assertEquals(listOf("b"), bin.stillThere(listOf("a", "b", "gone")))
    }

    @Test
    fun `what was sorted is known by its content, and found again`() {
        add("a")
        add("b")
        bin.apply(Decision(setOf("a"), setOf("b")))
        file.appendText("+cut")
        val again = SortedSums(file)
        assertEquals(true, again.isKept(sum("a")))
        assertEquals(false, again.isKept(sum("b")))
        assertEquals(null, again.isKept(sum("c")))
        PhoneBin(gallery, again).recover("b")
        assertEquals(true, SortedSums(file).isKept(sum("b")))
        PhoneBin(gallery, again).undo(Decision(setOf("a"), setOf("b")))
        assertTrue(SortedSums(file).isEmpty)
    }
}
