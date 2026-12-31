package co.milcent.florilege

import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.Confidence
import co.milcent.florilege.engine.Evaluation
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.engine.Score
import co.milcent.florilege.immich.Album
import co.milcent.florilege.immich.ConnectionProblem
import co.milcent.florilege.immich.LibraryCount
import co.milcent.florilege.immich.Order
import co.milcent.florilege.immich.Selection
import co.milcent.florilege.immich.Server
import java.time.LocalDate
import java.time.YearMonth

/** How a person signs in. */
enum class Way { PASSWORD, SSO, KEY }

data class UiState(
    val signedIn: Boolean = false,
    val signingIn: Boolean = false,
    val problem: ConnectionProblem? = null,
    /** Rights that the key given by the person lacks. */
    val missingRights: List<String> = emptyList(),
    /** Of the last connection. */
    val way: Way = Way.PASSWORD,
    /** To be opened in the browser, once. */
    val ssoPage: String? = null,
    /** Known from an earlier connection. */
    val address: String? = null,
    /** The Immich to sign in to, once found; before, its address is asked. */
    val server: Server? = null,
    val userName: String = "",
    val library: LibraryCount? = null,
    /** Old photos for the home screen. */
    val memories: MemoryState = MemoryState(),
    /** Photos of the validated scenes, and those among them that were not kept. */
    val sorted: Int = 0,
    val spare: Int = 0,
    val spareBytes: Long = 0,
    val today: LocalDate = LocalDate.now(),
    /** Outside, when it is known: only for the drawings. */
    val season: Season? = null,
    /** Photos sorted on each of the last seven days, [today] at the end. */
    val week: List<Int> = emptyList(),
    /** Days in a row with some sorting. */
    val run: Int = 0,
    val trophies: Set<Trophy> = emptySet(),
    /** 0..1 for each trophy. */
    val towards: Map<Trophy, Float> = emptyMap(),
    /** What the last OK brought, until it was seen. */
    val reward: Reward? = null,
    /** Trophies just won, each to be shown on the whole screen. */
    val prizes: List<Trophy> = emptyList(),
    /** The challenge that was just won, told the same way, before them. */
    val challengeWon: Challenge? = null,
    /** Scenes where the proposal was kept as it is. */
    val agreed: Int = 0,
    /** Scenes ready to be shown, the current one first. */
    val waiting: List<Advice> = emptyList(),
    /** Put aside: they come back once there is nothing else. */
    val later: List<Advice> = emptyList(),
    val answered: Int = 0,
    /** What the person changed, by first photo of the scene; the others keep the proposal. */
    val changes: Map<String, Set<String>> = emptyMap(),
    /** Scenes validated in one go. */
    val seriesSize: Int = TriViewModel.SERIES_SIZES[1],
    val canGoBack: Boolean = false,
    val finished: Boolean = false,
    val connectionLost: Boolean = false,
    /** The album being sorted was removed in Immich: this is the whole library again. */
    val albumGone: Boolean = false,
    /** The first scenes were put aside: they are not lost. */
    val tellsLater: Boolean = false,
    /** Something that was asked for could not be done. */
    val mishap: Mishap? = null,
    /** The phone refused to keep the last answers. */
    val notSaved: Boolean = false,
    val scores: Map<Confidence, Score> = emptyMap(),
    val order: Order = Order.SURPRISE,
    /** A newer version of the app, and what is being done with it. */
    val update: Update? = null,
    /** Option: look for updates; null when this build has none. */
    val checkUpdates: Boolean? = null,
    /** The last look for updates, when the person asked for it. */
    val updateSearch: UpdateSearch? = null,
    /** Option: what is not kept goes to the trash of Immich, else this is only a trial. */
    val trash: Boolean = false,
    /** What the login proposes: the trash, unless the person did without it the last time. */
    val wantsTrash: Boolean = true,
    /** Days in the trash; null until the server tells it. */
    val trashDays: Int? = null,
    /** The person wants the trash, and must sign in once more for that. */
    val asksTrash: Boolean = false,
    /** Signing in once more, but only for the rights that [kept] and [family] need. */
    val renewsKey: Boolean = false,
    /** Where the figures are kept, beside this phone. */
    val kept: Kept = Kept.UNKNOWN,
    val family: FamilyState = FamilyState(),
    val trashTrouble: TrashTrouble? = null,
    /** Answers that Immich does not know yet, photos in its trash, and photos put aside during the trial. */
    val pending: Int = 0,
    val trashed: Int = 0,
    val aside: Int = 0,
    val tidy: TidyState? = null,
    val challenge: Challenge? = null,
    /** The months with photos, the latest first, without the one that is not over; null until they are known. */
    val months: List<YearMonth>? = null,
    val monthsLost: Boolean = false,
    /** Those gone through to the end, and when: see [Past.months]. */
    val monthsDone: Map<String, Long> = emptyMap(),
    /** This Immich can look for the photos taken as a reminder. */
    val hasReminders: Boolean = false,
    val phone: PhoneState = PhoneState(),
    /** The part of the library being sorted; null for all of it. */
    val selection: Selection? = null,
    /** To choose from; null until they are known. */
    val albums: List<Album>? = null,
    val albumsLost: Boolean = false,
    /** Photos taken each year, when it is known. */
    val years: Map<Int, Int>? = null,
    /** Albums left out of [albums]: nothing to sort there until Immich changes them. */
    val albumsDone: Int = 0,
    /** The last photos sent to the trash, for the person who wants one back; null until they are known. */
    val removed: List<Removed>? = null,
    /** Immich did not answer about [removed]. */
    val removedLost: Boolean = false,
    /** Option: the details of the choice are open from the start. */
    val alwaysExplain: Boolean = false,
    /** Option: small animals come by now and then. */
    val visits: Boolean = true,
    /** On its way, until it was seen. */
    val visitor: Visitor? = null,
    /** Times each one was met. */
    val met: Map<Visitor, Int> = emptyMap(),
    /** The photos of the phone are sorted, without Immich. */
    val isLocal: Boolean = false,
    /** They are to be linked to Immich: the login is on screen. */
    val asksImmich: Boolean = false,
    /** Put aside before the phone was linked to Immich, and still in there. */
    val leftovers: Int = 0,
    /** What Android is about to be asked for, once the person knows why. */
    val asking: Ask? = null,
    /** Android said no to it. */
    val isRefused: Boolean = false,
    /** Photos compared since the app was opened. */
    val looked: Int = 0,
    /** Of them, those since the last scene that was found. */
    val lookedInVain: Int = 0,
    /** The first search goes on when the app is left. */
    val goesOn: Boolean = false,
    /** The next visits get ready while the phone charges; null where that is not possible. */
    val prepares: Boolean? = null,
    /** The last time it did. */
    val prepared: Prepared? = null,
    /** The person was asked about it, or answered in the options. */
    val chargeTold: Boolean = true,
    /** Android shows the notifications of the app. */
    val canTell: Boolean = false,
) {
    /** The nearest first: something to win soon. */
    val nextTrophies: List<Trophy> get() =
        (Trophy.entries - trophies).sortedByDescending { towards[it] ?: 0f }.take(3)

    /** Nothing plays those of the phone here. */
    val hasFilms: Boolean get() = !isLocal && (library?.videos ?: 0) > 0

    /** Once the person knows what the series are, and only once. */
    val offersCharge: Boolean get() = signedIn && answered > 0 && !goesOn && !chargeTold

    /** Without Immich, there is nobody else. */
    val hasFamily: Boolean get() = !isLocal

    val series: List<Advice> get() = waiting.take(seriesSize)

    /** The scenes on screen are put aside, the next ones take their place. */
    fun renewed() = copy(waiting = waiting.drop(seriesSize), later = later + series)

    /** What was put aside, once there is nothing else. */
    fun broughtBack() = if (finished && waiting.isEmpty()) copy(waiting = later, later = emptyList()) else this

    /** Nothing more will join the series. */
    val seriesReady: Boolean get() = waiting.size >= seriesSize || finished || connectionLost

    /** A few scenes are enough to go on: a fast hand does not wait for the others. Fewer are too, after [PATIENCE]. */
    val canAccept: Boolean get() = seriesReady || waiting.size >= TriViewModel.ENOUGH

    fun kept(scene: Advice): Set<String> = changes[scene.key] ?: scene.chosen
}

