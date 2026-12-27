package co.milcent.immichtri

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import co.milcent.immichtri.engine.Advice
import co.milcent.immichtri.engine.Answer
import co.milcent.immichtri.engine.Confidence
import co.milcent.immichtri.engine.Photo
import co.milcent.immichtri.immich.Clutter
import co.milcent.immichtri.immich.Decision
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
    /** Seconds between each photo and the first one: two moments or one burst. */
    val seconds: List<Long> = emptyList(),
    /** To be done in Immich, and not only an answer of the trial. */
    val real: Boolean = false,
    /** Done in Immich. */
    val applied: Boolean = false,
    /** How many are in the trash, once [applied]. */
    val trashed: Int = 0,
    /** Found by the cleaning, by itself and not in a scene: it says nothing of the engine's choices. */
    val clutter: String? = null,
) {
    constructor(advice: Advice, kept: Set<String>, opened: Boolean, day: Long, real: Boolean = false) : this(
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
        seconds = advice.photos.map { (it.takenAt - advice.photos.minOf { first -> first.takenAt }) / 1_000 },
        real = real,
    )

    /** One photo of the cleaning, always done for real. */
    constructor(photo: Photo, isKept: Boolean, clutter: Clutter, day: Long) : this(
        confidence = Confidence.UNSURE.name,
        photos = listOf(photo.id),
        advisedRemoval = listOf(photo.id),
        best = photo.id,
        reasons = emptyList(),
        proposed = emptyList(),
        kept = if (isKept) listOf(photo.id) else emptyList(),
        opened = true,
        day = day,
        spareBytes = if (isKept) 0 else photo.fileSize,
        real = true,
        clutter = clutter.name,
    )

    val spare: Set<String> get() = photos.toSet() - kept.toSet()

    val decision: Decision get() = Decision(kept.toSet(), spare)

    val isWaiting: Boolean get() = real && !applied

    fun toAnswer() =
        Answer(
            confidence = Confidence.valueOf(confidence),
            photos = photos.toSet(),
            advisedRemoval = proposed?.let { photos.toSet() - it.toSet() } ?: advisedRemoval.toSet(),
            best = best,
            kept = kept.toSet(),
        )
}

/** An answer taken back, that Immich may already know. */
@Serializable
data class Undone(
    val kept: Set<String>,
    val spare: Set<String>,
)

@Serializable
data class Session(
    val answers: List<SavedAnswer> = emptyList(),
    /** Photos already compared without finding a scene. */
    val nothing: Set<String> = emptySet(),
    /** Rules of the engine that found [nothing]: others may see a scene there. */
    val rules: Int = 0,
    /** To be put back in Immich, before anything else is done there. */
    val undone: List<Undone> = emptyList(),
) {
    /** Those that judge the engine. */
    val scenes: List<SavedAnswer> get() = answers.filter { it.clutter == null }

    val answered: Set<String> get() = answers.flatMapTo(HashSet()) { it.photos }

    /** Photos sorted on each of the last seven days, [today] at the end. */
    fun week(today: Long): List<Int> =
        List(7) { n ->
            answers.filter { it.day == today - 6 + n }.flatMapTo(HashSet()) { it.photos }.size
        }

    private val byDay: Map<Long, Int> get() =
        answers.filter { it.day != null }.groupBy { it.day!! }.mapValues { (_, day) -> day.sumOf { it.photos.size } }

    /** The most photos sorted in one day. */
    val bestDay: Int get() = byDay.values.maxOrNull() ?: 0

    /** What Immich does not know yet. */
    val pending: Int get() = undone.size + answers.count { it.isWaiting }

    val trashed: Int get() = answers.sumOf { it.trashed }

    /** Photos put aside during the trial, still in the library. */
    val aside: Int get() = answers.filter { !it.real }.flatMapTo(HashSet()) { it.spare }.size

    /** Photos that carry the tag because of these answers. */
    val tagged: Int get() = answers.filter { it.applied }.sumOf { it.photos.size - it.trashed }

    /** The last photos sent to the trash, the latest first. */
    fun lastTrashed(count: Int): List<String> =
        answers
            .asReversed()
            .asSequence()
            .filter { it.trashed > 0 }
            .flatMap { it.spare }
            .take(count)
            .toList()

    /** [id] is out of the trash: after all, it was to be kept. */
    fun recovered(id: String): Session {
        val index = answers.indexOfFirst { it.applied && id in it.spare }
        if (index < 0) return this
        val answer = answers[index]
        val left = answer.spare.size - 1
        val changed =
            answer.copy(
                kept = answer.kept + id,
                trashed = maxOf(0, answer.trashed - 1),
                spareBytes = answer.spareBytes?.let { it * left / (left + 1) },
            )
        return copy(answers = answers.toMutableList().also { it[index] = changed })
    }

    /** Without the answers to [sets] of photos; what Immich was to do of them is to be undone. */
    fun without(sets: Collection<Set<String>>): Session {
        val (back, left) = answers.partition { it.photos.toSet() in sets }
        return copy(
            answers = left,
            undone = undone + back.filter { it.real }.map { Undone(it.kept.toSet(), it.spare) },
        )
    }

    /**
     * [answer] is done; it may have been taken back in the meantime. Even given again since, it is then not done: the
     * photos are about to come back first.
     */
    fun applied(
        answer: SavedAnswer,
        trashed: Int,
    ): Session {
        if (undone.any { it.kept + it.spare == answer.photos.toSet() }) return this
        val index = answers.indexOfFirst { it.isWaiting && it.photos == answer.photos && it.kept == answer.kept }
        if (index < 0) return this
        val done = answers[index].copy(applied = true, trashed = trashed)
        return copy(answers = answers.toMutableList().also { it[index] = done })
    }

    val spareBytes: Long get() = answers.sumOf { it.spareBytes ?: 0 }

    /** The most days in a row. */
    val longestRun: Int get() {
        val days = byDay.keys
        return days.filter { it - 1 !in days }.maxOfOrNull { runFrom(it, days, 1) } ?: 0
    }

    /** Days in a row up to [today], or to yesterday: today is not over. */
    fun run(today: Long): Int = byDay.keys.let { days -> runFrom(if (today in days) today else today - 1, days, -1) }

    private fun runFrom(
        day: Long,
        days: Set<Long>,
        step: Int,
    ) = generateSequence(day) { it + step }.takeWhile { it in days }.count()

    /** Scenes where the person kept exactly what was proposed. */
    val agreed: Int get() = scenes.count { it.kept.toSet() == (it.proposed ?: listOf(it.best)).toSet() }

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
            val saved = JSON.decodeFromString(Session.serializer(), file.readFully().decodeToString())
            if (saved.rules == RULES) saved else saved.copy(nothing = emptySet(), rules = RULES)
        } catch (_: IOException) {
            Session(rules = RULES)
        } catch (_: SerializationException) {
            // Hours of work: the next save must not erase what could still be repaired.
            if (!file.baseFile.renameTo(damaged)) Log.w("TriPhotos", "Damaged answers not put aside")
            Session(rules = RULES)
        }

    fun save(session: Session) {
        val out = file.startWrite()
        try {
            out.write(JSON.encodeToString(Session.serializer(), session).encodeToByteArray())
            file.finishWrite(out)
        } catch (e: IOException) {
            file.failWrite(out)
            throw e
        }
    }

    fun clear() = file.delete()

    companion object {
        /** To raise when the engine puts photos together that it left apart before. */
        const val RULES = 2
        private val JSON = Json { ignoreUnknownKeys = true }
    }
}
