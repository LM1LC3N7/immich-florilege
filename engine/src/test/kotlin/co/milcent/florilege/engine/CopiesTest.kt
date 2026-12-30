package co.milcent.florilege.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Image
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.random.Random

/** Copies are looked for in the whole library, whatever their date: fast, and without missing any. */
class CopiesTest {
    private val random = Random(7)

    /** Like real ones: many photos of about the same brightness and color. */
    private fun hash(): ByteArray {
        fun around(middle: Int) = (middle + (random.nextInt(-9, 10) + random.nextInt(-9, 10))).coerceIn(0, 63)
        val head = around(30) or (around(32) shl 6) or (around(32) shl 12) or (random.nextInt(4, 20) shl 18)
        val next = 5 or (random.nextInt(4, 20) shl 3) or (random.nextInt(4, 20) shl 9) or (1 shl 15)
        val bytes = random.nextBytes(25)
        listOf(head, head shr 8, head shr 16, next, next shr 8).forEachIndexed { i, value -> bytes[i] = value.toByte() }
        return bytes
    }

    /** A day apart: only their look can bring them together. */
    private fun library(hashes: List<ByteArray>) =
        hashes.mapIndexed { i, bytes ->
            // The copies lost their camera on the way, as in a message.
            val camera = if (i < ORIGINALS) "camera" else null
            Photo(
                "p$i",
                "IMG_$i.jpg",
                i * 86_400_000L,
                4000,
                3000,
                camera = camera,
                thumbHash = ThumbHash.parse(bytes)!!,
            )
        }

    @Test
    fun `the same copies as by comparing each photo with all the others`() {
        val hashes = List(ORIGINALS) { hash() }
        // Saved again: the main figures move by a step.
        val copies =
            hashes.take(300).map { bytes ->
                bytes.copyOf().also { it[0] = (it[0] + random.nextInt(-1, 2)).toByte() }
            }
        val photos = library(hashes + copies)
        val links = UnionFind(photos.size)
        for (i in photos.indices) {
            for (j in 0 until i) {
                val (a, b) = photos[i].thumbHash!! to photos[j].thumbHash!!
                val isNear = kotlin.math.abs(a.brightness - b.brightness) < 1.5f / 63 && a.distance(b) <= 0.12
                if (isNear && photos[i].camera != photos[j].camera) links.union(i, j)
            }
        }
        val expected =
            photos.indices
                .groupBy(links::find)
                .values
                .filter { it.size > 1 }
        assertTrue("${expected.size}", expected.size > 100)
        assertEquals(
            expected.map { group -> group.map { "p$it" }.toSet() }.toSet(),
            Candidates.find(photos).map { group -> group.map { it.id }.toSet() }.toSet(),
        )
    }

    @Test
    fun `what cannot be one scene is not even downloaded`() {
        val hash = hash()
        val (a, last) = library(listOf(hash, hash))
        val b = last.copy(camera = null)
        assertEquals("a copy without its camera", 1, Candidates.find(listOf(a, b)).size)
        val taken = b.copy(camera = "camera")
        assertEquals("the same sky another day", 0, Candidates.find(listOf(a, taken)).size)
        val now = taken.copy(takenAt = a.takenAt + 3_000)
        assertEquals(1, Candidates.find(listOf(a, now)).size)
        assertEquals("cropped", 0, Candidates.find(listOf(a, now.copy(width = 3000))).size)
    }

    @Test
    fun `the look and the time tell which groups promise something`() {
        val hash = hash()
        val (a, b) = library(listOf(hash, hash)).map { it.copy(camera = "camera") }
        val other = ThumbHash.parse(hash.copyOf().also { it[0] = (it[0] - 20).toByte() })
        val now = b.copy(takenAt = a.takenAt + 60_000)
        assertTrue(Candidates.isLikely(listOf(a, now)))
        assertFalse(Candidates.isLikely(listOf(a, now.copy(thumbHash = other))))
        assertFalse(Candidates.isLikely(listOf(a, now.copy(width = 3000))))
        assertFalse("without a thumbhash, only a burst", Candidates.isLikely(listOf(a, now.copy(thumbHash = null))))
        assertTrue(Candidates.isLikely(listOf(a, now.copy(thumbHash = null, takenAt = a.takenAt + 2_000))))
        assertTrue("found by the server", Candidates.isLikely(listOf(a, b).map { it.copy(serverGroup = "g") }))
    }

