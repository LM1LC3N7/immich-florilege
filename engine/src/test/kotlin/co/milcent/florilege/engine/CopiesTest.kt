package co.milcent.florilege.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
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
            Photo("p$i", "IMG_$i.jpg", i * 86_400_000L, 4000, 3000, thumbHash = ThumbHash.parse(bytes)!!)
        }

    @Test
    fun `the same copies as by comparing each photo with all the others`() {
        val hashes = List(1500) { hash() }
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
                if (kotlin.math.abs(a.brightness - b.brightness) < 1.5f / 63 && a.distance(b) <= 0.12) links.union(i, j)
            }
        }
        val expected =
            photos.indices
                .groupBy(links::find)
                .values
                .filter { it.size > 1 }
        assertTrue(expected.size > 200)
        assertEquals(
            expected.map { group -> group.map { "p$it" }.toSet() }.toSet(),
            Candidates.find(photos).map { group -> group.map { it.id }.toSet() }.toSet(),
        )
    }

    @Test(timeout = 20_000)
    fun `a library of 55 000 photos`() {
        val photos = library(List(55_000) { hash() })
        val start = System.nanoTime()
        Candidates.find(photos)
        println("55 000 photos: ${(System.nanoTime() - start) / 1_000_000} ms")
    }
}
