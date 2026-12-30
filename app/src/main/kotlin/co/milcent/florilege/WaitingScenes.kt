package co.milcent.florilege

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.IOException

/** The scenes that wait, on the disk too: the next start has something to show at once. */
internal class WaitingScenes(
    private val context: Context,
    private val state: MutableStateFlow<UiState>,
    private val options: SharedPreferences,
    /** One write at a time. */
    private val writer: CoroutineScope,
    private val journal: Journal,
) {
    private val all = WaitingStore(context, installedAt(context))

    /** Apart: the scenes of the whole library are still there after a detour. */
    private var ofSelection = selectionStore()
    private val current get() = if (state.value.selection == null) all else ofSelection

    /**
     * What was last to be written in each: the disk may be late, and would bring back what was answered or put aside by a
     * new order.
     */
    private val latest = HashMap<WaitingStore, Found>()

    /** Those of the state. */
    val found: Found get() = state.value.let { Found(it.waiting, it.later, it.changes) }

    fun load(): Found = latest[current] ?: current.load()

    fun save() {
        val found = found
        val store = current
        latest[store] = found.withoutOldChanges()
        writer.launch {
            try {
                store.save(found)
            } catch (e: IOException) {
                journal.log("Waiting scenes not saved", e)
            }
        }
    }

    /** Of the whole library, only what the person corrected stays. */
    fun saveCorrected() {
        latest[all]?.let { latest[all] = it.corrected() }
        writer.launch {
            try {
                all.save(all.load().corrected())
            } catch (e: IOException) {
                journal.log("Waiting scenes not saved", e)
            }
        }
    }

    /** The selection of the options is another one. */
    fun newSelection() {
        latest -= ofSelection
        ofSelection = selectionStore()
    }

    fun clear() {
        latest.clear()
        all.clear()
        ofSelection.clear()
    }

    /** Of this selection only: what is left of another one is not read. */
    private fun selectionStore() =
        WaitingStore(
            context,
            installedAt(context) + options.getString(Stored.SELECTION, null),
            "waiting-selection",
        )
}

/** Changes with each update, even between test versions that share a number. */
internal fun installedAt(context: Context) =
    context.packageManager
        .getPackageInfo(context.packageName, 0)
        .lastUpdateTime
        .toString()
