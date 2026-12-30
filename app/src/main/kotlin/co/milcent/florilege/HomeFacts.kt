package co.milcent.florilege

import android.content.SharedPreferences
import androidx.core.content.edit
import co.milcent.florilege.immich.Clutter
import co.milcent.florilege.immich.ImmichApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate

/** What the home screen tells of the [library] itself. It does without when the network is down. */
internal class HomeFacts(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<UiState>,
    private val options: SharedPreferences,
    private val library: Library,
    private val answers: Answers,
    private val journal: Journal,
    private val memories: Memories,
    private val backup: Backup,
    private val family: FamilyScores,
    /** Returns once the app is on screen. */
    private val awake: suspend () -> Unit,
    /** The figures changed. */
    private val refresh: ((UiState) -> UiState) -> Unit,
) {
    var job: Job? = null
        private set

    /** [api]: null for the photos of the phone alone. */
    fun read(
        api: ImmichApi?,
        canTrash: Boolean,
    ) {
        job?.cancel()
        job =
            scope.launch {
                awake()
                count()
                if (api != null) {
                    // First: what other phones sorted is not to be counted twice.
                    backup.read(api, canTrash)
                    countEarlier(api)
                    family.open()
                    if (canTrash) {
                        readTrashDays(api)
                        readReminders()
                    }
                }
                remember()
            }
    }

    fun cancel() {
        job?.cancel()
    }

    private suspend fun count() {
        val source = library.source() ?: return
        try {
            val count = withContext(Dispatchers.IO) { source.count() }
            state.update { it.copy(library = count) }
        } catch (e: IOException) {
            journal.log("Library not counted", e)
        }
    }

    /**
     * What was sorted before the app was installed, or on another phone: Immich remembers it with the tag. Only the photos
     * that were kept: it says nothing of those that are gone.
     */
    private suspend fun countEarlier(api: ImmichApi) {
        val before = answers.session
        // Half done, the two counts would not match.
        if (before.pending > 0) return
        try {
            val tagged = withContext(Dispatchers.IO) { api.countTagged(api.sortedTags()) }
            if (answers.session.pending > 0 || answers.session.tagged != before.tagged) return
            options.edit { putInt(Stored.EARLIER, maxOf(0, tagged - before.tagged)) }
            refresh { it }
        } catch (e: IOException) {
            journal.log("Earlier photos not counted", e)
        }
    }

    /** The scenes to sort come first: the memory waits until some are ready. */
    private suspend fun remember() {
        val source = library.source() ?: return
        state.first { it.waiting.isNotEmpty() || it.finished || it.connectionLost }
        memories.load(source, LocalDate.now())
    }

    /** Asked before the cleaning is opened: nothing then moves under the finger. Not said when it fails, one kind is missing. */
    private suspend fun readReminders() {
        val source = library.source() ?: return
        try {
            val has = withContext(Dispatchers.IO) { source.knows(Clutter.REMINDERS) }
            state.update { it.copy(hasReminders = has) }
        } catch (e: IOException) {
            journal.log("Reminders not known", e)
        }
    }

    private suspend fun readTrashDays(api: ImmichApi) {
        try {
            val days = withContext(Dispatchers.IO) { api.trashDays() }
            state.update {
                it.copy(
                    trashDays = days,
                    trashTrouble = if (days == null) TrashTrouble.OFF else null,
                )
            }
        } catch (e: IOException) {
            journal.log("Trash not read", e)
        }
    }
}