    @Test(timeout = 20_000)
    fun `a library of 55 000 photos`() {
        val photos = library(List(55_000) { hash() })
        val start = System.nanoTime()
        Candidates.find(photos)
        println("55 000 photos: ${(System.nanoTime() - start) / 1_000_000} ms")
    }

    /** As a messaging app does: smaller, compressed, or both. */
    private fun sent(
        image: BufferedImage,
        width: Int,
        quality: Float,
    ): Raster {
        val small = BufferedImage(width, image.height * width / image.width, BufferedImage.TYPE_INT_RGB)
        small.createGraphics().run {
            drawImage(image.getScaledInstance(small.width, small.height, Image.SCALE_AREA_AVERAGING), 0, 0, null)
            dispose()
        }
        val out = ByteArrayOutputStream()
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        val how = writer.defaultWriteParam
        how.compressionMode = ImageWriteParam.MODE_EXPLICIT
        how.compressionQuality = quality
        ImageIO.createImageOutputStream(out).use {
            writer.output = it
            writer.write(null, IIOImage(small, null, null), how)
        }
        writer.dispose()
        return raster(ImageIO.read(out.toByteArray().inputStream()))
    }

    private fun raster(image: BufferedImage) =
        Raster(image.width, image.height, image.getRGB(0, 0, image.width, image.height, null, 0, image.width))

    @Test
    fun `a photo is known again however poor its copy is, and another shot of the scene never is`() {
        val real =
            File("../docs/captures/photos").listFiles { file -> file.extension == "jpg" }!!.associate {
                it.name to ImageIO.read(it)
            }
        assertEquals(7, real.size)
        val good = photo("good").copy(fileSize = 1_500_000)
        // Days later, without its camera.
        val poor = photo("poor", 400_000.0).copy(fileSize = 96_000, camera = null)
        for ((name, image) in real) {
            val original = shot(good, raster(image))
            for ((width, quality) in listOf(900 to 0.1f, 640 to 0.1f, 320 to 0.3f)) {
                val copy = shot(poor, sent(image, width, quality))
                assertFalse("$name $width", Grouping.isOther(original.fingerprint, copy.fingerprint))
                assertTrue("$name $width", Grouping.isPoorCopy(original, copy))
            }
            for ((other, scene) in real - name) {
                assertFalse("$name $other", Grouping.isPoorCopy(original, shot(poor, raster(scene))))
            }
        }
    }

    @Test
    fun `the poor file is not the one that stays, however large it is`() {
        val good = photo("good", width = 2000, height = 1500).copy(fileSize = 1_500_000, camera = null)
        val poor = photo("poor").copy(fileSize = 96_000, isFavorite = true)
        assertEquals("good", Ranking.bestCopy(listOf(poor, good)).id)
        val light = photo("light").copy(fileSize = 1_200_000)
        assertEquals("more to see, and heavy enough", "light", Ranking.bestCopy(listOf(light, good)).id)
        assertEquals("the size is not known", "light", Ranking.bestCopy(listOf(light.copy(fileSize = 0), good)).id)
        val advice = Ranking().advise(listOf(poor, good).map { shot(it, picture(1)) })
        assertEquals("a favorite stays too", setOf("good", "poor"), advice.chosen)
    }

    @Test
    fun `the search of the copies leaves the bursts out`() {
        val hash = hash()
        val (a, sent) = library(listOf(hash, hash)).map { it.copy(fileSize = 1_500_000) }
        val burst = a.copy(id = "burst", fileName = "burst.jpg", takenAt = a.takenAt + 500)
        val poor = sent.copy(id = "poor", camera = "camera", fileSize = 96_000)

        fun found(vararg photos: Photo) =
            Candidates.copies(photos.toList()).map { group -> group.map { it.id }.toSet() }
        assertEquals(emptyList<Set<String>>(), found(a, burst))
        assertEquals("compressed again, with its camera and its size", listOf(setOf("p0", "poor")), found(a, poor))
        val far = poor.copy(thumbHash = ThumbHash.parse(hash.copyOf().also { it[0] = (it[0] - 20).toByte() }))
        assertEquals(emptyList<Set<String>>(), found(a, far))
        val group = listOf(a, far, burst).map { it.copy(serverGroup = "g") }
        assertEquals("the server knows better", listOf(setOf("p0", "poor", "burst")), found(*group.toTypedArray()))
        assertEquals(emptyList<Set<String>>(), found(a, poor.copy(isStacked = true)))
    }

    private companion object {
        const val ORIGINALS = 1500
    }
}