/** What was ready when the work under charge last ended, or was cut. */
data class Prepared(
    val at: Long,
    val series: Int,
)

/** A photo in the trash, or out of it again. */
data class Removed(
    val id: String,
    val isBack: Boolean = false,
)

/** Told in a dialog: a touch always shows something. */
enum class Mishap(
    val text: Int,
) {
    NO_ROOM(R.string.mishap_room),
    NO_SETTINGS(R.string.mishap_settings),
    NO_BROWSER(R.string.mishap_browser),
}

enum class UpdateSearch { RUNNING, NONE, FAILED }

/** Nothing goes to the trash meanwhile. */
enum class TrashTrouble {
    /** Turned off on the server, which would delete for good. */
    OFF,

    /** The key lost its rights. */
    REFUSED,
}

data class Update(
    val release: Release,
    val step: Step = Step.READY,
) {
    enum class Step { READY, WORKING, FAILED }
}

internal val Advice.key: String get() = photos.first().id

/** To sign in once more where the person already did. */
internal fun UiState.at(address: String?) = copy(address = address, server = address?.let { Server(it) })

/** The figures of [session]; [earlier]: photos sorted that it does not tell. */
internal fun UiState.with(
    session: Session,
    earlier: Int,
    today: LocalDate,
) = copy(
    answered = session.count,
    sorted = session.sorted + earlier,
    spare = session.spare,
    spareBytes = session.spareBytes,
    today = today,
    season = Season.of(today),
    week = session.week(today.toEpochDay()),
    run = session.run(today.toEpochDay()),
    trophies = Trophy.of(session),
    towards = Trophy.entries.associateWith { trophy -> trophy.progress(session) },
    agreed = session.agreed,
    scores = Evaluation.score(session.scenes.map { it.toAnswer() }),
    pending = session.pending,
    aside = session.aside,
    challenge = Challenge.of(today.toEpochDay(), session, trash),
    monthsDone = session.months,
)

