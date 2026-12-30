package co.milcent.florilege

import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.Confidence
import co.milcent.florilege.engine.Detail
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.engine.Reason
import co.milcent.florilege.engine.Verdict
import co.milcent.florilege.immich.Cleaning
import co.milcent.florilege.immich.Clutter
import co.milcent.florilege.immich.CopySearch
import co.milcent.florilege.immich.ImmichException
import co.milcent.florilege.immich.Place
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.YearMonth

/** The cleaning on screen: every photo goes unless it is touched, or the other way round, see [Clutter.isKept]. */
data class TidyState(
    val clutter: Clutter,
    /** Found and not answered yet. */
    val found: List<Photo> = emptyList(),
    val touched: Set<String> = emptySet(),
    val finished: Boolean = false,
    val connectionLost: Boolean = false,
    /** Photos of the last OK, which can be taken back; 0 when there is none. */
    val last: Int = 0,
    /** Photos gone through, out of [total] when the server tells it. */
    val seen: Int = 0,
    val total: Int? = null,
    /** For [Clutter.MONTH]. */
    val month: YearMonth? = null,
    /** What stays in the place of a copy, by the identifier of the copy. */
    val better: Map<String, Photo> = emptyMap(),
    /** What it brought since it was opened. */
    val won: Reward? = null,
    /** For [Clutter.isSets], how many are on the page: few at first, for the first page not to be waited for. */
    val sets: Int = FEW,
    /** Goes up with each page, answered or taken back. */
    val turn: Int = 0,
) {
    /** What is all kept is quickly looked over. */
    val size: Int
        get() =
            when {
                clutter == Clutter.MONTH -> PAGE * 2
                clutter.isSets -> sets
                clutter.isVideo -> FILMS
                else -> PAGE
            }

    /** Never a video without its other versions. */
    val page: List<Photo>
        get() = if (clutter.isSets) versions(found).take(size).flatten() else found.take(size)

    /** For [Clutter.isSets]: the sets of the page; for copies, the one that stays comes first. */
    val scenes: List<Advice> get() = versions(page).map { asVersions(it, areCopies = clutter.isCopies) }

    /** What is ready, counted as the page is. */
    val ahead: Int get() = if (clutter.isSets) versions(found).size else found.size

    private fun versions(films: List<Photo>) = films.groupBy { better[it.id]?.id ?: it.id }.values.toList()

    /** Nothing more will join the page: a set is found whole. */
    val isReady: Boolean
        get() = ahead >= size || (finished && found.isNotEmpty())

    /** Those left once all was gone through. */
    val pages: Int get() = (ahead + size - 1) / size

    fun isKept(id: String): Boolean = (id in touched) != (clutter.isKept || better.values.any { it.id == id })

    val kept: Set<String> get() = page.map { it.id }.filterTo(HashSet(), ::isKept)

    fun keptOf(scene: Advice): Set<String> = scene.photos.map { it.id }.filterTo(HashSet(), ::isKept)

    /** All of it was gone through. */
    val isOver: Boolean get() = finished && found.isEmpty() && !connectionLost

    companion object {
        /** Few enough to be looked at one by one. */
        const val PAGE = 12

        /** Shown larger, and each one takes time to be watched. */
        const val FILMS = 6

        /** Found one by one, and slowly. */
        const val FEW = 3
    }
}

/** One video in several versions, the best one first; or several takes of one scene, of which none is known to be better. */
internal fun asVersions(
    films: List<Photo>,
    areCopies: Boolean = true,
): Advice {
    val best = films.first()
    val others = films.drop(1).mapTo(HashSet()) { it.id }
    val detail = Detail(Verdict.BEST, emptyMap(), emptyMap())
    return Advice(
        films,
        best,
        others,
        Confidence.UNSURE,
        if (areCopies) listOf(Reason.LARGER) else emptyList(),
        mapOf(best.id to detail),
    )
}

