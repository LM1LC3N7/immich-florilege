package co.milcent.florilege

import android.graphics.Bitmap
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.Confidence
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.immich.Clutter
import kotlinx.coroutines.delay

/** The parts of the app where nothing is compared; each has its place on the home screen. */
internal enum class TidyPart { CLEANING, VIDEOS, MONTHS }

/** The cleaning: what to clean, then page after page. */
@Composable
internal fun TidyScreen(
    part: TidyPart,
    state: UiState,
    actions: Actions,
    onLeave: () -> Unit,
) {
    val tidy = state.tidy
    BackHandler(onBack = if (tidy == null) onLeave else actions.leaveTidy)
    val goHome = {
        actions.rewardSeen()
        actions.leaveTidy()
        onLeave()
    }
    when {
        tidy == null && part == TidyPart.MONTHS -> MonthsScreen(state, actions, onLeave)
        tidy == null -> TidyMenu(part, state, actions, onLeave)
        state.reward != null -> TidyReward(state, state.reward, tidy, actions, goHome)
        tidy.found.isEmpty() && tidy.finished -> TidyEnd(state, tidy, actions, goHome)
        else -> Awake(tidy) { TidyPage(state, tidy, actions) }
    }
}

/**
 * The search stops with the screen, which goes dark long before the videos are compared. For a while only: a phone left on a
 * table must not be found empty.
 */
@Composable
private fun Awake(
    tidy: TidyState,
    content: @Composable () -> Unit,
) {
    var isRecent by remember(tidy.turn) { mutableStateOf(true) }
    LaunchedEffect(tidy.turn) {
        delay(LONG_WAIT)
        isRecent = false
    }
    val isOn = isRecent && tidy.clutter.isSets && !tidy.finished
    Box(if (isOn) Modifier.keepScreenOn() else Modifier, propagateMinConstraints = true) { content() }
}

/** After each page, as after a series. */
@Composable
private fun TidyReward(
    state: UiState,
    reward: Reward,
    tidy: TidyState,
    actions: Actions,
    onHome: () -> Unit,
) = RewardScreen(
    reward,
    state.season,
    visit = null,
    actions.picture,
    canGoBack = tidy.last > 0,
    toTrash = true,
    onGoOn = actions.rewardSeen,
    onUndo = actions.backTidy,
    onHome = onHome,
) {
    // Something that has an end.
    if (tidy.finished) {
        // None when the search ends meanwhile: the next screen says so.
        if (tidy.pages > 0) Text(pluralStringResource(R.plurals.tidy_pages, tidy.pages, tidy.pages))
    } else {
        TidyProgress(tidy, state, actions)
    }
}

