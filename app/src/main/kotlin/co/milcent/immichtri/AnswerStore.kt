package co.milcent.immichtri

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import co.milcent.immichtri.engine.Advice
import co.milcent.immichtri.engine.Answer
import co.milcent.immichtri.engine.Confidence
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

@Serializable
data class SavedDetail(
    val verdict: String,
    val values: Map<String, Double>,
)

/** One answered scene: identifiers and figures only, no picture, name or place. */
@Serializable
data class SavedAnswer(
    val confidence: String,
    val photos: List<String>,
    val advisedRemoval: List<String>,
    val best: String,
    val reasons: List<String>,
    val details: Map<String, SavedDetail> = emptyMap(),
    /** Kept if the person only says OK; null in the answers of the first test version. */
    val proposed: List<String>? = null,
    val kept: List<String>,
    /** The person looked at this scene on its own, not only among the others of the series. */
    val opened: Boolean = false,
) {
    constructor(advice: Advice, kept: Set<String>, opened: Boolean) : this(
        confidence = advice.confidence.name,
        photos = advice.photos.map { it.id },
        advisedRemoval = advice.remove.toList(),
        best = advice.best.id,
        reasons = advice.reasons.map { it.name },
        details =
            advice.details.mapValues { (_, detail) ->
                SavedDetail(detail.verdict.name, detail.values.mapKeys { it.key.name })
            },
        proposed = advice.chosen.toList(),
        kept = kept.toList(),
        opened = opened,
    )

    fun toAnswer() =
        Answer(
            confidence = Confidence.valueOf(confidence),
            photos = photos.toSet(),
            advisedRemoval = proposed?.let { photos.toSet() - it.toSet() } ?: advisedRemoval.toSet(),
            best = best,
            kept = kept.toSet(),
        )
}

@Serializable
data class Session(
    val answers: List<SavedAnswer> = emptyList(),
    /** Photos already compared without finding a scene. */
    val nothing: Set<String> = emptySet(),
) {
    val answered: Set<String> get() = answers.flatMapTo(HashSet()) { it.photos }
}

class AnswerStore(
    context: Context,
) {
    private val file = AtomicFile(File(context.filesDir, "answers.json"))
    private val damaged = File(context.filesDir, "answers.damaged.json")

    fun load(): Session =
        try {
            JSON.decodeFromString(Session.serializer(), file.readFully().decodeToString())
        } catch (_: IOException) {
            Session()
        } catch (_: SerializationException) {
            // Hours of work: the next save must not erase what could still be repaired.
            if (!file.baseFile.renameTo(damaged)) Log.w("TriPhotos", "Damaged answers not put aside")
            Session()
        }

    fun save(session: Session) {
        val out = file.startWrite()
        try {
            out.write(export(session).encodeToByteArray())
            file.finishWrite(out)
        } catch (e: IOException) {
            file.failWrite(out)
            throw e
        }
    }

    fun export(session: Session): String = JSON.encodeToString(Session.serializer(), session)

    fun clear() = file.delete()

    private companion object {
        val JSON = Json { ignoreUnknownKeys = true }
    }
}
