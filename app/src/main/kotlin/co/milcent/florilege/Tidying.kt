package co.milcent.florilege

import co.milcent.florilege.engine.Photo
import co.milcent.florilege.immich.Cleaning
import co.milcent.florilege.immich.Clutter
import co.milcent.florilege.immich.ImmichException
import co.milcent.florilege.immich.Place
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** The cleaning on screen: every photo goes unless it is touched. */
data class TidyState(
    val clutter: Clutter,
    /** Found and not answered yet. */
    val found: List<Photo> = emptyList(),
    val kept: Set<String> = emptySet(),
    val finished: Boolean = false,
    val connectionLost: Boolean = false,
    /** Photos of the last OK, which can be taken back; 0 when there is none. */
    val last: Int = 0,
    /** Photos gone through, out of [total] when the server tells it. */
    val seen: Int = 0,
    val total: Int? = null,
) {
    val page: List<Photo> get() = found.take(PAGE)

    /** Nothing more will join the page. */
    val isReady: Boolean get() = found.size >= PAGE || (finished && found.isNotEmpty())

    companion object {
        /** Few enough to be looked at one by one. */
        const val PAGE = 12
    }
}

/** Looks for one kind of clutter while its screen is open, just ahead of the person. */
class Tidying(
    private val scope: CoroutineScope,
    /** Returns once the app is on screen. */
    private val awake: suspend () -> Unit,
    /** Photos answered, or about to be in the scenes. */
    private val isTaken: (String) -> Boolean,
    /** Those that a closer look ruled out, today or another day. */
    private val cleared: (Clutter) -> PhotoLog,
    private val onFailure: (IOException) -> Unit,
) {
    private val mutableState = MutableStateFlow<TidyState?>(null)
    val state: StateFlow<TidyState?> = mutableState.asStateFlow()

    private val done = ArrayDeque<List<Photo>>()
    private var search: Job? = null

    fun open(
        clutter: Clutter,
        cleaning: Cleaning,
    ) {
        close()
        mutableState.value = TidyState(clutter)
        search = scope.launch { search(clutter, cleaning) }
    }

    fun close() {
        search?.cancel()
        done.clear()
        mutableState.value = null
    }

    fun toggle(id: String) = change { it.copy(kept = if (id in it.kept) it.kept - id else it.kept + id) }

    /** The page is answered; gives it, with what was kept of it. */
    fun accept(page: List<Photo>): Pair<List<Photo>, Set<String>>? {
        val now = mutableState.value ?: return null
        // A second touch counts for nothing.
        if (page.isEmpty() || now.page != page) return null
        val ids = page.mapTo(HashSet()) { it.id }
        done += page
        if (done.size > UNDO) done.removeFirst()
        change { it.copy(found = it.found.drop(page.size), kept = it.kept - ids, last = page.size) }
        return page to now.kept.intersect(ids)
    }

    /** The last page comes back, nothing kept in it. */
    fun goBack(): List<Photo>? {
        val page = done.removeLastOrNull() ?: return null
        change { it.copy(found = page + it.found, last = done.lastOrNull()?.size ?: 0) }
        return page
    }

    private suspend fun search(
        clutter: Clutter,
        cleaning: Cleaning,
    ) {
        var place = Place()
        var rest = FIRST_REST
        val log = cleared(clutter)
        var size = Cleaning.PAGE
        while (true) {
            awake()
            state.first { it == null || it.found.size < TidyState.PAGE * 2 }
            try {
                if (state.value?.total == null) {
                    val total = withContext(Dispatchers.IO) { cleaning.count(clutter) }
                    change { it.copy(total = total) }
                }
                val finds = cleaning.look(clutter, place, size, isCleared = log::contains, known = isTaken)
                // Seen another day: quickly on to where it stopped.
                size = if (finds.wasKnown) LONG_PAGE else Cleaning.PAGE
                withContext(Dispatchers.IO) {
                    log.add(finds.cleared)
                    log.flush()
                }
                val new = finds.photos.filterNot { isTaken(it.id) }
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
