package co.milcent.florilege.immich

import co.milcent.florilege.engine.Raster
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.time.Instant
import java.time.LocalDate
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

/** The order of things, on a small pretend server whose second page can be held back. */
class SimulationTest {
    private val secondPage = CountDownLatch(1)

    @Volatile
    private var person = ""

    /** Brightness of the thumbhash; none by default. */
    @Volatile
    private var hashOf: ((String) -> Int)? = null

    /** What the server takes for one photo. */
    @Volatile
    private var twins = "[]"

    @Volatile
    private var photosOfPerson = 12
    private val threads = Executors.newCachedThreadPool()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

    /** Name, day, second: the name starts with the subject of the photo. */
    private val first =
        listOf("cat1" to at(9, 2), "cat2" to at(9, 0), "dog1" to at(8, 2), "dog2" to at(8, 0)) +
            listOf("her1" to at(7, 2), "her2" to at(7, 0), "sea1" to at(5, 2))
    private val second =
        listOf("sea2" to at(5, 0), "car1" to at(4, 2), "car2" to at(4, 0)) +
            listOf("owl1" to at(3, 6), "owl2" to at(3, 4), "owl3" to at(3, 2)) +
            listOf("cat3" to at(2, 9), "dog3" to at(2, 0))

    private fun at(
        day: Int,
        second: Int,
    ) = Instant.parse("2026-01-0${day}T10:00:0${second}Z")

    init {
        server.executor = threads
        server.createContext("/api/") { exchange ->
            val body = exchange.requestBody.readBytes().decodeToString()
            val answer =
                when {
                    exchange.requestURI.path.endsWith("search/random") -> {
                        "[${item("owl2", at(3, 4))}]"
                    }

                    exchange.requestURI.path.endsWith("faces") -> {
                        FACE.replace("\"person\":{", "\"person\":{$person")
                    }

                    exchange.requestURI.path.endsWith("duplicates") -> {
                        twins
                    }

                    exchange.requestURI.path.endsWith("search/statistics") -> {
                        """{"total":$photosOfPerson}"""
                    }

                    !exchange.requestURI.path.endsWith("search/metadata") -> {
                        "[]"
                    }

                    "gte" in body -> {
                        page(first, null)
                    }

                    "takenAt" in body -> {
                        page(second.takeLast(6), null)
                    }

                    "next" in body -> {
                        secondPage.await(20, TimeUnit.SECONDS)
                        page(second, null)
                    }

                    else -> {
                        page(first, "next")
                    }
                }.encodeToByteArray()
            exchange.sendResponseHeaders(200, answer.size.toLong())
            exchange.responseBody.use { it.write(answer) }
        }
        server.start()
    }

    @After
    fun stop() {
        secondPage.countDown()
        server.stop(0)
        threads.shutdownNow()
    }

    private fun page(
        photos: List<Pair<String, Instant>>,
        next: String?,
    ): String {
        val items =
            photos.joinToString(",") { (name, time) -> item(name, time) }
        return """{"assets":{"items":[$items],"nextCursor":${next?.let { "\"$it\"" }}}}"""
    }

    private fun item(
        name: String,
        time: Instant,
    ) = """{"id":"$name","ownerId":"${if (name.startsWith(
            "her",
        )
    ) {
        "partner"
    } else {
        "me"
    }}","originalFileName":"$name.jpg","localDateTime":"$time",""" +
        """"fileCreatedAt":"$time","width":80,"height":60${hash(name)}}"""

    private fun hash(name: String): String {
        val light = hashOf?.invoke(name) ?: return ""
        val bytes = ByteArray(25) { 0x77 }.also { it[0] = light.toByte() }
        return ""","thumbhash":"${Base64.getEncoder().encodeToString(bytes)}""""
    }

    /** Large random patches: alike for one subject, unlike for two. */
    private fun picture(id: String): Raster {
        val random = Random(id.take(3).hashCode())
        val patches = IntArray(48) { random.nextInt(0x1000000) or (0xFF shl 24) }
        return Raster(80, 60, IntArray(80 * 60) { patches[it / 80 / 10 * 8 + it % 80 / 10] })
    }

    /** Early January is recent on 5 April, except the first 4 days. */
    private val simulation = simulation()

    private fun simulation(
        selection: Selection? = null,
        pictures: PictureReader = PictureReader(::picture),
        pace: Pace = object : Pace {},
        onFace: () -> Unit = {},
    ) = Simulation(
        ImmichSource(ImmichApi("http://127.0.0.1:${server.address.port}"), "me"),
        pictures,
        { _, _ ->
            onFace()
            null
        },
        pace,
        selection,
        now = { Instant.parse("2026-04-05T00:00:00Z").toEpochMilli() },
    )

