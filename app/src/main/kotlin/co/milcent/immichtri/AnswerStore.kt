package co.milcent.immichtri

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import co.milcent.immichtri.engine.Advice
import co.milcent.immichtri.engine.Answer
import co.milcent.immichtri.engine.Confidence
import co.milcent.immichtri.engine.Photo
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
    /** Local day of the answer, since 1970: for the home screen only, it is not sent with the results. */
    val day: Long? = null,
    /** Size of the photos not kept, in bytes; null until the library tells it. */
    val spareBytes: Long? = null,
) {
    constructor(advice: Advice, kept: Set<String>, opened: Boolean, day: Long) : this(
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
        day = day,
        spareBytes = advice.photos.filter { it.id !in kept }.sumOf { it.fileSize },
    )

    val spare: Set<String> get() = photos.toSet() - kept.toSet()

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

    /** Photos sorted on each of the last seven days, [today] at the end. */
    fun week(today: Long): List<Int> =
        List(7) { n ->
            answers.filter { it.day == today - 6 + n }.flatMapTo(HashSet()) { it.photos }.size
        }

    /** Scenes where the person kept exactly what was proposed. */
    val agreed: Int get() = answers.count { it.kept.toSet() == (it.proposed ?: listOf(it.best)).toSet() }

    /** With the sizes missing from older answers, now that the library is known. */
    fun sized(library: List<Photo>): Session {
        val missing = answers.filter { it.spareBytes == null }.flatMapTo(HashSet()) { it.spare }
        if (missing.isEmpty()) return this
        val sizes = library.filter { it.id in missing }.associate { it.id to it.fileSize }
        return copy(
            answers =
                answers.map { answer ->
                    if (answer.spareBytes == null) {
                        answer.copy(spareBytes = answer.spare.sumOf { sizes[it] ?: 0 })
                    } else {
                        answer
                    }
                },
        )
    }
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
            out.write(encode(session).encodeToByteArray())
            file.finishWrite(out)
        } catch (e: IOException) {
            file.failWrite(out)
            throw e
        }
    }

    /** What the person sends: when they sorted is nobody's business. */
    fun export(session: Session): String = encode(session.copy(answers = session.answers.map { it.copy(day = null) }))

    private fun encode(session: Session) = JSON.encodeToString(Session.serializer(), session)

    fun clear() = file.delete()

    private companion object {
        val JSON = Json { ignoreUnknownKeys = true }
    }
}
