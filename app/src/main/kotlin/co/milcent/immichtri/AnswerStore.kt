package co.milcent.immichtri

import android.content.Context
import android.util.AtomicFile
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
    val kept: List<String>,
    /** The advice was on screen: this answer says nothing about the engine. */
    val adviceSeen: Boolean = false,
) {
    constructor(advice: Advice, kept: Set<String>, adviceSeen: Boolean) : this(
        confidence = advice.confidence.name,
        photos = advice.photos.map { it.id },
        advisedRemoval = advice.remove.toList(),
        best = advice.best.id,
        reasons = advice.reasons.map { it.name },
        details =
            advice.details.mapValues { (_, detail) ->
                SavedDetail(detail.verdict.name, detail.values.mapKeys { it.key.name })
            },
        kept = kept.toList(),
        adviceSeen = adviceSeen,
    )

    fun toAnswer() = Answer(Confidence.valueOf(confidence), photos.toSet(), advisedRemoval.toSet(), best, kept.toSet())
}

@Serializable
data class Session(
    val seed: Long,
    val answers: List<SavedAnswer> = emptyList(),
    /** Photos already compared without finding a scene. */
    val nothing: Set<String> = emptySet(),
) {
    val seen: Set<String> get() = nothing + answers.flatMap { it.photos }
}

class AnswerStore(
    context: Context,
) {
    private val file = AtomicFile(File(context.filesDir, "answers.json"))

    fun load(): Session =
        try {
            JSON.decodeFromString(Session.serializer(), file.readFully().decodeToString())
        } catch (_: IOException) {
            Session(System.currentTimeMillis())
        } catch (_: SerializationException) {
            Session(System.currentTimeMillis())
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
