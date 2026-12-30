package co.milcent.florilege

import android.content.Context
import co.milcent.florilege.engine.Advice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

/** What the person answered: in memory at once, on disk soon after. */
internal class Answers(
    context: Context,
    /** One write at a time. */
    private val writer: CoroutineScope,
    private val journal: Journal,
    /** False when the phone refused to keep the last answers. */
    private val onWritten: (Boolean) -> Unit,
) {
    private val store = AnswerStore(context)

    @Volatile
    var session = store.load()
        private set

    /** What the last write holds. */
    private var written: Session? = null

    /** Photos of the answers too old to be in [session]. */
    private val past = PhotoLog(File(context.filesDir, "answered.log"))

    operator fun contains(id: String) = id in session.answered || id in past

    /** Not kept, in the trash or still on its way there. */
    fun isSpare(id: String) = session.run { id in answered && answers.any { id in it.spare } }

    /** Of the copies of a photo, those that stay may have been sorted before. */
    fun isDone(scene: Advice) = scene.photos.any { if (scene.isCopies) isSpare(it.id) else it.id in this }

    fun add(given: List<SavedAnswer>) = save(session.with(given, past::add))

    fun save(next: Session) {
        session = next
        writer.launch {
            // Several decisions in a row are one write.
            val latest = session
            if (latest === written) return@launch
            try {
                // First: the answers no longer tell these photos.
                past.flush()
                store.save(latest)
                written = latest
                onWritten(true)
            } catch (e: IOException) {
                journal.log("Answers not saved", e)
                onWritten(false)
            }
        }
    }

    /** From the files of an earlier version, which held them: photos compared without finding a scene. */
    fun takeNothing(): Set<String> {
        val nothing = session.nothing
        if (nothing.isNotEmpty()) session = session.copy(nothing = emptySet())
        return nothing
    }

    /** In memory only, until [clear]. */
    fun forget() {
        session = Session(rules = AnswerStore.RULES)
    }

    /** From the disk: by the writer. */
    fun clear() {
        store.clear()
        past.clear()
    }
}