@Composable
private fun TidyMenu(
    part: TidyPart,
    state: UiState,
    actions: Actions,
    onLeave: () -> Unit,
) = Page {
    val isFilms = part == TidyPart.VIDEOS
    Header(if (isFilms) R.string.videos_title else R.string.tidy_title, R.string.home, onLeave)
    if (state.trash) {
        Text(stringResource(R.string.tidy_text))
        state.clutters.filter { it.isVideo == isFilms }.forEach { clutter ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable(role = Role.Button) { actions.tidy(clutter) }
                    .padding(20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(clutter.title()), fontWeight = FontWeight.SemiBold)
                    Text(
                        stringResource(clutter.text()),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Icon(painterResource(R.drawable.ic_next), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val spared =
            when {
                isFilms -> R.string.videos_spared
                state.isLocal -> R.string.tidy_spared_phone
                else -> R.string.tidy_spared
            }
        Text(stringResource(spared), style = MaterialTheme.typography.bodyMedium)
        SafetyNote(state)
    } else {
        NeedsTrash(state, actions)
    }
}

/** Nothing to try out here: without the trash it would only be a list. */
@Composable
internal fun NeedsTrash(
    state: UiState,
    actions: Actions,
) {
    Text(stringResource(if (state.isLocal) R.string.tidy_needs_trash_phone else R.string.tidy_needs_trash))
    BigButton(R.string.tidy_turn_on) { actions.setTrash(true) }
}

/** Nothing reads text on the phone alone, and not every Immich looks for the reminders. */
private val UiState.clutters get() =
    Clutter.entries.filter {
        when (it) {
            Clutter.REMINDERS -> !isLocal && hasReminders
            Clutter.SCREENSHOTS, Clutter.BLURRED -> true
            Clutter.MONTH -> false
            else -> !isLocal
        }
    }

private fun Clutter.title() =
    when (this) {
        Clutter.PHOTO_COPIES -> R.string.tidy_copies
        Clutter.SCREENSHOTS -> R.string.tidy_screenshots
        Clutter.RECEIPTS -> R.string.tidy_receipts
        Clutter.BLURRED -> R.string.tidy_blurred
        Clutter.REMINDERS -> R.string.tidy_reminders
        Clutter.RECEIVED -> R.string.tidy_received
        Clutter.VIDEO_COPIES -> R.string.videos_copies
        Clutter.VIDEO_ALIKE -> R.string.videos_alike
        Clutter.VIDEO_SHORT -> R.string.videos_short
        Clutter.VIDEO_SCREENS -> R.string.videos_screens
        Clutter.VIDEO_RECEIVED -> R.string.videos_received
        Clutter.VIDEO_LARGE -> R.string.videos_large
        Clutter.MONTH -> R.string.months_title
    }

private fun Clutter.text() =
    when (this) {
        Clutter.PHOTO_COPIES -> R.string.tidy_copies_text
        Clutter.SCREENSHOTS -> R.string.tidy_screenshots_text
        Clutter.RECEIPTS -> R.string.tidy_receipts_text
        Clutter.BLURRED -> R.string.tidy_blurred_text
        Clutter.REMINDERS -> R.string.tidy_reminders_text
        Clutter.RECEIVED -> R.string.tidy_received_text
        Clutter.VIDEO_COPIES -> R.string.videos_copies_text
        Clutter.VIDEO_ALIKE -> R.string.videos_alike_text
        Clutter.VIDEO_SHORT -> R.string.videos_short_text
        Clutter.VIDEO_SCREENS -> R.string.videos_screens_text
        Clutter.VIDEO_RECEIVED -> R.string.videos_received_text
        Clutter.VIDEO_LARGE -> R.string.videos_large_text
        Clutter.MONTH -> R.string.months_text
    }

@Composable
private fun TidyState.title() = month?.let { monthName(it) } ?: stringResource(clutter.title())

/** The end is a celebration when something was done, as after a series. */
@Composable
private fun TidyEnd(
    state: UiState,
    tidy: TidyState,
    actions: Actions,
    onHome: () -> Unit,
) = Box(Modifier.fillMaxSize()) {
    TidySum(state, tidy, actions, onHome)
    if (tidy.won != null && !tidy.connectionLost) Confetti(tidy.won.sorted, isLarge = true, state.season)
}

@Composable
private fun TidySum(
    state: UiState,
    tidy: TidyState,
    actions: Actions,
    onHome: () -> Unit,
) = Ending({
    Header(tidy.title(), R.string.back, actions.leaveTidy)
    if (tidy.connectionLost) {
        News(R.string.lost_title)
    } else {
        val end =
            tidy.month?.let { stringResource(R.string.months_over, monthName(it)) }
                ?: stringResource(R.string.tidy_done)
        if (tidy.won == null) {
            Tick(88.dp)
            News(end)
        } else {
            Gains(tidy.won, toTrash = true, actions.picture) {}
            Text(end)
        }
    }
}) {
    TidyUndo(tidy, actions)
    SmallButton(R.drawable.ic_home, R.string.go_home, Modifier.fillMaxWidth(), onHome)
    val others = state.monthsLeft.filter { it != tidy.month }
    when {
        tidy.month == null -> {
            BigButton(
                if (tidy.clutter.isVideo) R.string.videos_other else R.string.tidy_other,
                onClick = actions.leaveTidy,
            )
        }

        others.isEmpty() -> {
            BigButton(R.string.months_all, onClick = actions.leaveTidy)
        }

        else -> {
            BigButton(R.string.months_next) { actions.tidyMonth(others.random()) }
            SecondButton(R.string.months_all, actions.leaveTidy)
        }
    }
}

/** Says what comes back: the button before spoke of photos, not of an OK. */
@Composable
private fun TidyUndo(
    tidy: TidyState,
    actions: Actions,
) {
    if (tidy.last == 0) return
    val name =
        if (tidy.clutter.isSets) {
            stringResource(R.string.videos_undo)
        } else if (tidy.clutter.isKept || tidy.clutter.isVideo) {
            stringResource(R.string.tidy_undo_page)
        } else {
            pluralStringResource(R.plurals.tidy_undo, tidy.last, tidy.last)
        }
    SmallButton(R.drawable.ic_undo, name, Modifier.fillMaxWidth(), actions.backTidy)
}

@Composable
private fun TidyPage(
    state: UiState,
    tidy: TidyState,
    actions: Actions,
) {
    val page = tidy.page
    val isSets = tidy.clutter.isSets
    val scenes =
        remember(page) {
            when {
                isSets -> tidy.scenes
                page.isEmpty() -> emptyList()
                else -> listOf(asScene(page))
            }
        }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    // The video whose versions are side by side.
    var compare by rememberSaveable { mutableStateOf<String?>(null) }
    val open = page.indexOfFirst { it.id == opened }
    if (open >= 0) {
        val scene = scenes.indexOfFirst { page[open] in it.photos }
        PhotoViewer(
            scenes,
            scene to scenes[scene].photos.indexOf(page[open]),
            { tidy.kept },
            state.trash,
            actions.picture,
            onToggle = { _, id -> actions.keepTidy(id) },
            onClose = { opened = null },
            films = actions.films,
            albums = actions.albumsOf,
        )
        return
    }
    val compared = scenes.indexOfFirst { it.key == compare }
    if (isSets && compared >= 0) {
        SceneScreen(
            scenes,
            compared,
            tidy::keptOf,
            alwaysExplain = false,
            state.trash,
            actions.picture,
            onChange = { scene, choice ->
                scene.photos.filter { (it.id in choice) != tidy.isKept(it.id) }.forEach { actions.keepTidy(it.id) }
            },
            actions.albumsOf,
            actions.films,
            onDone = { scene ->
                // On to one that is left, without going through the list.
                val at = scenes.indexOf(scene)
                compare = (scenes.getOrNull(at + 1) ?: scenes.getOrNull(at - 1))?.key
                actions.acceptTidy(scene.photos)
            },
            onLeave = { compare = null },
        )
        return
    }
    val first = page.firstOrNull()?.id
    val grid = remember(first) { LazyGridState() }
    NewPlace(first)
    // As for the scenes: the next page comes at the same place, and must be seen before it is accepted.
    var seen by remember(first) { mutableStateOf(false) }
    LaunchedEffect(first) {
        delay(LOOK)
        seen = true
    }
    val haptics = LocalHapticFeedback.current
    Framed(content = { modifier ->
        PhotoGrid(
            grid,
            modifier,
            header = {
                Header(tidy.title(), R.string.back, actions.leaveTidy)
                if (page.isEmpty() && tidy.clutter.isKept && !isSets) {
                    // A moment only: nothing is looked at more closely.
                    Text(stringResource(R.string.tidy_searching))
                } else if (page.isEmpty()) {
                    // Nothing to touch yet.
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CleaningShow(tidy.clutter) }
                    val wait =
                        when {
                            tidy.clutter == Clutter.REMINDERS -> R.string.tidy_wait_reminders
                            tidy.clutter == Clutter.PHOTO_COPIES -> R.string.tidy_wait_copies
                            isSets -> R.string.videos_wait_pictures
                            tidy.clutter.isVideo -> R.string.videos_wait
                            else -> R.string.tidy_wait
                        }
                    Text(stringResource(wait), Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                } else {
                    val touch =
                        when {
                            tidy.clutter == Clutter.PHOTO_COPIES -> R.string.tidy_touch_copies
                            tidy.clutter == Clutter.VIDEO_COPIES -> R.string.videos_touch_copies
                            isSets -> R.string.videos_touch_alike
                            tidy.clutter.isKept -> R.string.tidy_touch_going
                            tidy.clutter.isVideo -> R.string.videos_touch
                            else -> R.string.tidy_touch
                        }
                    Text(stringResource(touch))
                }
                if (state.notSaved) Trouble(R.string.not_saved)
                state.trashTrouble?.let { Trouble(it.message()) }
                if (tidy.connectionLost) Trouble(R.string.tidy_lost)
                TidyUndo(tidy, actions)
            },
            // A video is told by its picture and by what is written below: both need more room.
            least =
                if (isSets) {
                    CARD
                } else if (tidy.clutter.isVideo) {
                    FILM
                } else {
                    SMALL
                },
        ) {
            if (isSets) {
                itemsIndexed(scenes, key = { _, it -> it.key }) { index, scene ->
                    val place = if (tidy.clutter.isVideo) R.string.film_position else R.string.viewer_position
                    val position = stringResource(place, index + 1, scenes.size)
                    SceneCard(scene, position, tidy.keptOf(scene), state.trash, actions.picture, {
                        opened = scene.photos[it].id
                    }, areCopies = tidy.clutter.isCopies) { compare = scene.key }
                }
                return@PhotoGrid
            }
            itemsIndexed(page, key = { _, it -> it.id }) { index, photo ->
                TidyTile(photo, index + 1, tidy, actions.picture, onOpen = { opened = photo.id }) {
                    haptics.performHapticFeedback(toggleFeedback(!tidy.isKept(photo.id)))
                    actions.keepTidy(photo.id)
                }
            }
        }
    }) {
        if (tidy.isReady) {
            // It goes on: what is on screen can be answered without waiting for it.
            if (isSets && !tidy.finished) TidyProgress(tidy, state, actions)
            val going = page.count { !tidy.isKept(it.id) }
            val name =
                if (going > 0) {
                    pluralStringResource(
                        if (tidy.clutter.isVideo) R.plurals.videos_ok else R.plurals.tidy_ok,
                        going,
                        going,
                    )
                } else if (tidy.clutter.isKept) {
                    stringResource(R.string.tidy_keep_page)
                } else {
                    stringResource(if (tidy.clutter.isVideo) R.string.videos_keep_all else R.string.tidy_keep_all)
                }
            BigButton(name) {
                if (seen) {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    actions.acceptTidy(page)
                }
            }
        } else {
            TidyProgress(tidy, state, actions)
        }
    }
}

/** How far the search is, which goes on while the person looks. */
@Composable
private fun TidyProgress(
    tidy: TidyState,
    state: UiState,
    actions: Actions,
) {
    val total = tidy.total?.coerceAtLeast(tidy.seen) ?: 0
    if (total > 0) {
        val seen = if (tidy.clutter.isVideo) R.plurals.videos_seen else R.plurals.tidy_seen
        Text(pluralStringResource(seen, tidy.seen, tidy.seen, total))
        LinearProgressIndicator({ tidy.seen / total.toFloat() }, Modifier.fillMaxWidth())
    } else {
        Text(stringResource(R.string.tidy_searching))
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    if (!tidy.clutter.isSets) return
    // Long, and it does not have to be waited for.
    when (state.prepares) {
        true -> Text(stringResource(R.string.videos_charge), style = MaterialTheme.typography.bodyMedium)
        false -> SmallButton(null, R.string.videos_charge_on, Modifier.fillMaxWidth()) { actions.setPrepares(true) }
        null -> Unit
    }
}

@Composable
private fun TidyTile(
    photo: Photo,
    number: Int,
    tidy: TidyState,
    picture: suspend (String, Boolean) -> Bitmap?,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
) = Column {
    val isKept = tidy.isKept(photo.id)
    Box {
        GridPhoto(
            photo.id,
            number,
            isKept,
            picture,
            modifier = Modifier.toggleable(isKept, role = Role.Checkbox) { onToggle() },
            // Where all is kept, only what goes is marked.
            isMarked = !tidy.clutter.isKept || !isKept,
            called = if (photo.isVideo) R.string.film_name else R.string.photo_name,
        )
        val photoName = stringResource(R.string.photo_name, number)
        val name =
            if (photo.isVideo) {
                stringResource(R.string.film_watch, number)
            } else {
                stringResource(R.string.photo_zoom) + " " + photoName
            }
        FilledTonalIconButton(onOpen, Modifier.align(Alignment.TopEnd).size(48.dp)) {
            Icon(painterResource(if (photo.isVideo) R.drawable.ic_play else R.drawable.ic_enlarge), name)
        }
    }
    if (photo.isVideo) {
        Text(fileSize(photo), Modifier.padding(4.dp), style = MaterialTheme.typography.labelLarge)
        Text(
            moment(photo.takenAt),
            Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** For the full screen, which goes through the photos of a scene. */
internal fun asScene(page: List<Photo>) =
    Advice(page, page.first(), page.mapTo(HashSet()) { it.id }, Confidence.UNSURE, emptyList(), emptyMap())

@Composable
private fun PhotoGrid(
    grid: LazyGridState,
    modifier: Modifier,
    header: @Composable () -> Unit,
    least: Dp = SMALL,
    photos: LazyGridScope.() -> Unit,
) = LazyVerticalGrid(
    // Three across on a phone, four in three rows elsewhere: the whole page is seen before the OK.
    Across(least, 4),
    modifier,
    grid,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    item(span = { GridItemSpan(maxLineSpan) }) {
        Column(Modifier.padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { header() }
    }
    photos()
}

/** Pale unless it is kept, like the photos of the scenes; in the trash, all are there to be looked at. */
@Composable
private fun GridPhoto(
    id: String,
    number: Int,
    isKept: Boolean,
    picture: suspend (String, Boolean) -> Bitmap?,
    state: String? = stringResource(if (isKept) R.string.photo_kept else R.string.photo_not_kept),
    isPale: Boolean = !isKept,
    modifier: Modifier,
    isMarked: Boolean = true,
    called: Int = R.string.photo_name,
) {
    val name = stringResource(called, number)
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .then(modifier)
            .semantics {
                contentDescription = name
                state?.let { stateDescription = it }
            },
    ) {
        Photo(id, false, picture, ContentScale.Crop, Modifier.alpha(if (isPale) PALE else 1f))
        val mark = Modifier.align(Alignment.BottomEnd).padding(8.dp)
        if (!isMarked) {
            return@Box
        } else if (isKept) {
            Tick(32.dp, mark)
        } else if (isPale) {
            Leaving(32.dp, toTrash = true, mark)
        }
    }
}

/** The way back for one photo: seen large first, then taken back. */
@Composable
internal fun RemovedScreen(
    state: UiState,
    actions: Actions,
    onUndo: () -> Unit,
    onLeave: () -> Unit,
) {
    BackHandler(onBack = onLeave)
    LaunchedEffect(Unit) { actions.showRemoved() }
    val lost = if (state.isLocal) R.string.removed_lost_phone else R.string.removed_lost
    val removed = state.removed
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    // The answer takes a moment.
    var asked by rememberSaveable { mutableStateOf<String?>(null) }
    val open = removed.orEmpty().indexOfFirst { it.id == opened }
    if (removed != null && open >= 0) {
        val ids = removed.map { it.id }
        val all = remember(ids) { listOf(asScene(ids.map { Photo(it, "", 0, 0, 0) })) }
        val back = removed.filter { it.isBack }.mapTo(HashSet()) { it.id }
        PhotoViewer(
            all,
            0 to open,
            { back },
            toTrash = true,
            actions.picture,
            onToggle = { _, id ->
                if (id !in back && (asked != id || state.removedLost)) {
                    asked = id
                    actions.recover(id)
                }
            },
            onClose = { opened = null },
            words = { id ->
                when {
                    id in back -> R.string.removed_back
                    id == asked && !state.removedLost -> R.string.removed_wait
                    else -> R.string.removed_take
                }
            },
            trouble = if (state.removedLost) lost else null,
        )
        return
    }
    NewPlace()
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(16.dp)
            .centered(),
    ) {
        PhotoGrid(
            remember { LazyGridState() },
            Modifier.weight(1f),
            header = {
                Header(R.string.removed_title, R.string.home, onLeave)
                if (state.canGoBack) {
                    SmallButton(R.drawable.ic_undo, R.string.vote_back, Modifier.fillMaxWidth(), onUndo)
                }
                Text(
                    stringResource(
                        if (removed?.isEmpty() == true) {
                            R.string.removed_none
                        } else if (state.isLocal) {
                            R.string.removed_text_phone
                        } else {
                            R.string.removed_text
                        },
                    ),
                )
                if (state.removedLost) Trouble(lost)
                if (removed == null && !state.removedLost) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (removed == null && state.removedLost) SecondButton(R.string.retry, actions.showRemoved)
            },
        ) {
            items(removed.orEmpty(), key = { it.id }) { photo ->
                val number = removed.orEmpty().indexOf(photo) + 1
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    GridPhoto(
                        photo.id,
                        number,
                        photo.isBack,
                        actions.picture,
                        if (photo.isBack) stringResource(R.string.removed_back) else null,
                        isPale = false,
                        Modifier.clickable(role = Role.Button) { opened = photo.id },
                    )
                    // The photo already says it to a screen reader.
                    if (photo.isBack) Text(stringResource(R.string.removed_back), Modifier.clearAndSetSemantics {})
                }
            }
        }
    }
}

private val SMALL = 110.dp

/** Ten minutes. */
internal const val LONG_WAIT = 600_000L

/** Two across on a phone. */
private val FILM = 150.dp
