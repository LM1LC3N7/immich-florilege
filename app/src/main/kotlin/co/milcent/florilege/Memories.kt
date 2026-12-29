package co.milcent.florilege

import android.content.SharedPreferences
import androidx.core.content.edit
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.immich.PhotoSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate

/** The old photos of the home screen. */
data class MemoryState(
    /** This month in several years, the oldest first; else a single photo of these days; else nothing. */
    val photos: List<Photo> = emptyList(),
    /** Not to be shown again. */
    val hidden: Set<String> = emptySet(),
    /** Where they were taken, for those that were opened and when it is known. */
    val places: Map<String, String> = emptyMap(),
)

/** Looks for them once for each opening of the app: a few requests, and nothing at all when one fails. */
internal class Memories(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<UiState>,
    private val options: SharedPreferences,
    /** Still to be sorted, or not kept. */
    private val isOut: (String) -> Boolean,
    private val onFailure: (IOException) -> Unit,
) {
    private val now get() = state.value.memories

    private var source: PhotoSource? = null
    private var today = LocalDate.MIN

    /** This month, by year: more than what is shown, to replace what no longer can be. */
    private var month = emptyMap<Int, List<Photo>>()
    private var replacing: Job? = null

    /** One is on the whole screen: the others must not move meanwhile. */
    private var isOpen = false
    private val asked = HashSet<String>()

    /** What was found or sorted meanwhile is no memory. */
    fun follow() {
        scope.launch {
            // The cleaning touches no scene: only the count of the photos sorted tells of it.
            state
                .distinctUntilChanged { a, b -> a.waiting == b.waiting && a.later == b.later && a.sorted == b.sorted }
                .collect { refresh() }
        }
    }

    suspend fun load(
        source: PhotoSource,
        today: LocalDate,
    ) {
        this.source = source
        this.today = today
        try {
            month = withContext(Dispatchers.IO) { source.sameMonth(today, YEARS, ::isLeftOut) }
            show()
        } catch (e: IOException) {
            onFailure(e)
        }
    }

    /** One of them may have been hidden, found by the search or sorted since. */
    fun refresh() {
        if (isOpen || now.photos.none { isLeftOut(it.id) }) return
        replacing?.cancel()
        replacing =
            scope.launch {
                try {
                    show()
                } catch (e: IOException) {
                    onFailure(e)
                    change { it.copy(photos = emptyList()) }
                }
            }
    }

    private suspend fun show() {
        val source = source ?: return
        val photos =
            thisMonth().ifEmpty {
                listOfNotNull(withContext(Dispatchers.IO) { source.memory(today, ::isLeftOut) })
            }
        // Opened while this was looked for.
        if (!isOpen) change { it.copy(photos = photos) }
    }

    private fun thisMonth(): List<Photo> {
        val shown = now.photos.mapTo(HashSet()) { it.id }
        val left = month.values.map { photos -> photos.filterNot { isLeftOut(it.id) } }.filter { it.isNotEmpty() }
        if (left.size < YEARS) return emptyList()
        // Those on screen stay there.
        return left
            .map { photos -> photos.firstOrNull { it.id in shown } ?: photos.first() }
            .sortedBy { it.id !in shown }
            .take(YEARS)
            .sortedBy { it.takenAt }
    }

    private fun isLeftOut(id: String) = id in now.hidden || isOut(id)

    /** On the whole screen: only now is it worth a request to know more. */
    fun see(id: String) {
        isOpen = true
        val source = source ?: return
        if (!asked.add(id)) return
        scope.launch {
            try {
                val place = withContext(Dispatchers.IO) { source.place(id) } ?: return@launch
                change { it.copy(places = it.places + (id to place)) }
            } catch (e: IOException) {
                onFailure(e)
                asked -= id
            }
        }
    }

    fun leave() {
        isOpen = false
        refresh()
    }

    fun hide(
        id: String,
        isHidden: Boolean,
    ) {
        change { it.copy(hidden = if (isHidden) it.hidden + id else it.hidden - id) }
        options.edit { putStringSet(Stored.HIDDEN_MEMORIES, now.hidden) }
    }

    private fun change(change: (MemoryState) -> MemoryState) = state.update { it.copy(memories = change(it.memories)) }

    /** The photos of somebody else, or none, come next: the state is made again. */
    fun close() {
        replacing?.cancel()
        source = null
        month = emptyMap()
        isOpen = false
        asked.clear()
    }

    /** What was hidden belongs to one account. */
    fun forget() {
        options.edit { remove(Stored.HIDDEN_MEMORIES) }
        close()
    }

    private companion object {
        /** Photos side by side, and the past years it takes. */
        const val YEARS = 3
    }
}