    @Test
    fun `only the photos of a scene have their faces read`() =
        runBlocking {
            secondPage.countDown()
            val faces = AtomicInteger()
            val found = simulation(onFace = { faces.incrementAndGet() }).run(Order.RECENT).toList()
            assertTrue("some photos have no scene", found.any { it.scenes.isEmpty() })
            assertEquals(found.flatMap { it.names() }.sumOf { it.size }, faces.get())
        }

    @Test
    fun `somebody with a name and few photos has more of them kept`() =
        runBlocking {
            secondPage.countDown()

            fun kept(scenes: List<Compared>) =
                scenes
                    .flatMap { it.scenes }
                    .single { scene -> scene.photos.any { it.id == "dog1" } }
                    .chosen.size
            assertEquals("a stranger", 1, kept(simulation().run(Order.RECENT).toList()))
            person = """"name":"Jeanne","""
            assertEquals("seldom seen", 2, kept(simulation().run(Order.RECENT).toList()))
            photosOfPerson = 400
            assertEquals("often seen", 1, kept(simulation().run(Order.RECENT).toList()))
        }

    @Test
    fun `only the days that were chosen`() =
        runBlocking {
            secondPage.countDown()
            val days = Selection.of(LocalDate.of(2026, 1, 8), LocalDate.of(2026, 1, 9))
            val found = simulation(days).run(Order.SURPRISE).toList().flatMap { it.names() }
            assertEquals(setOf(setOf("cat1", "cat2"), setOf("dog1", "dog2")), found.toSet())
        }

    @Test
    fun `a mistake on one photo does not stop the others`() =
        runBlocking {
            secondPage.countDown()
            val broken = PictureReader { if (it == "cat1") error("odd photo") else picture(it) }
            val found = simulation(pictures = broken).run(Order.RECENT).toList()
            val left = found.single { it.mistake != null }
            assertTrue("cat1" in left.photoIds && !left.allRead && left.scenes.isEmpty())
            assertTrue(setOf("dog1", "dog2") in found.flatMap { it.names() })
        }

    @Test
    fun `few pictures are in memory at once, and running out of it does not stop the others`() =
        runBlocking {
            secondPage.countDown()
            val now = AtomicInteger()
            val most = AtomicInteger()
            val pictures =
                PictureReader { id ->
                    most.accumulateAndGet(now.incrementAndGet(), ::maxOf)
                    Thread.sleep(20)
                    now.decrementAndGet()
                    if (id == "cat1") throw OutOfMemoryError("too large") else picture(id)
                }
            val found = simulation(pictures = pictures).run(Order.RECENT).toList()
            assertTrue("$most at once", most.get() in 2..3)
            assertTrue("cat1" in found.single { it.mistake != null }.photoIds)
            assertTrue(setOf("dog1", "dog2") in found.flatMap { it.names() })
        }

    @Test
    fun `out of sight, nothing is read, and the work goes on after`() =
        runBlocking {
            secondPage.countDown()
            val visible = MutableStateFlow(false)
            val read = AtomicInteger()
            val pace =
                object : Pace {
                    override suspend fun awake() {
                        visible.first { it }
                    }
                }
            val pictures =
                PictureReader {
                    read.incrementAndGet()
                    picture(it)
                }
            val found = async { simulation(pictures = pictures, pace = pace).run(Order.RECENT).toList() }
            delay(300)
            assertEquals(0, read.get())
            visible.value = true
            assertTrue(found.await().any { it.scenes.isNotEmpty() })
        }

    private fun Compared.names() = scenes.map { scene -> scene.photos.map { it.id }.toSet() }

    @Test
    fun `the first scenes come before the whole library is listed`() =
        runBlocking {
            val early =
                simulation
                    .run(Order.RECENT)
                    .onEach {
                        // Without the first scenes this never opens, and the last ones come 20 seconds late.
                        if (it.scenes.isNotEmpty() && it.listed == MINE) secondPage.countDown()
                    }.toList()
            assertEquals(MINE, early.first().listed)
            val scenes = early.flatMap { it.names() }
            assertTrue(setOf("cat1", "cat2") in scenes)
            assertTrue(setOf("dog1", "dog2") in scenes)
            // Cut by the page: proposed whole, once the second half is there.
            assertTrue(setOf("sea1", "sea2") in scenes)
            assertTrue(setOf("car1", "car2") in scenes)
            assertEquals("no photo is proposed twice", scenes.flatten().size, scenes.flatten().toSet().size)
        }

