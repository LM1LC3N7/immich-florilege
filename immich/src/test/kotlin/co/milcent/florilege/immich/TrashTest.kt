package co.milcent.florilege.immich

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetSocketAddress

/** The only code that removes anything: each way to lose a photo has its test. */
class TrashTest {
    private class Stored(
        var owner: String = "me",
        var trashed: Boolean = false,
        var favorite: Boolean = false,
        var rating: Int? = null,
        var caption: String = "",
        var isStacked: Boolean = false,
        val tags: MutableSet<String> = HashSet(),
        val albums: MutableSet<String> = HashSet(),
    )

    private val photos = listOf("a", "b", "c", "d").associateWith { Stored() }.toMutableMap()
    private val calls = ArrayList<String>()
    private val bodies = ArrayList<String>()
    private var features = """{"trash":true}"""
    private var days = 30

    /** Calls to answer with an error, once each. */
    private val failures = HashMap<String, Int>()

    /** Calls that are done, but whose answer is lost, once each. */
    private val losses = HashSet<String>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val trash =
        Trash(ImmichApi("http://127.0.0.1:${server.address.port}", Credential.ApiKey("key")), "me")

    init {
        server.createContext("/api/") { exchange ->
            val body = exchange.requestBody.readBytes().decodeToString()
            val path = exchange.requestURI.toString().removePrefix("/api/")
            val call = "${exchange.requestMethod} $path"
            calls += call
            bodies += body
            val ids =
                Regex(
                    "\"ids\":\\[(.*?)]",
                ).find(body)?.groupValues?.get(1).orEmpty().split(",").map { it.trim('"') }
            val given = failures.remove(call)?.let { it to "" } ?: answer(call, ids)
            val (status, answer) = if (losses.remove(call)) 504 to "" else given
            val bytes = answer.encodeToByteArray()
            exchange.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
    }

    @After
    fun stop() = server.stop(0)

    /** As the real 4.0.1 does: one unknown photo and the whole call is refused. */
    private fun answer(
        call: String,
        ids: List<String>,
    ): Pair<Int, String> {
        val found = ids.mapNotNull { photos[it] }
        val refused = 400 to """{"message":"Not found or no access"}"""
        return when {
            call == "GET server/features" -> {
                200 to features
            }

            call == "GET server/config" -> {
                200 to """{"trashDays":$days}"""
            }

            call == "GET tags" -> {
                200 to """[{"id":"t","value":"Florilège"},{"id":"old","value":"Tri photos"},{"id":"x","value":"Mer"}]"""
            }

            call == "PUT tags" -> {
                200 to """[{"id":"t","value":"Florilège"}]"""
            }

            call == "PUT tags/t/assets" -> {
                200 to "[]".also { found.forEach { it.tags += "t" } }
            }

            call == "DELETE tags/t/assets" || call == "DELETE tags/old/assets" -> {
                200 to "[]".also { found.forEach { it.tags -= call.split("/")[1] } }
            }

            call == "DELETE assets" && found.size < ids.size -> {
                refused
            }

            call == "DELETE assets" -> {
                204 to "".also { found.forEach { it.trashed = true } }
            }

            call == "POST trash/restore/assets" && found.size < ids.size -> {
                refused
            }

            call == "POST trash/restore/assets" -> {
                200 to "{}".also { found.forEach { it.trashed = false } }
            }

            call.startsWith("GET albums?assetId=") -> {
                200 to albums(call.substringAfter('='))
            }

            call.startsWith("PUT albums/") -> {
                200 to "[]".also { found.forEach { it.albums += call.split("/")[1] } }
            }

            call.startsWith("GET assets/") -> {
                photos[call.substringAfterLast('/')]?.let { 200 to json(call, it) }
                    ?: refused
            }

            else -> {
                404 to ""
            }
        }
    }

    private fun albums(id: String) = photos.getValue(id).albums.joinToString(",", "[", "]") { """{"id":"$it"}""" }

    private fun json(
        call: String,
        photo: Stored,
    ) = """{"id":"${call.substringAfterLast('/')}","ownerId":"${photo.owner}","originalFileName":"x.jpg",""" +
        """"localDateTime":"2026-01-01T10:00:00Z","isTrashed":${photo.trashed},"isFavorite":${photo.favorite},""" +
        """"stack":${if (photo.isStacked) """{"id":"s"}""" else null},"exifInfo":{"rating":${photo.rating},""" +
        """"description":"${photo.caption}"}}"""

    private fun gone() = photos.filterValues { it.trashed }.keys

    private fun tagged() = photos.filterValues { it.tags.isNotEmpty() }.keys

    @Test
    fun `the kept photo is tagged, the others go to the trash, never for good`() {
        assertEquals(setOf("b", "c"), trash.apply(Decision(setOf("a"), setOf("b", "c"))).trashed)
        assertEquals(setOf("b", "c"), gone())
        assertEquals(setOf("a"), tagged())
        assertTrue(calls.indexOf("PUT tags/t/assets") < calls.indexOf("DELETE assets"))
        assertEquals("""{"ids":["b","c"],"force":false}""", bodies[calls.indexOf("DELETE assets")])
    }

    @Test
    fun `nothing is removed when the server has no trash`() {
        features = """{"trash":false}"""
        assertThrows(TrashOffException::class.java) { trash.apply(Decision(setOf("a"), setOf("b"))) }
        features = "{}"
        assertThrows(TrashOffException::class.java) { trash.apply(Decision(setOf("a"), setOf("b"))) }
        features = """{"trash":true}"""
        days = 0
        assertThrows(TrashOffException::class.java) { trash.apply(Decision(setOf("a"), setOf("b"))) }
        assertTrue(calls.none { it.startsWith("DELETE") || it.startsWith("PUT") })
    }

    @Test
    fun `a scene stays whole when the photo to keep is gone, or is no longer hers`() {
        photos.getValue("a").trashed = true
        assertEquals(Applied(spared = 1), trash.apply(Decision(setOf("a"), setOf("b"))))
        photos.remove("a")
        assertEquals(Applied(spared = 1), trash.apply(Decision(setOf("a"), setOf("b"))))
        photos["a"] = Stored(owner = "partner")
        assertEquals(Applied(spared = 1), trash.apply(Decision(setOf("a"), setOf("b"))))
        assertEquals(emptySet<String>(), gone())
    }

    @Test
    fun `the photos of a partner and those that became dear are left alone`() {
        photos.getValue("b").favorite = true
        photos.getValue("c").rating = 4
        photos.getValue("d").owner = "partner"
        assertEquals(Applied(spared = 2), trash.apply(Decision(setOf("a"), setOf("b", "c", "d"))))
        assertEquals(emptySet<String>(), gone())
        // Sorted all the same: not to be proposed again.
        assertEquals(setOf("a", "b", "c"), tagged())
    }

    @Test
    fun `a stack made by hand stays whole, and is not proposed again`() {
        photos.getValue("b").isStacked = true
        val decision = Decision(setOf("a"), setOf("b", "c"))
        assertEquals(Applied(setOf("c"), spared = 1), trash.apply(decision))
        assertEquals(setOf("c"), gone())
        assertEquals(setOf("a", "b"), tagged())
        trash.undo(decision)
        assertEquals(emptySet<String>(), gone() + tagged())
        photos.getValue("a").isStacked = true
        assertEquals("a kept one may be in a stack", setOf("c"), trash.apply(decision).trashed)
    }

    @Test
    fun `a photo with a caption stays, unless the camera wrote it`() {
        photos.getValue("b").caption = "Le premier vélo de Paul"
        photos.getValue("c").caption = "SONY DSC"
        assertEquals(Applied(setOf("c"), spared = 1), trash.apply(Decision(setOf("a"), setOf("b", "c"))))
    }

    /** The photo that was to stay went too: nothing tells that this answer sent the other one there. */
    @Test
    fun `what is in the trash already counts, unless nothing would be left`() {
        photos.getValue("b").trashed = true
        assertEquals(Applied(setOf("b", "c")), trash.apply(Decision(setOf("a"), setOf("b", "c"))))
        assertEquals(Applied(setOf("b")), trash.apply(Decision(setOf("a"), setOf("b"))))
        photos.getValue("a").trashed = true
        assertEquals(Applied(), trash.apply(Decision(setOf("a"), setOf("b"))))
        photos.getValue("b").owner = "partner"
        assertEquals(Applied(), trash.apply(Decision(emptySet(), setOf("b"))))
    }

    @Test
    fun `a photo gone in the meantime does not hold back the others`() {
        photos.remove("b")
        assertEquals(setOf("c"), trash.apply(Decision(setOf("a"), setOf("b", "c"))).trashed)
    }

    @Test
    fun `keeping none is a choice too`() {
        assertEquals(setOf("a", "b"), trash.apply(Decision(emptySet(), setOf("a", "b"))).trashed)
        assertTrue(calls.none { it.startsWith("PUT") })
    }

    @Test
    fun `the kept photo takes the place of the others in their albums`() {
        photos.getValue("b").albums += listOf("holidays", "both")
        photos.getValue("a").albums += "both"
        trash.apply(Decision(setOf("a"), setOf("b")))
        assertEquals(setOf("holidays", "both"), photos.getValue("a").albums)
        assertEquals(setOf("b"), gone())
        assertTrue("PUT albums/both/assets" !in calls)
    }

    @Test
    fun `a photo stays when the album of somebody else does not take the kept one`() {
        photos.getValue("b").albums += "theirs"
        failures["PUT albums/theirs/assets"] = 400
        val done = trash.apply(Decision(setOf("a"), setOf("b", "c")))
        assertEquals(setOf("c"), gone())
        assertEquals(setOf("a", "b"), tagged())
        assertEquals(Applied(setOf("c"), 1), done)
    }

    @Test
    fun `nothing is removed while an album cannot take the kept photo`() {
        for (status in listOf(401, 429, 500, 503)) {
            photos.getValue("a").albums.clear()
            photos.getValue("b").albums += "holidays"
            failures["PUT albums/holidays/assets"] = status
            assertThrows(ImmichException::class.java) { trash.apply(Decision(setOf("a"), setOf("b"))) }
            assertEquals("$status", emptySet<String>(), gone())
        }
        trash.apply(Decision(setOf("a"), setOf("b")))
        assertEquals(setOf("holidays"), photos.getValue("a").albums)
        assertEquals(setOf("b"), gone())
    }

    @Test
    fun `a decision cut anywhere can be done again`() {
        val decision = Decision(setOf("a"), setOf("b", "c"))
        photos.getValue("b").albums += "holidays"
        trash.apply(decision)
        val steps = calls.distinct()
        for ((step, isDone) in steps.flatMap { listOf(it to false, it to true) }) {
            photos.values.forEach {
                it.trashed = false
                it.tags.clear()
                it.albums.clear()
            }
            photos.getValue("b").albums += "holidays"
            if (isDone) losses += step else failures[step] = 503
            val done =
                try {
                    trash.apply(decision)
                } catch (_: IOException) {
                    trash.apply(decision)
                }
            assertEquals("$step: all of them are counted", Applied(setOf("b", "c")), done)
            assertEquals(step, setOf("b", "c"), gone())
            assertEquals(step, setOf("a"), tagged())
            assertEquals(step, setOf("holidays"), photos.getValue("a").albums)
        }
    }

    @Test
    fun `undone, everything is as before, even without a photo deleted for good`() {
        val decision = Decision(setOf("a"), setOf("b", "c"))
        trash.apply(decision)
        photos.remove("b")
        trash.undo(decision)
        assertEquals(emptySet<String>(), gone())
        assertEquals(emptySet<String>(), tagged())
    }

    @Test
    fun `putting a copy aside says nothing of the photo that stays`() {
        photos.getValue("b").albums += "holidays"
        val decision = Decision(setOf("a"), setOf("b"), sorts = false)
        assertEquals(Applied(setOf("b")), trash.apply(decision))
        assertEquals(setOf("b"), gone())
        assertEquals("not sorted by this", emptySet<String>(), tagged())
        assertEquals("in its place", setOf("holidays"), photos.getValue("a").albums)
        photos.getValue("a").tags += "t"
        trash.undo(decision)
        assertEquals(emptySet<String>(), gone())
        assertEquals("sorted by another answer", setOf("a"), tagged())
    }

    @Test
    fun `what was sorted under the older name of the app still counts, and can be undone`() {
        val api = ImmichApi("http://127.0.0.1:${server.address.port}", Credential.ApiKey("key"))
        assertEquals(listOf("t", "old"), api.sortedTags())
        photos.getValue("a").tags += "old"
        trash.undo(Decision(setOf("a"), emptySet()))
        assertEquals(emptySet<String>(), tagged())
    }

    @Test
    fun `one photo comes back alone, and is not proposed again`() {
        trash.apply(Decision(setOf("a"), setOf("b", "c")))
        assertEquals(listOf("c", "b"), trash.stillThere(listOf("c", "a", "b", "unknown")))
        trash.recover("c")
        assertEquals(setOf("b"), gone())
        assertEquals(setOf("a", "c"), tagged())
        photos.getValue("b").owner = "partner"
        assertEquals(emptyList<String>(), trash.stillThere(listOf("b", "c")))
    }
}
