package co.milcent.florilege

import co.milcent.florilege.immich.Bin
import co.milcent.florilege.immich.Decision
import co.milcent.florilege.immich.ImmichException
import co.milcent.florilege.immich.TrashOffException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** What was decided goes to the trash of the [library], and comes back from it. */
internal class Sending(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<UiState>,
    private val library: Library,
    private val answers: Answers,
    private val phone: PhoneMoves,
    private val journal: Journal,
    /** Returns once the app is on screen. */
    private val awake: suspend () -> Unit,
    /** The figures changed. */
    private val refresh: ((UiState) -> UiState) -> Unit,
    /** The key was removed in Immich. */
    private val onSignedOut: () -> Unit,
    /** The key lost its rights. */
    private val onRefused: () -> Unit,
    /** All of it is done. */
    private val onSent: () -> Unit,
) {
    var job: Job? = null
        private set
    private var showing: Job? = null

    /**
     * Tells Immich what was decided, one scene at a time, and starts again for as long as it takes: what is not done yet
     * is saved with the answers.
     */
    fun send() {
        if (job?.isActive == true || answers.session.pending == 0) return
        val trash = library.bin() ?: return
        job =
            scope.launch {
                var rest = FIRST_REST
                // Nothing leaves for the trash while the app only prepares the next visit.
                awake()
                while (answers.session.pending > 0) {
                    try {
                        sendNext(trash)
                        rest = FIRST_REST
                        continue
                    } catch (e: TrashOffException) {
                        journal.log("Nothing sent to the trash", e)
                        state.update { it.copy(trashTrouble = TrashTrouble.OFF) }
                        return@launch
                    } catch (e: ImmichException) {
                        journal.log("Decision not applied", e)
                        if (e.status == 401) return@launch onSignedOut()
                        if (e.status == 403) return@launch onRefused()
                    } catch (e: IOException) {
                        journal.log("Decision not applied", e)
                    }
                    delay(rest)
                    awake()
                    rest = minOf(rest * 2, LONGEST_REST)
                }
                onSent()
                phone.sort()
            }
    }

    private suspend fun sendNext(trash: Bin) {
        // First of all: the same photos may have been decided again since.
        val back = answers.session.undone.firstOrNull()
        if (back != null) {
            withContext(Dispatchers.IO) { trash.undo(Decision(back.kept, back.spare, back.sorts)) }
            journal.note("Undone: ${back.spare.size}")
            val session = answers.session
            answers.save(phone.noted(session.copy(undone = session.undone.drop(1)), back.spare, toTrash = false))
        } else {
            val answer = answers.session.answers.first { it.isWaiting }
            val done = withContext(Dispatchers.IO) { trash.apply(answer.decision) }
            journal.note("Applied: ${done.trashed.size} in the trash, ${done.spared} spared, ${answer.kept.size} kept")
            // As it is now: it may have changed meanwhile.
            answers.save(phone.noted(answers.session.applied(answer, done.trashed.size), done.trashed, toTrash = true))
        }
        refresh { it.copy(trashTrouble = null) }
    }

    fun cancel() {
        job?.cancel()
    }

    /** Those that Immich still has: it empties its trash by itself. */
    fun showRemoved() {
        val trash = library.bin() ?: return
        state.update { it.copy(removed = null, removedLost = false) }
        showing?.cancel()
        showing =
            scope.launch {
                try {
                    val ids =
                        withContext(Dispatchers.IO) { trash.stillThere(answers.session.lastTrashed(REMOVED)) }
                    state.update { it.copy(removed = ids.map(::Removed)) }
                } catch (e: IOException) {
                    journal.log("Trash not read", e)
                    state.update { it.copy(removedLost = true) }
                }
            }
    }

    fun cancelRemoved() {
        showing?.cancel()
    }

    fun recover(id: String) {
        val trash = library.bin() ?: return
        // Another try: the last failure is no news any more.
        state.update { it.copy(removedLost = false) }
        scope.launch {
            try {
                withContext(Dispatchers.IO) { trash.recover(id) }
                journal.note("Recovered: 1")
                answers.save(phone.noted(answers.session.recovered(id), listOf(id), toTrash = false))
                // On the phone, only the person can take it back: they are right here.
                phone.sort(asked = library.isLocal)
                refresh {
                    it.copy(
                        removed = it.removed?.map { photo -> if (photo.id == id) photo.copy(isBack = true) else photo },
                        removedLost = false,
                    )
                }
            } catch (e: IOException) {
                journal.log("Not recovered", e)
                state.update { it.copy(removedLost = true) }
            }
        }
    }

    /** Those put aside on the phone go to the trash of Immich too, or stay there for good. */
    fun followLeftovers(toTrash: Boolean) {
        val trash = library.bin() ?: return
        val leftovers = library.leftovers
        val ids = leftovers.toSet()
        state.update { it.copy(leftovers = 0) }
        scope.launch {
            try {
                ids.chunked(LEFTOVERS).forEach { some ->
                    val decision =
                        if (toTrash) Decision(emptySet(), some.toSet()) else Decision(some.toSet(), emptySet())
                    val done = withContext(Dispatchers.IO) { trash.apply(decision) }
                    journal.note("Leftovers: ${done.trashed.size} in the trash of ${some.size}")
                    leftovers -= some.toSet()
                }
            } catch (e: TrashOffException) {
                journal.log("Leftovers not applied", e)
                state.update { it.copy(trashTrouble = TrashTrouble.OFF, leftovers = leftovers.size) }
            } catch (e: IOException) {
                journal.log("Leftovers not applied", e)
                state.update { it.copy(leftovers = leftovers.size) }
            }
        }
    }

    private companion object {
        const val FIRST_REST = 5_000L
        const val LONGEST_REST = 60_000L

        /** Photos sent to the trash of Immich at once. */
        const val LEFTOVERS = 100

        /** Enough to repair a mistake of the day; the rest is in Immich. */
        const val REMOVED = 30
    }
}
