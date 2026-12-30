package co.milcent.florilege

import android.content.SharedPreferences
import androidx.core.content.edit
import co.milcent.florilege.immich.Album
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.IOException
import java.time.YearMonth

/** The albums and the years to choose from, without the albums already looked through. */
internal class Albums(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<UiState>,
    private val options: SharedPreferences,
    private val library: Library,
    private val journal: Journal,
) {
    fun show() {
        val source = library.source() ?: return
        state.update { it.copy(albumsLost = false) }
        scope.launch {
            try {
                val albums = withContext(Dispatchers.IO) { source.albums() }
                // The latest one is the most likely.
                val (done, left) = albums.filter { it.assetCount > 1 }.partition(::isDone)
                val sorted = left.sortedByDescending { it.endDate.orEmpty() }
                state.update { it.copy(albums = sorted, albumsDone = done.size) }
            } catch (e: IOException) {
                journal.log("Albums not read", e)
                state.update { it.copy(albumsLost = true) }
            }
            try {
                val years = withContext(Dispatchers.IO) { source.years() }
                state.update { it.copy(years = years) }
            } catch (e: IOException) {
                // The calendar does without.
                journal.log("Years not read", e)
            }
        }
    }

    /** For the sorting month by month. */
    fun showMonths() {
        val source = library.source() ?: return
        state.update { it.copy(monthsLost = false) }
        scope.launch {
            try {
                val months = withContext(Dispatchers.IO) { source.months() }
                // The one of today is not over: more photos will join it.
                val past = months.filterValues { it > 0 }.keys.filter { it < YearMonth.now() }
                state.update { it.copy(months = past.sortedDescending()) }
            } catch (e: IOException) {
                journal.log("Months not read", e)
                state.update { it.copy(monthsLost = true) }
            }
        }
    }

    /** An album looked through to its end. Not before it is left: until then the last answers can be undone. */
    fun left() {
        val now = state.value
        val album = now.selection?.album ?: return
        if (!now.finished || now.waiting.isNotEmpty() || now.later.isNotEmpty()) return
        val others = done().filterKeys { it != album.id }
        options.edit { putString(Stored.DONE_ALBUMS, Json.encodeToString(others + (album.id to album))) }
    }

    /** Photos that leave the album bring nothing new to compare, those that come do. */
    private fun isDone(album: Album): Boolean {
        val done = done()[album.id] ?: return false
        return done.updatedAt == album.updatedAt && album.assetCount <= done.assetCount
    }

    private fun done(): Map<String, Album> =
        options.getString(Stored.DONE_ALBUMS, null)?.let {
            runCatching { Json.decodeFromString<Map<String, Album>>(it) }.getOrNull()
        } ?: emptyMap()
}