/**
 * Many series may wait since the last charge. For who wants the recent photos first, those taken since come before them, but
 * never in the middle of the series on screen.
 */
internal fun UiState.found(scenes: List<Advice>): UiState {
    fun Advice.date() = photos.maxOf { it.takenAt }
    val since = today.minusDays(RECENT).toEpochDay() * DAY
    val (first, last) = scenes.partition { order == Order.RECENT && it.date() >= since }
    val all = waiting.toMutableList()
    for (scene in first) {
        val at = (seriesSize until all.size).firstOrNull { all[it].date() < scene.date() }
        all.add(at ?: all.size, scene)
    }
    return copy(waiting = all + last)
}

/** The copies go among the other scenes, one in [EVERY], and never in the middle of the series on screen. */
internal fun UiState.withCopies(scenes: List<Advice>): UiState {
    val all = waiting.toMutableList()
    for (scene in scenes) {
        val at = maxOf(seriesSize, all.indexOfLast { it.isCopies } + EVERY)
        all.add(minOf(at, all.size), scene)
    }
    return copy(waiting = all)
}

internal const val EVERY = 5

/** Days: the older ones are not in the order of their dates, see [Order]. */
private const val RECENT = 90L
private const val DAY = 24 * 3_600_000L

/** What was won since [before] has a screen of its own. */
internal fun UiState.celebrating(before: UiState) =
    copy(
        prizes = (prizes + (trophies - before.trophies)).distinct(),
        challengeWon = challenge?.takeIf { it.isWon && before.challenge?.isWon == false } ?: challengeWon,
    )

internal fun UiState.prizeSeen() =
    if (challengeWon !=
        null
    ) {
        copy(challengeWon = null)
    } else {
        copy(prizes = prizes.drop(1))
    }
