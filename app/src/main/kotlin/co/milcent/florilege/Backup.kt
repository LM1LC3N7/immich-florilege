package co.milcent.florilege

import android.content.SharedPreferences
import androidx.core.content.edit
import co.milcent.florilege.immich.FigureNotes
import co.milcent.florilege.immich.ImmichApi
import co.milcent.florilege.immich.ImmichException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import java.io.IOException
import java.util.UUID

/** Where the figures are kept, beside this phone. */
enum class Kept {
    /** Not known yet, or nothing to keep them in. */
    UNKNOWN,
    IN_IMMICH,

    /** The key was made before this existed: signing in once more is enough. */
    KEY_TOO_OLD,
}

/**
 * The figures (photos sorted, trophies, days in a row) are found again after a new installation, and add up when the same person
 * sorts on several phones. Only sums, never an answer nor the name of a photo.
 */
internal class Backup(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<UiState>,
    private val options: SharedPreferences,
    private val answers: Answers,
    private val journal: Journal,
    /** The figures changed. */
    private val refresh: ((UiState) -> UiState) -> Unit,
) {
    private var notes: FigureNotes? = null

    /** As Immich holds them: this phone's, and those that are never changed from here. */
    private var mine: JsonObject? = null
    private var others = emptyMap<String, JsonObject>()
    private var job: Job? = null

    private val counter: String
        get() =
            options.getString(Stored.COUNTER, null)
                ?: UUID
                    .randomUUID()
                    .toString()
                    .take(8)
                    .also { options.edit { putString(Stored.COUNTER, it) } }

    /** Once for each opening of the app. Before that, nothing is written: it could be in the place of what is there. */
    suspend fun read(
        api: ImmichApi,
        canTrash: Boolean,
    ) {
        cancel()
        try {
            val found = FigureNotes(api)
            val (all, canWrite) =
                withContext(Dispatchers.IO) { found.read() to api.lacking(FigureNotes.RIGHTS).isEmpty() }
            mine = all[counter]
            others = all - counter
            val sums = others.values.mapNotNull(::past)
            val elsewhere = sums.fold(Past(), Past::plus)
            // Nothing there while something was: the photos that held them are gone, not what was done.
            if (sums.isNotEmpty() && elsewhere != answers.session.elsewhere) {
                answers.save(answers.session.copy(elsewhere = elsewhere))
                refresh { it }
            }
            // Without the trash, no photo is marked either: this is only a trial.
            if (!canTrash) return
            state.update { it.copy(kept = if (canWrite) Kept.IN_IMMICH else Kept.KEY_TOO_OLD) }
            if (canWrite) {
                notes = found
                save()
            }
        } catch (e: IOException) {
            journal.log("Figures not read", e)
        }
    }

    /** Something was sorted. Written once the hand rests: a series is several answers. */
    fun save(rest: Long = REST) {
        val notes = notes ?: return
        val before = job
        before?.cancel()
        job =
            scope.launch {
                delay(rest)
                before?.join()
                write(notes, counter, answers.session.done)
            }
    }

    /** The person leaves the app, maybe to remove it. */
    fun hurry() {
        if (job?.isActive == true) save(rest = 0)
    }

    private suspend fun write(
        notes: FigureNotes,
        counter: String,
        done: Past,
    ) {
        val figures = JSON.encodeToJsonElement(done).jsonObject
        if (figures == mine || done == Past()) return
        try {
            if (withContext(Dispatchers.IO) { notes.write(counter, figures, others) }) mine = figures
        } catch (e: IOException) {
            // The next series tries again, or the next opening.
            journal.log("Figures not kept", e)
            if (e is ImmichException && e.status == 403) {
                this.notes = null
                state.update { it.copy(kept = Kept.KEY_TOO_OLD) }
            }
        }
    }

    /** The key is about to change. */
    fun cancel() {
        job?.cancel()
        notes = null
    }

    /** What is sorted from now on is somebody else's, or is counted from the start. The answers are still there. */
    fun forget() {
        val last = notes
        cancel()
        if (last != null) {
            val counter = counter
            val done = answers.session.done
            scope.launch { write(last, counter, done) }
        }
        options.edit { remove(Stored.COUNTER) }
    }

    /** Null for what a later version may have written. */
    private fun past(figures: JsonObject): Past? = runCatching { JSON.decodeFromJsonElement<Past>(figures) }.getOrNull()

    private companion object {
        const val REST = 10_000L
        val JSON = Json { ignoreUnknownKeys = true }
    }
}
