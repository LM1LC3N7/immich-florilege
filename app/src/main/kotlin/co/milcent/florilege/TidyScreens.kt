package co.milcent.florilege

import android.graphics.Bitmap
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
import androidx.compose.ui.layout.ContentScale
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
import androidx.compose.ui.unit.dp
import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.Confidence
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.immich.Clutter
import kotlinx.coroutines.delay

/** The cleaning: what to clean, then page after page. */
@Composable
internal fun TidyScreen(
    state: UiState,
    actions: Actions,
    onLeave: () -> Unit,
) {
    val tidy = state.tidy
    BackHandler(onBack = if (tidy == null) onLeave else actions.leaveTidy)
    when {
        tidy == null -> TidyMenu(state, actions, onLeave)
        tidy.found.isEmpty() && tidy.finished -> TidyEnd(tidy, actions)
        else -> TidyPage(state, tidy, actions)
    }
}

@Composable
private fun TidyMenu(
    state: UiState,
    actions: Actions,
    onLeave: () -> Unit,
) = Page {
    Header(R.string.tidy_title, R.string.home, onLeave)
    if (state.trash) {
        Text(stringResource(R.string.tidy_text))
        state.clutters.forEach { clutter ->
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
        Text(
            stringResource(if (state.isLocal) R.string.tidy_spared_phone else R.string.tidy_spared),
            style = MaterialTheme.typography.bodyMedium,
        )
        SafetyNote(state)
    } else {
        // Nothing to try out here: without the trash it would only be a list.
        Text(stringResource(if (state.isLocal) R.string.tidy_needs_trash_phone else R.string.tidy_needs_trash))
        BigButton(R.string.tidy_turn_on) { actions.setTrash(true) }
    }
}

/** Nothing reads text on the phone alone, and not every Immich looks for the reminders. */
private val UiState.clutters get() =
    Clutter.entries.filter {
        when (it) {
            Clutter.RECEIPTS, Clutter.RECEIVED -> !isLocal
            Clutter.REMINDERS -> !isLocal && hasReminders
            Clutter.SCREENSHOTS, Clutter.BLURRED -> true
        }
    }

private fun Clutter.title() =
    when (this) {
        Clutter.SCREENSHOTS -> R.string.tidy_screenshots
        Clutter.RECEIPTS -> R.string.tidy_receipts
        Clutter.BLURRED -> R.string.tidy_blurred
        Clutter.REMINDERS -> R.string.tidy_reminders
        Clutter.RECEIVED -> R.string.tidy_received
    }

private fun Clutter.text() =
    when (this) {
        Clutter.SCREENSHOTS -> R.string.tidy_screenshots_text
        Clutter.RECEIPTS -> R.string.tidy_receipts_text
        Clutter.BLURRED -> R.string.tidy_blurred_text
        Clutter.REMINDERS -> R.string.tidy_reminders_text
        Clutter.RECEIVED -> R.string.tidy_received_text
    }

@Composable
private fun TidyEnd(
    tidy: TidyState,
    actions: Actions,
) = Ending({
    Header(tidy.clutter.title(), R.string.back, actions.leaveTidy)
    if (tidy.connectionLost) {
        News(R.string.lost_title)
    } else {
        Tick(88.dp)
        News(R.string.tidy_done)
    }
}) {
    TidyUndo(tidy, actions)
    BigButton(R.string.tidy_other, onClick = actions.leaveTidy)
}

/** Says what comes back: the button before spoke of photos, not of an OK. */
@Composable
private fun TidyUndo(
    tidy: TidyState,
    actions: Actions,
) {
    if (tidy.last == 0) return
    val name = pluralStringResource(R.plurals.tidy_undo, tidy.last, tidy.last)
    SmallButton(R.drawable.ic_undo, name, Modifier.fillMaxWidth(), actions.backTidy)
}

@Composable
private fun TidyPage(
    state: UiState,
    tidy: TidyState,
    actions: Actions,
) {
    val page = tidy.page
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val open = page.indexOfFirst { it.id == opened }
    if (open >= 0) {
        val all = remember(page) { listOf(asScene(page)) }
        PhotoViewer(
            all,
            0 to open,
            { tidy.kept },
            state.trash,
            actions.picture,
            onToggle = { _, id -> actions.keepTidy(id) },
            onClose = { opened = null },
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
                Header(tidy.clutter.title(), R.string.back, actions.leaveTidy)
                if (page.isEmpty()) {
                    // Nothing to touch yet.
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CleaningShow(tidy.clutter) }
                    val wait =
                        if (tidy.clutter == Clutter.REMINDERS) R.string.tidy_wait_reminders else R.string.tidy_wait
                    Text(stringResource(wait), Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                } else {
                    Text(stringResource(R.string.tidy_touch))
                }
                if (state.notSaved) Trouble(R.string.not_saved)
                state.trashTrouble?.let { Trouble(it.message()) }
                if (tidy.connectionLost) Trouble(R.string.tidy_lost)
                TidyUndo(tidy, actions)
            },
        ) {
            itemsIndexed(page, key = { _, it -> it.id }) { index, photo ->
                val isKept = photo.id in tidy.kept
                Box {
                    val touch =
                        Modifier.toggleable(isKept, role = Role.Checkbox) {
                            haptics.performHapticFeedback(toggleFeedback(!isKept))
                            actions.keepTidy(photo.id)
                        }
                    GridPhoto(photo.id, index + 1, isKept, actions.picture, modifier = touch)
                    val name =
                        stringResource(R.string.photo_zoom) + " " + stringResource(R.string.photo_name, index + 1)
                    FilledTonalIconButton(
                        { opened = photo.id },
                        Modifier.align(Alignment.TopEnd).size(48.dp),
                    ) { Icon(painterResource(R.drawable.ic_enlarge), name) }
                }
            }
        }
    }) {
        if (tidy.isReady) {
            val going = page.count { it.id !in tidy.kept }
            val name =
                if (going > 0) {
                    pluralStringResource(R.plurals.tidy_ok, going, going)
                } else {
                    stringResource(R.string.tidy_keep_all)
                }
            BigButton(name) {
                if (seen) {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    actions.acceptTidy(page)
                }
            }
        } else {
            val total = tidy.total?.coerceAtLeast(tidy.seen) ?: 0
            if (total > 0) {
                Text(pluralStringResource(R.plurals.tidy_seen, tidy.seen, tidy.seen, total))
                LinearProgressIndicator({ tidy.seen / total.toFloat() }, Modifier.fillMaxWidth())
            } else {
                Text(stringResource(R.string.tidy_searching))
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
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
    photos: LazyGridScope.() -> Unit,
) = LazyVerticalGrid(
    // Three across on a phone, four in three rows elsewhere: the whole page is seen before the OK.
    Across(110.dp, 4),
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
) {
    val name = stringResource(R.string.photo_name, number)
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
        if (isKept) {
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
