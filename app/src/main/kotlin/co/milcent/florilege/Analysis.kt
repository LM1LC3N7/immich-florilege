package co.milcent.florilege

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.core.content.edit
import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.FaceReader
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.immich.Compared
import co.milcent.florilege.immich.CopySearch
import co.milcent.florilege.immich.ImmichException
import co.milcent.florilege.immich.Pace
import co.milcent.florilege.immich.PhotoSource
import co.milcent.florilege.immich.Simulation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Goes through the photos of the [library] with [Simulation], and adds the scenes found to those that wait. */
internal class Analysis(
    context: Context,
    private val scope: CoroutineScope,
    /** One write at a time. */
    private val writer: CoroutineScope,
    private val state: MutableStateFlow<UiState>,
    private val options: SharedPreferences,
    private val library: Library,
    private val answers: Answers,
    private val waiting: WaitingScenes,
    private val journal: Journal,
    private val pace: Pace,
    private val faces: () -> FaceReader,
    /** Null when nobody is signed in. */
    private val pictures: () -> Pictures?,
    /** The figures changed. */
    private val refresh: ((UiState) -> UiState) -> Unit,
    /** The key was removed in Immich. */
    private val onSignedOut: () -> Unit,
    /** The album of the selection was removed in Immich. */
    private val onAlbumGone: () -> Unit,
) {
    var job: Job? = null
        private set
    private var listedAt = 0L

    /** Photos compared without finding a scene. */
    private val compared = PhotoLog(File(context.filesDir, "compared-${AnswerStore.RULES}.log"))
    private val comparedInSelection = PhotoLog(File(context.filesDir, "compared-selection.log"))

    /** Pairs of photos that need no other look, see [CopySearch]. */
    private val pairs = PhotoLog(File(context.filesDir, "copies.log"))

    /** With an update, what waited is looked for again. */
    private val installedAt = installedAt(context).toLong()

    init {
        compared.add(answers.takeNothing())
    }

    /** Photos of the whole library compared for nothing. */
    val inVain: Int get() = compared.size

    /** New photos may have reached the library since it was listed. */
    val isOld: Boolean get() = SystemClock.elapsedRealtime() - listedAt > LISTING_AGE

    /** Again from the start: what was compared is known. */
    fun start() {
        job?.cancel()
        listedAt = SystemClock.elapsedRealtime()
        val previous = job
        job =
            scope.launch {
                previous?.cancelAndJoin()
                var rest = FIRST_REST
                // The network comes and goes: nobody should have to press a button for that.
                while (!analysed()) {
                    delay(rest)
                    pace.awake()
                    rest = minOf(rest * 2, LONGEST_REST)
                }
            }
    }

    fun cancel() {
        job?.cancel()
    }

    /** Another part of the library. */
    fun forgetSelection() = comparedInSelection.clear()

    fun clear() {
        compared.clear()
        comparedInSelection.clear()
        pairs.clear()
    }

    /** Several versions of one photo stay: they are not shown again. */
    fun keptCopies(kept: Set<String>) {
        pairs.add(kept.flatMap { a -> kept.filter { it != a }.map { CopySearch.pair(a, it) } })
        writer.launch { write(pairs) }
    }

    /** False when it is worth another try. */
    private suspend fun analysed(): Boolean {
        try {
            compare(library.source() ?: return true, pictures() ?: return true)
            state.update { it.copy(finished = true, connectionLost = false) }
            state.update { it.broughtBack() }
            return true
        } catch (e: ImmichException) {
            journal.log("Analysis stopped", e)
            if (e.status == 401) {
                onSignedOut()
                return true
            }
            if (e.status == 400 && state.value.selection?.album != null) {
                onAlbumGone()
                return true
            }
            state.update { it.copy(connectionLost = true) }
        } catch (e: IOException) {
            journal.log("Analysis stopped", e)
            state.update { it.copy(connectionLost = true) }
        }
        return false
    }

    private suspend fun compare(
        source: PhotoSource,
        pictures: Pictures,
    ) {
        val start = SystemClock.elapsedRealtime()
        // Loaded at the first face: most starts need none.
        val reader by lazy(faces)
        // For the log, so that a phone where this is slow can be told: read by one thread at a time.
        var faceCount = 0
        var faceTime = 0L
        val timed =
            FaceReader { image, box ->
                val before = SystemClock.elapsedRealtime()
                reader.read(image, box).also {
                    faceCount++
                    faceTime += SystemClock.elapsedRealtime() - before
                }
            }
        // Going through a library of 55 000 photos takes 40 seconds: not at each start when there is enough to do.
        val age = System.currentTimeMillis() - options.getLong(Stored.LISTED_AT, 0)
        val selection = state.value.selection
        if (selection == null && !library.isLocal && age in 0..LISTING_REST) pace.hungry()
        pace.awake()
        val known = waitingPhotos()
        val log = comparedNow()
        val isOver = MutableStateFlow(false)
        coroutineScope {
            // One list of the library at a time: the photos not sorted yet come first.
            val copies = launch(start = CoroutineStart.LAZY) { findCopies(source, pictures, isOver) }
            Simulation(source, pictures, timed, pace, selection)
                .run(state.value.order, { it in known || it in answers }, { it in log }) { photos ->
                    withContext(Dispatchers.Main) { onListed(photos) }
                    copies.start()
                }.collect {
                    val time = SystemClock.elapsedRealtime() - start
                    journal.note(
                        "$time ms: ${it.photoIds.size} compared, ${it.scenes.size} found, ${it.listed} listed, " +
                            "$faceCount faces in $faceTime ms, ${memory()} MB" +
                            (if (it.allRead) "" else ", some unreadable") +
                            it.apart.entries.joinToString("") { (why, count) -> ", $count apart: $why" },
                    )
                    it.mistake?.let { mistake -> journal.log("Group left out", mistake) }
                    onCompared(it)
                }
            isOver.value = true
        }
    }

    /**
     * What was sorted is gone through too, for a better version or a poorer one. Once a day, and mixed with the other scenes:
     * one in [EVERY], unless there is nothing else.
     */
    private suspend fun findCopies(
        source: PhotoSource,
        pictures: Pictures,
        isOver: StateFlow<Boolean>,
    ) {
        val last = options.getLong(Stored.COPIES_AT, 0)
        val isRecent = last > installedAt && System.currentTimeMillis() - last in 0..COPIES_REST
        if (isRecent || library.isLocal || state.value.selection != null) return
        val rare =
            object : Pace by pace {
                override suspend fun hungry() {
                    combine(state, isOver) { state, isOver ->
                        isOver ||
                            state.waiting.count { it.isCopies } * EVERY < maxOf(state.waiting.size, state.seriesSize)
                    }.first { it }
                    if (isOver.value) pace.hungry()
                }
            }
        var count = 0
        CopySearch(source, pictures, rare)
            .run({ it in pairs }, { answers.isSpare(it) || it in waitingPhotos() }) { ids ->
                withContext(Dispatchers.Main) {
                    removeGone {
                        it.isCopies &&
                            it.photos.any { photo ->
                                photo.id !in ids
                            }
                    }
                }
            }.collect { found ->
                pairs.add(found.cleared)
                writer.launch { write(pairs) }
                val there = waitingPhotos()
                val left = found.scenes.filterNot { answers.isDone(it) || it.photos.any { photo -> photo.id in there } }
                if (left.isEmpty()) return@collect
                count += left.size
                state.update { it.withCopies(left) }
                waiting.save()
            }
        journal.note("Copies: $count found")
        options.edit { putLong(Stored.COPIES_AT, System.currentTimeMillis()) }
    }

    /** What is alone in an album may have look-alikes outside of it: this says nothing of the whole library. */
    private fun comparedNow() = if (state.value.selection == null) compared else comparedInSelection

    private fun waitingPhotos(): Set<String> {
        val now = state.value
        return (now.waiting + now.later).flatMapTo(HashSet()) { scene -> scene.photos.map { it.id } }
    }

    /** What waits since the last time may hold photos that were removed in the meantime. */
    private fun onListed(photos: List<Photo>) {
        if (state.value.selection == null) {
            state.update { it.copy(leftovers = library.leftovers.size) }
            // Else they would be forgotten until the next listing.
            if (library.leftovers.isEmpty()) options.edit { putLong(Stored.LISTED_AT, System.currentTimeMillis()) }
        }
        val sized = answers.session.sized(photos)
        if (sized !== answers.session) {
            answers.save(sized)
            refresh { it }
        }
        val listed = photos.mapTo(HashSet()) { it.id }
        // Of the copies, some may be sorted already, and those are not listed.
        removeGone { scene -> !scene.isCopies && scene.photos.any { it.id !in listed } }
    }

    private fun removeGone(isGone: (Advice) -> Boolean) {
        val now = state.value
        val gone = (now.waiting + now.later).filterTo(HashSet(), isGone)
        if (gone.isEmpty()) return
        state.update {
            it.copy(
                waiting = it.waiting - gone,
                later = it.later - gone,
                changes = it.changes - gone.mapTo(HashSet()) { scene -> scene.key },
            )
        }
        waiting.save()
    }

    private fun onCompared(result: Compared) {
        val count = result.photoIds.size
        state.update {
            it.copy(
                connectionLost = false,
                looked = it.looked + count,
                lookedInVain = if (result.scenes.isEmpty()) it.lookedInVain + count else 0,
            )
        }
        if (result.scenes.isEmpty()) {
            if (result.allRead) {
                val log = comparedNow()
                log.add(result.photoIds)
                writer.launch { write(log) }
            }
            return
        }
        // The cleaning or the copies may have been quicker. A photo in two scenes could leave without its better version.
        val there = waitingPhotos()
        val left = result.scenes.filterNot { answers.isDone(it) || it.photos.any { photo -> photo.id in there } }
        state.update { it.found(left) }
        waiting.save()
    }

    private fun write(log: PhotoLog) {
        try {
            log.flush()
        } catch (e: IOException) {
            // Tried again with the next ones.
            journal.log("Photos not noted", e)
        }
    }

    private fun memory() = Runtime.getRuntime().run { (totalMemory() - freeMemory()) / (1024 * 1024) }

    private companion object {
        const val FIRST_REST = 5_000L
        const val LONGEST_REST = 60_000L

        /** After this long, new photos may have reached the library. */
        const val LISTING_AGE = 5 * 60_000L

        /** Meanwhile, what was found last time is shown without looking for new or removed photos. */
        const val LISTING_REST = 12 * 3_600_000L

        /** The whole library is listed once more for the copies. */
        const val COPIES_REST = 24 * 3_600_000L
    }
}
