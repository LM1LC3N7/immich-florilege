package co.milcent.florilege

import android.content.IntentSender
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.immich.Asset
import co.milcent.florilege.immich.Exif
import org.junit.Assert.assertEquals
import org.junit.Test
import java.security.MessageDigest
import java.util.Base64

/** A photo of the phone may be the only one left: each doubt leaves it where it is. */
class PhoneCopiesTest {
    private val files = mutableMapOf("p1" to "beach", "p2" to "house")
    private val inTrash = HashSet<String>()
    private val gallery =
        object : Gallery {
            override val canRead = true
            override val canManage = true

            override fun find(
                size: Long,
                inTrash: Boolean,
            ) = files.keys.filter {
                files.getValue(it).length.toLong() == size &&
                    (it in this@PhoneCopiesTest.inTrash) == inTrash
            }

            override fun sha1(photo: String) = sha1Of(files.getValue(photo))

            override fun all() = error("Not here")

            override fun get(ids: Collection<String>) = error("Not here")

            override fun detailed(photo: Photo) = photo

            override fun picture(
                id: String,
                side: Int,
            ) = null

            override fun request(
                photos: List<String>,
                toTrash: Boolean,
            ): IntentSender = error("Not here")
        }
    private val library = HashMap<String, Asset>()
    private val copies = PhoneCopies(gallery, "me", library::get)

    private fun sha1Of(text: String): ByteArray = MessageDigest.getInstance("SHA-1").digest(text.encodeToByteArray())

    private fun add(
        id: String,
        content: String,
        isTrashed: Boolean = true,
        owner: String = "me",
        checksum: String? = Base64.getEncoder().encodeToString(sha1Of(content)),
    ) {
        val exif = Exif(fileSizeInByte = content.length.toLong())
        library[id] =
            Asset(id, owner, "", localDateTime = "", checksum = checksum, isTrashed = isTrashed, exifInfo = exif)
    }

    private fun found(toTrash: Boolean = true) = copies.find(listOf("a"), toTrash).found

    @Test
    fun `the same file, byte for byte`() {
        add("a", "beach")
        assertEquals("not the house, of the same size", mapOf("a" to listOf("p1")), found())
        files["p3"] = "beach"
        assertEquals("in another folder too", listOf("p1", "p3"), found()["a"])
        files.remove("p1")
        files.remove("p3")
        assertEquals("only on the server", emptyMap<String, List<String>>(), found())
    }

    @Test
    fun `nothing goes unless Immich has it in its trash`() {
        val none = emptyMap<String, List<String>>()
        assertEquals("emptied", none, found())
        add("a", "beach", isTrashed = false)
        assertEquals("taken back", none, found())
        add("a", "beach", owner = "partner")
        assertEquals("of somebody else", none, found())
        add("a", "beach", checksum = null)
        assertEquals("unknown content", none, found())
        add("a", "beach", checksum = "????")
        assertEquals(none, found())
    }

    @Test
    fun `a photo taken back in Immich comes back on the phone too`() {
        add("a", "beach", isTrashed = false)
        assertEquals("still there", emptyMap<String, List<String>>(), found(toTrash = false))
        inTrash += "p1"
        assertEquals(mapOf("a" to listOf("p1")), found(toTrash = false))
    }
}
