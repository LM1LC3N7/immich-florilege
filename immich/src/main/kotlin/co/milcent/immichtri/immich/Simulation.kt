package co.milcent.immichtri.immich

import co.milcent.immichtri.engine.Advice
import co.milcent.immichtri.engine.Candidates
import co.milcent.immichtri.engine.Composition
import co.milcent.immichtri.engine.Difference
import co.milcent.immichtri.engine.FaceReader
import co.milcent.immichtri.engine.Fingerprint
import co.milcent.immichtri.engine.Grouping
import co.milcent.immichtri.engine.Photo
import co.milcent.immichtri.engine.Quality
import co.milcent.immichtri.engine.Ranking
import co.milcent.immichtri.engine.Raster
import co.milcent.immichtri.engine.Shot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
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
    private val api: ImmichApi,
    /** The library may show the photos of a partner too: they are not ours to sort. */
    private val userId: String,
    private val pictures: PictureReader,
    private val faceReader: FaceReader,
    private val pace: Pace = object : Pace {},
    /** Null for the whole library. */
    private val selection: Selection? = null,
    private val ranking: Ranking = Ranking(),
    private val random: Random = Random.Default,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** What is known of the library: runs of consecutive photos, then a single one with everything. */
    private class Library(
        val runs: List<List<Photo>> = emptyList(),
        val complete: Boolean = false,
        val size: Int = runs.sumOf { it.size },
    ) {
        /** Once the groups are made: 100 000 photos would take the memory that the comparisons need. */
        fun emptied() = Library(emptyList(), complete, size)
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
                launch(Dispatchers.IO) { list(library, order, onListed) }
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
    ) = coroutineScope {
        // Sorted already, maybe from another phone or before the app was installed again.
        val sorted = known { api.findTag(Trash.TAG) }
        // A selection is short: no need to dip into it.
        if (order == Order.SURPRISE && selection == null) {
            library.value = Library(api.randomPhotos(userId, DIPS, DIP_SIZE, sorted).map(::usable))
        }
        val duplicates = async { api.duplicates() }
        var photos = emptyList<Photo>()
        var cursor: String? = null
        do {
            pace.awake()
            val page = api.photos(cursor, sorted, selection)
            photos = photos + usable(page.items)
            cursor = page.nextCursor
            if (cursor != null && order == Order.RECENT) library.value = Library(listOf(photos))
        } while (cursor != null)
        val serverGroups =
            duplicates.await().flatMap { group -> group.assets.map { it.id to group.duplicateId } }.toMap()
        onListed(photos)
        library.value =
            Library(
                listOf(
                    photos.map { photo ->
                        serverGroups[photo.id]?.let { photo.copy(serverGroup = it) } ?: photo
                    },
                ),
                complete = true,
            )
    }

    private fun usable(assets: List<Asset>) =
        assets
            .filter { it.ownerId == userId && !it.isTrashed && !it.isOffline && it.hasDate }
            .map { it.toPhoto() }
            .filter {
                selection?.holds(it) !=
                    false
            }

    private fun groups(
        library: Library,
        order: Order,
    ): List<List<Photo>> {
        val groups =
            library.runs.filter { it.isNotEmpty() }.flatMap { run ->
                // A run may stop in the middle of a burst: a group at its end waits for the full list. The
                // latest photo is a real end when the listing starts from there.
                val from = if (library.complete) Long.MIN_VALUE else run.minOf { it.takenAt } + Candidates.SCENE_GAP
                val to =
                    if (library.complete || order == Order.RECENT) {
                        Long.MAX_VALUE
                    } else {
                        run.maxOf { it.takenAt } - Candidates.SCENE_GAP
                    }
                Candidates.find(run).filter { group -> group.all { it.takenAt in from..to } }
            }
        return when (order) {
            Order.SURPRISE -> {
                groups.shuffled(random)
            }

            Order.RECENT -> {
                val recent = now() - RECENT
                val (latest, older) = groups.sortedByDescending(::date).partition { date(it) >= recent }
                // While listing, the older ones are not all there: the largest come once they are.
                latest + if (library.complete) older.sortedByDescending { it.size } else older
            }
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
                    scenes = scenes.map { scene -> ranking.advise(scene.map { readFaces(it) }.map(::known)) },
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
        val albums = known { api.albums(shot.photo.id) }.orEmpty()
        return shot.of(shot.photo.copy(albums = albums, isRare = isRare(shot)))
    }

    private fun isRare(shot: Shot) =
        shot.faces.mapNotNull { it.personId }.filter { it in named }.any { person ->
            val count = photosOf[person] ?: known { api.countPerson(person) }?.also { photosOf[person] = it }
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
        val found = optional { api.faces(photo.id) }
        found.mapNotNull { it.person }.filterNot { it.name.isNullOrBlank() }.forEach { named += it.id }
        val faces = found.mapNotNull { it.toBox() }
        val text = optional { api.text(photo.id) }.joinToString(" ") { it.text }
        return withPixels(photo) { image ->
            Shot(
                photo = photo,
                fingerprint = Fingerprint.of(image),
                quality = Quality.of(image),
                faces = faces,
                text = text,
                composition = Composition.of(image),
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
