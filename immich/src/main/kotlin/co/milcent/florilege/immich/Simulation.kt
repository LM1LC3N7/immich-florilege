package co.milcent.florilege.immich

import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.Candidates
import co.milcent.florilege.engine.Difference
import co.milcent.florilege.engine.FaceReader
import co.milcent.florilege.engine.Grouping
import co.milcent.florilege.engine.Measures
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.engine.Ranking
import co.milcent.florilege.engine.Raster
import co.milcent.florilege.engine.Shot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/** Gives the pixels of a preview; null for a format the device does not read. */
fun interface PictureReader {
    @Throws(IOException::class)
    fun read(photoId: String): Raster?

    /** The same picture, only large enough to rule things out. */
    @Throws(IOException::class)
    fun glance(photoId: String): Raster? = read(photoId)

    /** Downloads the picture without its pixels, which take a hundred times more memory. */
    @Throws(IOException::class)
    fun prepare(photoId: String) = Unit
}

enum class Order {
    /** The last months first, the latest at the top, then the scenes with the most look-alikes. */
    RECENT,

    /** Any year, in another order each time: old memories come back. */
    SURPRISE,
}

/** One group of candidates was looked at. */
class Compared(
    val photoIds: Set<String>,
    val scenes: List<Advice>,
    /** False when a photo could not be read: it may be readable next time. */
    val allRead: Boolean,
    /** Photos known so far. */
    val listed: Int,
    /** What went wrong, for the log: this group is left for another day. */
    val mistake: Throwable? = null,
    /** Why photos taken one after the other were not put together, for the log. */
    val apart: Map<Difference, Int> = emptyMap(),
)

/** Lets the phone rest: each call returns once it is time to work. */
interface Pace {
    /** The app is on screen. */
    suspend fun awake() = Unit

    /** More scenes are needed. */
    suspend fun hungry() = Unit
}

/**
 * Goes through the library and proposes, scene by scene. Only ever reads: what is decided goes through [Trash].
 *
 * The person must not wait for thousands of photos to be listed: the first page is enough to start, the
 * others arrive in the meantime.
 */