    private fun twins(tag: String = "") =
        listOf(
            "owl2" to at(3, 4),
            "owl3" to at(3, 2),
        ).joinToString(",", "[{\"duplicateId\":\"g\",\"assets\":[", "]}]") {
            item(it.first, it.second).dropLast(1) + ""","tags":[$tag]}"""
        }

    @Test
    fun `what the server takes for look-alikes comes before the list, with the whole burst`() =
        runBlocking {
            twins = twins()
            val known = first.map { it.first }.toSet()
            val found =
                simulation
                    .run(Order.RECENT, answered = known::contains)
                    // Without this head start it never opens, and the scene comes 20 seconds late.
                    .onEach { if (it.scenes.isNotEmpty()) secondPage.countDown() }
                    .toList()
            val start = found.first { it.scenes.isNotEmpty() }
            assertEquals("the server missed one", setOf("owl1", "owl2", "owl3"), start.names().single())
            assertTrue("before the end of the listing", start.listed < MINE + second.size)
            val scenes = found.flatMap { it.names() }
            assertEquals("no photo is proposed twice", scenes.flatten().size, scenes.flatten().toSet().size)
        }

    @Test
    fun `no head start where everything is known or sorted`() {
        fun places(
            text: String,
            isKnown: (String) -> Boolean = { false },
        ): Int {
            twins = text
            val source = ImmichSource(ImmichApi("http://127.0.0.1:${server.address.port}"), "me")
            return source.promising(isKnown = isKnown).count()
        }
        assertEquals(1, places(twins()))
        assertEquals("answered", 0, places(twins()) { it in setOf("owl2", "owl3") })
        assertEquals("sorted", 0, places(twins("""{"id":"t","value":"${Trash.TAG}"}""")))
        assertEquals("of a partner", 0, places(twins().replace("\"me\"", "\"partner\"")))
    }

    @Test
    fun `an odd answer about look-alikes does not stop the listing`() =
        runBlocking {
            secondPage.countDown()
            twins = "oops"
            assertEquals(
                5,
                simulation
                    .run(Order.RECENT)
                    .toList()
                    .flatMap { it.names() }
                    .size,
            )
        }

    @Test
    fun `what was answered or compared does not come back`() =
        runBlocking {
            secondPage.countDown()
            val found =
                simulation
                    .run(
                        Order.RECENT,
                        answered = setOf("cat1", "cat2")::contains,
                        compared = setOf("dog1", "dog2")::contains,
                    ).toList()
            val photos = found.flatMap { it.photoIds }
            assertTrue(photos.none { it in setOf("cat1", "cat2", "dog1", "dog2") })
            assertTrue(setOf("sea1", "sea2") in found.flatMap { it.names() })
        }

    @Test
    fun `the recent photos come first, then the largest groups`() =
        runBlocking {
            secondPage.countDown()
            val scenes = simulation.run(Order.RECENT).toList().flatMap { it.names() }
            // Nothing from the partner, whose photos the server lists too.
            assertEquals(listOf("cat", "dog", "sea", "owl", "car"), scenes.map { it.first().take(3) })
        }

    @Test
    fun `what looks alike comes before what only shares its time`() =
        runBlocking {
            secondPage.countDown()
            // The subject gives the color of the thumbhash; the two cats have nothing in common.
            hashOf = { name -> if (name == "cat1") 8 else 40 }
            val order = simulation.run(Order.RECENT).toList().map { it.photoIds.first().take(3) }
            assertEquals("cat", order.last())
        }

    @Test
    fun `a surprise starts anywhere, before the library is listed`() =
        runBlocking {
            val found =
                simulation
                    .run(Order.SURPRISE)
                    .onEach { if (it.scenes.isNotEmpty()) secondPage.countDown() }
                    .toList()
            assertEquals("found around the random photo", setOf("owl1", "owl2", "owl3"), found.first().names().single())
            assertTrue("found before the end of the listing", found.first().listed < MINE + second.size)
            val scenes = found.flatMap { it.names() }
            assertEquals(5, scenes.size)
            assertEquals(5, scenes.toSet().size)
        }

    @Test
    fun `the whole library is given once, without the partner`() =
        runBlocking {
            secondPage.countDown()
            val listed = mutableListOf<Set<String>>()
            simulation.run(Order.RECENT, onListed = { listed += it.map { photo -> photo.id }.toSet() }).toList()
            assertEquals((first + second).map { it.first }.filter { !it.startsWith("her") }.toSet(), listed.single())
        }

    private companion object {
        const val FACE =
            """[{"boundingBoxX1":20,"boundingBoxY1":15,"boundingBoxX2":50,"boundingBoxY2":45,""" +
                """"imageWidth":80,"imageHeight":60,"person":{"id":"p"}}]"""

        /** Photos of the first page that are ours. */
        const val MINE = 5
    }
}