/** Looks for one kind of clutter while its screen is open, just ahead of the person. */
class Tidying(
    private val scope: CoroutineScope,
    /** Returns once the app is on screen. */
    private val awake: suspend () -> Unit,
    /** Photos answered, or about to be in the scenes. */
    private val isTaken: (Clutter, String) -> Boolean,
    /** Those that a closer look ruled out, today or another day. */
    private val cleared: (Clutter) -> PhotoLog,
    /** Milliseconds: a page of videos is then offered with the sets found so far. */
    private val patience: Long = 30_000,
    private val onFailure: (IOException) -> Unit,
) {
    private val mutableState = MutableStateFlow<TidyState?>(null)
    val state: StateFlow<TidyState?> = mutableState.asStateFlow()

    private class Answered(
        val page: List<Photo>,
        val won: Reward?,
        val sets: Int,
        val brought: Reward?,
        val turn: Int,
    )

    private val done = ArrayDeque<Answered>()
    private var search: Job? = null

    /** What the sets answered one by one brought, until their page is over. */
    private var brought: Reward? = null

    fun open(
        clutter: Clutter,
        cleaning: Cleaning,
        month: YearMonth? = null,
        /** What was kept another day is shown too. */
        again: Boolean = false,
    ) {
        close()
        mutableState.value = TidyState(clutter, month = month)
        search =
            scope.launch {
                val offers = if (clutter.isSets) launch { offer() } else null
                search(clutter, cleaning, again)
                offers?.cancel()
            }
    }

    fun close() {
        search?.cancel()
        done.clear()
        brought = null
        mutableState.value = null
    }

    fun toggle(id: String) = change { it.copy(touched = if (id in it.touched) it.touched - id else it.touched + id) }

    /** The page is answered, or one set of it; gives the photos, with those that were kept. */
    fun accept(page: List<Photo>): Pair<List<Photo>, Set<String>>? {
        val now = mutableState.value ?: return null
        val isOneSet = now.clutter.isSets && now.scenes.any { it.photos == page }
        // A second touch counts for nothing.
        if (page.isEmpty() || (now.page != page && !isOneSet)) return null
        val ids = page.mapTo(HashSet()) { it.id }
        val kept = ids.filterTo(HashSet(), now::isKept)
        done += Answered(page, now.won, now.sets, brought, now.turn)
        if (done.size > UNDO) done.removeFirst()
        change {
            val left =
                it.copy(
                    found = it.found.filter { photo -> photo.id !in ids },
                    touched = it.touched - ids,
                    last = page.size,
                )
            // One by one, the page gets shorter instead of filling up again: it has an end.
            if (isOneSet && it.sets > 1 && left.ahead > 0) {
                left.copy(sets = it.sets - 1)
            } else {
                left.copy(sets = left.ahead.coerceIn(TidyState.FEW, TidyState.FILMS), turn = it.turn + 1)
            }
        }
        if (now.clutter.isKept) remember(now.clutter, kept)
        // Two versions were kept: the photos are listed again next time, unlike the videos.
        if (now.clutter == Clutter.PHOTO_COPIES) {
            val pairs = kept.mapNotNull { id -> now.better[id]?.let { CopySearch.pair(it.id, id) } }
            remember(now.clutter, pairs.toSet())
        }
        return page to kept
    }

    /** What was just answered brought this; gives what the whole page did, once it is over. */
    fun won(reward: Reward): Reward? {
        change { it.copy(won = it.won?.plus(reward) ?: reward) }
        val whole = brought?.plus(reward) ?: reward
        val isOver = state.value?.turn != done.lastOrNull()?.turn
        brought = whole.takeIf { !isOver }
        return whole.takeIf { isOver }
    }

    /** Seen, and to be kept: not shown there again, without saying anything of it to the rest of the app. */
    private fun remember(
        clutter: Clutter,
        ids: Set<String>,
    ) {
        val log = cleared(clutter)
        log.add(ids)
        scope.launch {
            try {
                withContext(Dispatchers.IO) { log.flush() }
            } catch (e: IOException) {
                onFailure(e)
            }
        }
    }

    /** The last page comes back, nothing touched in it. */
    fun goBack(): List<Photo>? {
        val answered = done.removeLastOrNull() ?: return null
        change {
            it.copy(
                found = answered.page + it.found,
                last = done.lastOrNull()?.page?.size ?: 0,
                won = answered.won,
                sets = answered.sets,
                turn = it.turn + 1,
            )
        }
        brought = answered.brought
        return answered.page
    }

    /** Some libraries hold few sets, and each takes a while to be found: what is there can be answered meanwhile. */
    private suspend fun offer() =
        state.map { it?.turn }.distinctUntilChanged().collectLatest {
            delay(patience)
            state.first { it == null || it.ahead > 0 }
            change { if (it.isReady) it else it.copy(sets = it.ahead) }
        }

    private suspend fun search(
        clutter: Clutter,
        cleaning: Cleaning,
        again: Boolean,
    ) {
        var place = Place()
        var rest = FIRST_REST
        val log = cleared(clutter)
        var size = Cleaning.PAGE
        while (true) {
            awake()
            // The videos are never waited for: they take much longer to be compared than to be answered.
            state.first { it == null || clutter.isSets || it.ahead < it.size * 2 }
            try {
                if (state.value?.total == null) {
                    val total = withContext(Dispatchers.IO) { cleaning.count(clutter) }
                    change { it.copy(total = total) }
                }
                val finds =
                    cleaning.look(clutter, place, size, isCleared = { !again && it in log }) { isTaken(clutter, it) }
                // Seen another day: quickly on to where it stopped.
                size = if (finds.wasKnown) LONG_PAGE else Cleaning.PAGE
                withContext(Dispatchers.IO) {
                    log.add(finds.cleared)
                    log.flush()
                }
                val left = finds.photos.filterNot { isTaken(clutter, it.id) }
                // The one that stays is there to be compared, whatever was said of it elsewhere.
                val new =
                    left.groupBy { finds.better[it.id] }.flatMap { (stays, films) ->
                        listOfNotNull(stays) + films
                    }
                val next = finds.next
                rest = FIRST_REST
                change {
                    // The same screen can be a label too, for the reminders.
                    val there = it.found.mapTo(HashSet()) { photo -> photo.id }
                    it.copy(
                        found = it.found + new.filter { photo -> photo.id !in there },
                        finished = next == null,
                        connectionLost = false,
                        seen = it.seen + finds.seen,
                        better = it.better + finds.better,
                    )
                }
                place = next ?: return
            } catch (e: IOException) {
                onFailure(e)
                // The key was removed, or has no right to this: trying again would change nothing.
                if (e is ImmichException && e.status in 400..499) {
                    return change { it.copy(finished = true, connectionLost = it.found.isEmpty()) }
                }
                change { it.copy(connectionLost = true) }
                delay(rest)
                rest = minOf(rest * 2, LONGEST_REST)
            }
        }
    }

    private fun change(change: (TidyState) -> TidyState) = mutableState.update { it?.let(change) }

    private companion object {
        const val FIRST_REST = 5_000L
        const val LONGEST_REST = 60_000L
        const val LONG_PAGE = 1_000

        /** Pages that can be taken back: their answers are still whole. */
        const val UNDO = 20
    }
}