class Simulation(
    private val source: PhotoSource,
    private val pictures: PictureReader,
    private val faceReader: FaceReader,
    private val pace: Pace = object : Pace {},
    /** Null for the whole library. */
    private val selection: Selection? = null,
    private val ranking: Ranking = Ranking(),
    private val random: Random = Random.Default,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** What is known of the library: a few places of it, and the list that grows until it has everything. */
    private class Library(
        val places: List<Run> = emptyList(),
        val list: List<Photo> = emptyList(),
        val complete: Boolean = false,
        val size: Int = places.sumOf { it.photos.size } + list.size,
    ) {
        /** Once the groups are made: 100 000 photos would take the memory that the comparisons need. */
        fun emptied() = Library(complete = complete, size = size)
    }

    /** The groups that are quick to compare do not queue behind the large ones. */
    private val quick = Semaphore(QUICK_DOWNLOADS)
    private val large = Semaphore(LARGE_DOWNLOADS)

    /** People that somebody took the time to name: strangers in the background are seldom seen too. */
    private val named = ConcurrentHashMap.newKeySet<String>()
    private val photosOf = ConcurrentHashMap<String, Int>()

    /** Pixels of a tall screenshot: 18 MB, when Android gives the app 256 MB. */
    private val pixels = Semaphore(PICTURES_IN_MEMORY)

    /**
     * The photos that are [answered] are left out, and so are the groups made only of
     * [compared] photos. [onListed] gets the whole library, once.
     */
    fun run(
        order: Order,
        answered: (String) -> Boolean = { false },
        compared: (String) -> Boolean = { false },
        onListed: suspend (List<Photo>) -> Unit = {},
    ): Flow<Compared> =
        flow {
            coroutineScope {
                val library = MutableStateFlow(Library())
                launch(Dispatchers.IO) { list(library, order, onListed) { answered(it) || compared(it) } }
                val proposed = HashSet<String>()
                val done = HashSet<String>()
                var known = Library()
                while (!known.complete) {
                    known = library.first { it.complete || it.size > known.size }
                    val left =
                        withContext(Dispatchers.Default) {
                            left(groups(known, order), {
                                it in proposed ||
                                    answered(it)
                            }) { it in done || compared(it) }
                        }
                    if (known.complete) {
                        known = known.emptied()
                        library.value = known
                    }
                    val (small, big) = left.partition { it.size <= QUICK }
                    channelFlow {
                        // Now that the rest is known, there may be better to show.
                        val stop = { !known.complete && library.value.complete }
                        launch { lane(small, QUICK_AHEAD, quick, library, stop) }
                        // The large groups take many seconds: not before all the quick ones can be seen.
                        if (known.complete) launch { lane(big, 1, large, library, stop) }
                    }.buffer(Channel.RENDEZVOUS).collect { result ->
                        done += result.photoIds
                        result.scenes.forEach { scene -> proposed += scene.photos.map { it.id } }
                        emit(result)
                    }
                }
            }
        }

    /** What remains to compare. Two places of the library may overlap: a photo is only taken once. */
    private fun left(
        groups: List<List<Photo>>,
        isProposed: (String) -> Boolean,
        isDone: (String) -> Boolean,
    ): List<List<Photo>> {
        val taken = HashSet<String>()
        return groups.mapNotNull { group ->
            val left = group.filter { !isProposed(it.id) }
            if (left.size < 2 || left.all { isDone(it.id) } || left.any { it.id in taken }) {
                null
            } else {
                left.also { photos -> photos.forEach { taken += it.id } }
            }
        }
    }

    /** Compares [ahead] groups at a time, and gives them in their order. */
    private suspend fun ProducerScope<Compared>.lane(
        groups: List<List<Photo>>,
        ahead: Int,
        downloads: Semaphore,
        library: StateFlow<Library>,
        stop: () -> Boolean,
    ) {
        val pending = ArrayDeque<Deferred<Compared>>()
        for (group in groups) {
            pace.hungry()
            pace.awake()
            if (stop()) break
            if (pending.size == ahead) send(pending.removeFirst().await())
            pending += async { compare(group, downloads, library.value.size) }
        }
        pending.forEach { send(it.await()) }
    }

    private suspend fun list(
        library: MutableStateFlow<Library>,
        order: Order,
        onListed: suspend (List<Photo>) -> Unit,
        isKnown: (String) -> Boolean,
    ) = coroutineScope {
        // A selection is short: no need to dip into it.
        val ahead = if (selection == null) launch { lookAhead(library, order, isKnown) } else null
        if (order == Order.SURPRISE && selection == null) {
            val dips = source.dips(DIPS, DIP_SIZE)
            library.update { Library(it.places + dips) }
        }
        val copies = async { source.copies() }
        var photos = emptyList<Photo>()
        var cursor: String? = null
        do {
            pace.awake()
            // The calls block: nothing else would notice that nobody waits for the list any more.
            ensureActive()
            val page = source.photos(cursor, selection)
            photos = photos + page.photos.filter { selection?.holds(it) != false }
            cursor = page.next
            if (cursor != null && order == Order.RECENT) library.update { Library(it.places, photos) }
        } while (cursor != null)
        val groups = copies.await()
        onListed(photos)
        library.value =
            Library(
                list = photos.map { photo -> groups[photo.id]?.let { photo.copy(serverGroup = it) } ?: photo },
                complete = true,
            )
        ahead?.cancel()
    }

    /** Where the server already saw look-alikes: in a library half sorted, the first pages may hold nothing to choose. */
    private suspend fun lookAhead(
        library: MutableStateFlow<Library>,
        order: Order,
        isKnown: (String) -> Boolean,
    ) = try {
        for (place in source.promising(random.takeIf { order == Order.SURPRISE }, isKnown)) {
            pace.awake()
            library.update { if (it.complete) it else Library(it.places + place, it.list) }
            if (library.value.complete) break
        }
    } catch (e: IOException) {
        // Only a head start: the list goes through everything. It also tells of a lost network or a removed key.
        Unit
    }

    private fun groups(
        library: Library,
        order: Order,
    ): List<List<Photo>> {
        val groups =
            (library.places + Run(library.list)).filter { it.photos.isNotEmpty() }.flatMap { run ->
                // A run may stop in the middle of a burst: a group at its end waits for the full list.
                val from =
                    if (library.complete) Long.MIN_VALUE else run.photos.minOf { it.takenAt } + Candidates.SCENE_GAP
                val to = if (run.until == Long.MAX_VALUE) run.until else run.until - Candidates.SCENE_GAP
                Candidates.find(run.photos).filter { group -> group.all { it.takenAt in from..to } }
            }
        val sorted = sorted(groups, order, library.complete)
        // Most groups hold nothing to choose, and all of them do where somebody has already been: first those that promise.
        val (likely, others) = sorted.partition(Candidates::isLikely)
        return likely + others
    }

    private fun sorted(
        groups: List<List<Photo>>,
        order: Order,
        isComplete: Boolean,
    ): List<List<Photo>> =
        when (order) {
            Order.SURPRISE -> {
                groups.shuffled(random)
            }

            Order.RECENT -> {
                val recent = now() - RECENT
                val (latest, older) = groups.sortedByDescending(::date).partition { date(it) >= recent }
                // While listing, the older ones are not all there: the largest come once they are.
                latest + if (isComplete) older.sortedByDescending { it.size } else older
            }
        }

    private fun date(group: List<Photo>) = group.maxOf { it.takenAt }

    private suspend fun compare(
        group: List<Photo>,
        downloads: Semaphore,
        listed: Int,
    ): Compared =
        try {
            withContext(Dispatchers.IO) {
                val shots =
                    group.map { async { downloads.withPermit { measure(it) } } }.awaitAll().filterNotNull()
                val scenes = Grouping.scenes(shots).filter { it.size > 1 }
                Compared(
                    photoIds = group.mapTo(HashSet()) { it.id },
                    scenes =
                        scenes.map { scene ->
                            ranking.advise(Grouping.withSameFaces(scene).map { readFaces(it) }.map(::known))
                        },
                    allRead = shots.size == group.size,
                    listed = listed,
                    apart = Grouping.apart(shots),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            // A mistake of ours on one odd photo: the others must still be sorted, today and at the next start.
            leftOut(group, listed, e)
        } catch (e: OutOfMemoryError) {
            // Android refused one large array: what this group held is free again.
            leftOut(group, listed, e)
        }

    /** Only for the scenes: asking for each photo of the library would take too long. */
    private fun known(shot: Shot): Shot {
        val albums = known { source.albumsOf(shot.photo.id) }.orEmpty()
        return shot.of(shot.photo.copy(albums = albums, isRare = isRare(shot)))
    }

    private fun isRare(shot: Shot) =
        shot.faces.mapNotNull { it.personId }.filter { it in named }.any { person ->
            val count = photosOf[person] ?: known { source.countPerson(person) }?.also { photosOf[person] = it }
            count != null && count <= RARE
        }

    private fun leftOut(
        group: List<Photo>,
        listed: Int,
        cause: Throwable,
    ) = Compared(group.mapTo(HashSet()) { it.id }, emptyList(), allRead = false, listed, cause)

    private suspend fun readFaces(shot: Shot): Shot {
        if (shot.faces.isEmpty()) return shot
        pace.awake()
        // Still in memory most of the time. Keeping the pixels of a whole group would take far too much.
        return withPixels(shot.photo) { image ->
            // The model reads one face at a time.
            synchronized(faceReader) { shot.read(image, faceReader) }
        } ?: shot
    }

    /** Null for a photo that cannot be read. */
    private suspend fun <T> withPixels(
        photo: Photo,
        work: (Raster) -> T,
    ): T? =
        try {
            pictures.prepare(photo.id)
            pixels.withPermit { pictures.read(photo.id)?.let(work) }
        } catch (e: ImmichException) {
            if (e.status == 401 || e.status == 403) throw e
            null
        }

    /** A photo that cannot be read takes no part in the comparison, so nothing is proposed for it. */
    private suspend fun measure(photo: Photo): Shot? {
        pace.awake()
        val found = optional { source.faces(photo.id) }
        found.filter { it.isNamed }.mapNotNullTo(named) { it.box.personId }
        val text = optional { source.text(photo.id) }.joinToString(" ")
        val detailed = source.detailed(photo)
        return withPixels(photo) { image ->
            val measures = Measures.of(image)
            Shot(
                photo = detailed,
                fingerprint = measures.fingerprint,
                quality = measures.quality,
                faces = found.map { it.box },
                text = text,
                composition = measures.composition,
                isPaper = measures.isPaper,
            )
        }
    }

    /** Faces and text may be turned off on the server; a lost network still stops everything. */
    @Throws(IOException::class)
    private fun <T> optional(call: () -> List<T>): List<T> = known(call).orEmpty()

    /** Null for what the server does not give: a key made by an older version has fewer rights. */
    @Throws(IOException::class)
    private fun <T> known(call: () -> T): T? =
        try {
            call()
        } catch (e: ImmichException) {
            if (e.status == 401) throw e
            null
        }

    private companion object {
        /** Photos read at the same time. With the listing, no more than [ImmichApi] keeps open. */
        const val QUICK_DOWNLOADS = 4
        const val LARGE_DOWNLOADS = 2
        const val PICTURES_IN_MEMORY = 3

        /** Photos of a group that is quick to compare, and how many such groups at the same time. */
        const val QUICK = 5
        const val QUICK_AHEAD = 3

        /** Places of the library to start from in a random order, and photos read around each. */
        const val DIPS = 5
        const val DIP_SIZE = 100

        /** Photos of one person, in the whole library, that make each of them worth more. */
        const val RARE = 30

        /** Three months. */
        const val RECENT = 90 * 24 * 3_600_000L
    }
}
