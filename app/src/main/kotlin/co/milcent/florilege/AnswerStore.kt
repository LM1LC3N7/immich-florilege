package co.milcent.florilege

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.Answer
import co.milcent.florilege.engine.Confidence
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.immich.Clutter
import co.milcent.florilege.immich.Decision
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneOffset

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
    /** When the photos were taken, for a trophy only: like [day], it is not sent with the results. */
    val years: Set<Int> = emptySet(),
) {
    constructor(advice: Advice, kept: Set<String>, opened: Boolean, day: Long, real: Boolean = false) : this(
        confidence = advice.confidence.name,
        photos = advice.photos.map { it.id },
        advisedRemoval = advice.remove.toList(),
        best = advice.best.id,
        reasons = advice.reasons.map { it.name },
        clutter = if (advice.isCopies) COPIES else null,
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
        years = advice.photos.mapTo(HashSet(), ::year),
    )

    /** One photo of the cleaning, always done for real. */
    constructor(photo: Photo, isKept: Boolean, clutter: Clutter, day: Long) : this(
        confidence = Confidence.UNSURE.name,
        photos = listOf(photo.id),
        advisedRemoval = listOf(photo.id),
        best = photo.id,
        reasons = emptyList(),
        proposed = emptyList(),
        kept = listOfNotNull(photo.id.takeIf { isKept }),
        opened = true,
        day = day,
        spareBytes = if (isKept) 0 else photo.fileSize,
        real = true,
        clutter = clutter.name,
        years = setOf(year(photo)),
    )

    /** By its name: another version may know other ones. */
    val isFilm: Boolean get() = clutter?.startsWith("VIDEO") == true

    val spare: Set<String> get() = photos.toSet() - kept.toSet()

    val spareCount: Int get() = photos.count { it !in kept }

    /** Copies at any date: only what goes is dealt with, see [Decision.sorts]. */
    private val sorts: Boolean get() = clutter != COPIES

    /** Photos dealt with by this answer. */
    val sorted: List<String> get() = if (sorts) photos else photos.filter { it !in kept }

    /** The person kept exactly what was proposed. */
    val isAgreed: Boolean get() = kept.toSet() == (proposed ?: listOf(best)).toSet()

    val decision: Decision get() = Decision(kept.toSet(), spare, sorts)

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

/** Instead of the name of a [Clutter]: found among the scenes, but it says nothing of the engine's choices either. */
private const val COPIES = "PHOTO_COPIES"

/** The time of a photo is a local one, counted as if it were UTC. */
private fun year(photo: Photo) = Instant.ofEpochMilli(photo.takenAt).atOffset(ZoneOffset.UTC).year

/** An answer taken back, that Immich may already know. */
@Serializable
data class Undone(
    val kept: Set<String>,
    val spare: Set<String>,
    val sorts: Boolean = true,
)

/**
 * The sum of the answers too old to be taken back. After years of sorting, a file with each of them would be written again
 * at each OK; their photos are in a [PhotoLog].
 */
@Serializable
data class Past(
    val photos: Int = 0,
    val spare: Int = 0,
    val spareBytes: Long = 0,
    val trashed: Int = 0,
    val tagged: Int = 0,
    val scenes: Int = 0,
    val agreed: Int = 0,
    val cleaned: Int = 0,
    /** Videos sorted among the videos, copies put aside, and the room that all of them left. */
    val films: Int = 0,
    val filmCopies: Int = 0,
    val filmBytes: Long = 0,
    /** Photos sorted on each day. */
    val days: Map<Long, Int> = emptyMap(),
    val years: Set<Int> = emptySet(),
    /** Months gone through to the end ("2019-06"), and the day it was done. */
    val months: Map<String, Long> = emptyMap(),
    /** Days when the challenge was won. */
    val wins: Set<Long> = emptySet(),
) {
    operator fun plus(answers: List<SavedAnswer>): Past {
        val scenes = answers.filter { it.clutter == null }
        return copy(
            photos = photos + answers.sumOf { it.sorted.size },
            spare = spare + answers.sumOf { it.spareCount },
            spareBytes = spareBytes + answers.sumOf { it.spareBytes ?: 0 },
            trashed = trashed + answers.sumOf { it.trashed },
            tagged = tagged + answers.filter { it.applied }.sumOf { it.sorted.size - it.trashed },
            scenes = this.scenes + scenes.size,
            agreed = agreed + scenes.count { it.isAgreed },
            cleaned = cleaned + answers.count { it.clutter != null && it.clutter != COPIES && it.spareCount > 0 },
            films = films + films(answers).sumOf { it.photos.size },
            filmCopies =
                filmCopies +
                    answers
                        .filter {
                            it.clutter == Clutter.VIDEO_COPIES.name
                        }.sumOf { it.spareCount },
            filmBytes = filmBytes + films(answers).sumOf { it.spareBytes ?: 0 },
            days =
                (days.keys + answers.mapNotNull { it.day }).associateWith { day ->
                    (days[day] ?: 0) + answers.filter { it.day == day }.sumOf { it.sorted.size }
                },
            years = years + answers.flatMap { it.years },
        )
    }

    private fun films(answers: List<SavedAnswer>) = answers.filter { it.isFilm }

    operator fun plus(other: Past) =
        Past(
            photos = photos + other.photos,
            spare = spare + other.spare,
            spareBytes = spareBytes + other.spareBytes,
            trashed = trashed + other.trashed,
            tagged = tagged + other.tagged,
            scenes = scenes + other.scenes,
            agreed = agreed + other.agreed,
            cleaned = cleaned + other.cleaned,
            films = films + other.films,
            filmCopies = filmCopies + other.filmCopies,
            filmBytes = filmBytes + other.filmBytes,
            days = (days.keys + other.days.keys).associateWith { (days[it] ?: 0) + (other.days[it] ?: 0) },
            years = years + other.years,
            months = other.months + months,
            wins = wins + other.wins,
        )
}

@Serializable
data class Session(
    val answers: List<SavedAnswer> = emptyList(),
    /** Photos already compared without finding a scene, in the files of the first versions: now in a [PhotoLog]. */
    val nothing: Set<String> = emptySet(),
    /** Rules of the engine that found [nothing]: others may see a scene there. */
    val rules: Int = 0,
    /** To be put back in Immich, before anything else is done there. */
    val undone: List<Undone> = emptyList(),
    val past: Past = Past(),
    /** Photos whose copy on the phone is to be put in its trash (true) or taken out of it. */
    val phone: Map<String, Boolean> = emptyMap(),
    /** What the same person sorted on other phones, or on this one before the app was installed again: see [Backup]. */
    val elsewhere: Past = Past(),
) {
    /** Those that judge the engine. */
    val scenes: List<SavedAnswer> get() = answers.filter { it.clutter == null }

    /** Those of [past] are not among them. */
    val answered: Set<String> by lazy { answers.flatMapTo(HashSet()) { it.sorted } }

    private val here: Past by lazy { past + answers }
    private val sum: Past by lazy { here + elsewhere }

    /** What this phone did for good. What was only tried out, or not done yet, comes back after a new installation. */
    val done: Past get() = past + answers.filter { it.applied }

    /** Photos sorted since the beginning, and those among them that were not kept. */
    val sorted: Int get() = sum.photos
    val spare: Int get() = sum.spare

    /** Scenes answered on this phone since the beginning. */
    val count: Int get() = here.scenes

    /** Photos put aside by the cleaning. */
    val cleaned: Int get() = sum.cleaned

    val films: Int get() = sum.films
    val filmCopies: Int get() = sum.filmCopies
    val filmBytes: Long get() = sum.filmBytes

    val months: Map<String, Long> get() = sum.months
    val wins: Set<Long> get() = sum.wins

    /** What was done with one touch today. */
    fun today(day: Long): List<SavedAnswer> = answers.filter { it.day == day }

    /** Photos sorted on [day], on any phone. */
    fun sortedOn(day: Long): Int = byDay[day] ?: 0

    fun withMonth(
        month: String,
        day: Long,
    ) = if (month in past.months) this else copy(past = past.copy(months = past.months + (month to day)))

    fun withWin(day: Long) = if (day in past.wins) this else copy(past = past.copy(wins = past.wins + day))

    /** Years when the sorted photos were taken. */
    val years: Set<Int> get() = sum.years

    /** With the new answers; those that get too old leave through [archive], which must remember their photos. */
    fun with(
        given: List<SavedAnswer>,
        archive: (List<String>) -> Unit,
    ): Session {
        val all = answers + given
        val old = all.take(maxOf(0, all.size - RECENT))
        // What is still to be done, or only an answer of the trial that can become a real one, stays.
        val (done, waiting) = old.partition { it.applied }
        // Not one by one: the photos are written each time.
        if (done.size < ARCHIVED) return copy(answers = all)
        archive(done.flatMap { it.sorted })
        return copy(answers = waiting + all.drop(old.size), past = past + done)
    }

    /**
     * The sum alone, for photos that get other names. What was only tried out, or not done yet, leaves the count: those photos
     * come back.
     */
    fun settled() = Session(rules = rules, past = done.copy(tagged = 0), elsewhere = elsewhere)

    /** Photos sorted on each of the last seven days, [today] at the end. */
    fun week(today: Long): List<Int> = List(7) { n -> byDay[today - 6 + n] ?: 0 }

    private val byDay: Map<Long, Int> get() = sum.days

    /** Days with some sorting. */
    val days: Set<Long> get() = byDay.keys

    /** The most photos sorted in one day. */
    val bestDay: Int get() = byDay.values.maxOrNull() ?: 0

    /** What Immich does not know yet. */
    val pending: Int get() = undone.size + answers.count { it.isWaiting }

    val trashed: Int get() = sum.trashed

    /** Photos put aside during the trial, still in the library. */
    val aside: Int get() = answers.filter { !it.real }.flatMapTo(HashSet()) { it.spare }.size

    /** Photos that carry the tag because of these answers. */
    val tagged: Int get() = sum.tagged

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
            undone = undone + back.filter { it.real }.map { Undone(it.kept.toSet(), it.spare, it.decision.sorts) },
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

    val spareBytes: Long get() = sum.spareBytes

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

    /** Those of [count] where the person kept exactly what was proposed, and those of all the phones. */
    val agreed: Int get() = here.agreed
    val agreedAnywhere: Int get() = sum.agreed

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

    companion object {
        /** Answers kept whole: enough to go back, to find a photo again, and to judge the engine. */
        const val RECENT = 1_000
        private const val ARCHIVED = 200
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
            if (!file.baseFile.renameTo(damaged)) Log.w("Florilege", "Damaged answers not put aside")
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
