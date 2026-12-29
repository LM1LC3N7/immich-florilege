package co.milcent.florilege

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** Does on the phone what was decided, once it is done in Immich. What is left to do is in [Session.phone]. */
internal class PhoneMoves(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<UiState>,
    private val options: SharedPreferences,
    private val gallery: Gallery,
    private val library: Library,
    private val answers: Answers,
    private val asking: Asking,
    private val journal: Journal,
    /** Returns once the app is on screen. */
    private val awake: suspend () -> Unit,
    /** The figures changed. */
    private val refresh: ((UiState) -> UiState) -> Unit,
) {
    private var search: Job? = null

    /** Found, and maybe with Android right now. */
    private var move: PhoneMove? = null
    private var isAsking = false

    /** The copies on the phone of what leaves Immich. */
    fun allow() {
        if (!gallery.canRead) return asking.ask(Ask.PHOTOS, ::allow)
        set(true)
    }

    /** Also for what was sorted before; the photos of the phone only follow those of Immich. */
    fun set(on: Boolean) {
        options.edit { putBoolean(Stored.PHONE, on) }
        search?.cancel()
        move = null
        state.update { it.copy(phone = library.phoneState()) }
        val session = answers.session
        val gone = if (on) session.answers.filter { it.trashed > 0 }.flatMap { it.spare } else emptyList()
        answers.save(noted(session.copy(phone = emptyMap()), gone, toTrash = true))
        sort()
    }

    /** [session], with what is to be done on the phone for [ids]: saved with the answers, before anything is done. */
    fun noted(
        session: Session,
        ids: Collection<String>,
        toTrash: Boolean,
    ) = if (library.isLocal || state.value.phone.on == true) {
        session.copy(phone = session.phone + ids.associateWith { toTrash })
    } else {
        session
    }

    /**
     * The person is ready for the question of Android. The second time, they know how it is: that is when not being asked
     * again makes sense.
     */
    fun answer() {
        val isTold = gallery.canManage || options.getBoolean(Stored.MANAGE_TOLD, false)
        if (isTold || !options.getBoolean(Stored.CONFIRMED, false)) return sort(asked = true)
        options.edit { putBoolean(Stored.MANAGE_TOLD, true) }
        asking.ask(Ask.MANAGE) { sort(asked = true) }
    }

    /** The app is on screen again: Android may allow something else now. */
    fun look() {
        if (move == null) state.update { it.copy(phone = library.phoneState()) }
        sort()
    }

    /** Looks for the copies of what was sorted; [asked]: the person is there to answer Android. */
    fun sort(asked: Boolean = false) {
        val find = finder() ?: return
        val phone = state.value.phone
        if (phone.on != true || !gallery.canRead || search?.isActive == true || isAsking) return
        // Already found, and only the person can go on: reading the same files again would change nothing.
        if (move != null && !asked && !gallery.canManage && !library.isLocal) return
        search =
            scope.launch {
                try {
                    while (answers.session.phone.isNotEmpty()) {
                        awake()
                        val left = answers.session.phone
                        val toTrash = left.values.first()
                        val ids = left.filterValues { it == toTrash }.keys.take(BATCH)
                        val found = withContext(Dispatchers.IO) { find(ids, toTrash) }
                        // Nothing to do for the others, unless they were decided again meanwhile.
                        done(ids - found.found.keys, toTrash)
                        journal.note("On the phone: ${found.photos.size} of ${ids.size}, to the trash: $toTrash")
                        if (found.found.isNotEmpty()) return@launch ask(found, asked)
                    }
                    state.update { it.copy(phone = library.phoneState()) }
                } catch (e: IOException) {
                    // The next OK, or the next return to the app, starts again.
                    journal.log("Copies on the phone not looked for", e)
                }
            }
    }

    /** What to move on the phone, for photos of Immich or of the phone. */
    private fun finder(): ((List<String>, Boolean) -> PhoneMove)? {
        library.phoneBin()?.let { bin ->
            return { ids, toTrash ->
                val given = answers.session.answers
                bin.move(ids, toTrash) { id -> given.lastOrNull { id in it.spare }?.kept.orEmpty() }
            }
        }
        val link = library.link ?: return null
        val api = link.api()
        return PhoneCopies(gallery, link.userId) { id -> api.assetOrNull(id) }::find
    }

    private fun ask(
        found: PhoneMove,
        asked: Boolean,
    ) {
        move = found
        val now = library.phoneState()
        // Android would ask in the middle of the sorting: it waits for the person instead.
        isAsking = asked || now.canManage
        val next =
            if (isAsking) {
                now.copy(request = gallery.request(found.photos, found.toTrash))
            } else {
                now.copy(waiting = found.photos.size, waitingToTrash = found.toTrash)
            }
        state.update { it.copy(phone = next) }
    }

    /** The activity has it: it must not be started twice. */
    fun asked() = state.update { it.copy(phone = it.phone.copy(request = null)) }

    fun answered(isDone: Boolean) {
        isAsking = false
        val done = move ?: return
        move = null
        journal.note("Phone: ${done.photos.size}, done: $isDone")
        if (!isDone) {
            // Refused: offered again on the home screen.
            val waiting = library.phoneState().copy(waiting = done.photos.size, waitingToTrash = done.toTrash)
            return state.update { it.copy(phone = waiting) }
        }
        if (!gallery.canManage) options.edit { putBoolean(Stored.CONFIRMED, true) }
        done(done.found.keys, done.toTrash)
        refresh { it.copy(phone = library.phoneState()) }
        sort()
    }

    private fun done(
        ids: Collection<String>,
        toTrash: Boolean,
    ) = answers.session.let { session ->
        answers.save(session.copy(phone = session.phone.filterNot { (id, way) -> id in ids && way == toTrash }))
    }

    /** What was found stays known. */
    fun cancel() {
        search?.cancel()
    }

    /** What was found was for the photos of another account. */
    fun forget() {
        move = null
    }

    /** The photos of the phone alone are no longer those that are sorted. */
    fun leave() {
        move = null
        isAsking = false
    }

    private companion object {
        /** Photos in one question of Android. */
        const val BATCH = 200
    }
}
