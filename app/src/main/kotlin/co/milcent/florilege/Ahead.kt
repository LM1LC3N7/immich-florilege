package co.milcent.florilege

import android.os.SystemClock
import co.milcent.florilege.immich.Cleaning
import co.milcent.florilege.immich.Clutter
import co.milcent.florilege.immich.ImmichException
import co.milcent.florilege.immich.Place
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/**
 * Gets the next visits ready while the phone charges: the videos are compared, and many series wait. Only ever reads: nothing
 * is sent to the trash from here. Half of the time is a rest, and nothing is done while the phone is warm.
 */
internal class Ahead(
    private val scope: CoroutineScope,
    private val state: StateFlow<UiState>,
    private val charging: Charging,
    private val visible: StateFlow<Boolean>,
    /** Null when there is no video to compare. */
    private val cleaning: () -> Cleaning?,
    private val isTaken: (Clutter, String) -> Boolean,
    private val cleared: (Clutter) -> PhotoLog,
    /** Looks for series again, when it stopped. */
    private val analyse: () -> Unit,
    /** Immich did not answer: once more, much later. */
    private val postpone: () -> Unit,
    /** Over, or cut: the person is told in the options. */
    private val onEnd: () -> Unit,
    private val journal: Journal,
) {
    /** The search of the series may go on. */
    val isSearching = MutableStateFlow(false)
    private var rested = 0L

    /** Android lets the work go on, and nobody is there. */
    private val isAlone =
        combine(charging.isOn, visible) { isOn, isVisible -> isOn && !isVisible }.distinctUntilChanged()

    /** What the notification says when the phone is not too warm. */
    private var news = Charging.News(Charging.What.START)

    fun follow() {
        scope.launch {
            isAlone.collectLatest {
                try {
                    if (it) work()
                } finally {
                    isSearching.value = false
                    if (it && state.value.signedIn) onEnd()
                }
            }
        }
    }

    private suspend fun work() {
        journal.note("Charging: at work")
        rested = SystemClock.elapsedRealtime()
        tell(Charging.News(Charging.What.START))
        var isDone = true
        if (state.value.signedIn) {
            // The very first search has its own way to go on.
            state.first { !it.goesOn }
            isDone = SETS.all { compare(it) } && prepare()
        }
        journal.note("Charging: ${state.value.waiting.size} series ready")
        charging.stop()
        if (!isDone) postpone()
    }

    /** What is ruled out, or found to be a copy, is not looked at again when the person opens that page. */
    private suspend fun compare(clutter: Clutter): Boolean {
        val cleaning = cleaning() ?: return true
        val log = cleared(clutter)
        try {
            val total = withContext(Dispatchers.IO) { cleaning.count(clutter) }
            var place: Place? = Place()
            var seen = 0
            while (place != null) {
                rest()
                val finds = cleaning.look(clutter, place, isCleared = { it in log }) { isTaken(clutter, it) }
                withContext(Dispatchers.IO) {
                    log.add(finds.cleared)
                    log.flush()
                }
                seen += finds.seen
                if (total > 0) tell(Charging.News(Charging.What.FILMS, minOf(seen, total), total))
                place = finds.next
            }
        } catch (e: IOException) {
            journal.log("$clutter not compared", e)
            // Refused rather than lost: the series may still be found.
            return e is ImmichException && e.status in 400..499
        }
        return true
    }

    private suspend fun prepare(): Boolean {
        val wanted = state.value.seriesSize * PAGES
        if (state.value.waiting.size >= wanted) return true
        isSearching.value = true
        analyse()
        val end =
            state
                .onEach { tell(Charging.News(Charging.What.SERIES, minOf(it.waiting.size, wanted), wanted)) }
                .first { it.waiting.size >= wanted || it.finished || it.connectionLost || !it.signedIn }
        isSearching.value = false
        return !end.connectionLost
    }

    /**
     * As long as what was done since the last time, then until the phone is cool. False when the person came meanwhile, who is
     * not to be made to wait, or when Android stopped the work.
     */
    suspend fun rest(): Boolean {
        if (!pause((SystemClock.elapsedRealtime() - rested).coerceIn(SHORTEST, LONGEST))) return false
        if (charging.isWarm) {
            journal.note("Charging: too warm")
            while (charging.isWarm) {
                charging.tell(Charging.News(Charging.What.WARM))
                if (!pause(COOLING)) return false
            }
            charging.tell(news)
        }
        rested = SystemClock.elapsedRealtime()
        return true
    }

    private suspend fun pause(time: Long) = withTimeoutOrNull(time) { isAlone.first { !it } } == null

    /** Only when it changes: Android stops listening to an app that tells too much. */
    private fun tell(news: Charging.News) {
        if (news == this.news && news.what != Charging.What.START) return
        this.news = news
        charging.tell(news)
    }

    companion object {
        /** Screens of series that wait for the person: two weeks of a short visit each day, and more. */
        const val PAGES = 20
        private val SETS = listOf(Clutter.VIDEO_COPIES, Clutter.VIDEO_ALIKE)

        private const val SHORTEST = 300L
        private const val LONGEST = 10_000L
        private const val COOLING = 60_000L
    }
}
