package co.milcent.immichtri

import android.graphics.Bitmap
import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.milcent.immichtri.engine.Photo
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DayStyle

/** What was done since the beginning, what is in the library, a memory, and one button that never moves. */
@Composable
internal fun HomeScreen(
    state: UiState,
    actions: Actions,
    onStart: () -> Unit,
    onResults: () -> Unit,
    onOptions: () -> Unit,
    onTidy: () -> Unit,
    onRemoved: () -> Unit,
) = Column(Modifier.fillMaxSize().safeDrawingPadding()) {
    Column(
        Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp)
            .centered(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.userName.isBlank()) {
            Title(R.string.home_hello)
        } else {
            Title(stringResource(R.string.home_name, state.userName))
        }
        Text(dayName(state.today), color = MaterialTheme.colorScheme.onSurfaceVariant)
        state.update?.let { UpdateBlock(it.step, actions.update) }
        Progress(state)
        Ready(state, actions.picture, onStart)
        Tidy(onTidy)
        if (state.week.any { it > 0 }) Week(state.week, state.today, state.run)
        Trophies(state.trophies)
        Figures(state)
        state.memory?.let { Memory(it, actions.picture) }
        state.trashTrouble?.let { Trouble(it.message()) }
        SafetyNote(state)
        // At the very end: there when a photo is missed, not an invitation to look for one.
        if (state.trash && state.trashed > 0) {
            TextButton(onRemoved, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.removed_title)) }
        }
    }
    Column(Modifier.padding(20.dp, 8.dp, 20.dp, 16.dp).centered(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BigButton(if (state.answered == 0) R.string.home_start else R.string.home_go_on, onClick = onStart)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallButton(R.drawable.ic_results, R.string.results, Modifier.weight(1f), onResults)
            SmallButton(R.drawable.ic_options, R.string.options, Modifier.weight(1f), onOptions)
        }
    }
}

@Composable
internal fun UpdateBlock(
    step: Update.Step,
    onUpdate: () -> Unit,
) = Block {
    val text =
        when (step) {
            Update.Step.READY -> R.string.update_ready
            Update.Step.WORKING -> R.string.update_working
            Update.Step.FAILED -> R.string.update_failed
        }
    Text(stringResource(text), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    if (step == Update.Step.WORKING) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    } else {
        SecondButton(if (step == Update.Step.READY) R.string.update_button else R.string.retry, onUpdate)
    }
}

@Composable
private fun Progress(state: UiState) {
    val colors = MaterialTheme.colorScheme
    val goal = nextGoal(state.sorted)
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.primaryContainer, RoundedCornerShape(36.dp))
            .padding(24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            val label = pluralStringResource(R.plurals.home_sorted_label, state.sorted)
            Number(number(state.sorted), label, large = true)
            if (state.sorted > 0) {
                Text(levelName(state.sorted), color = colors.onPrimaryContainer, fontWeight = FontWeight.SemiBold)
            }
            Text(
                if (state.sorted == 0) {
                    stringResource(R.string.home_first_goal, goal)
                } else {
                    stringResource(R.string.home_goal, goal - state.sorted, goal)
                },
                color = colors.onPrimaryContainer,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        ProgressRing(state.sorted.toFloat() / goal, Modifier.size(88.dp))
    }
}

/** What comes next, in pictures: another way to start. */
@Composable
private fun Ready(
    state: UiState,
    picture: suspend (String, Boolean) -> Bitmap?,
    onStart: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val count = state.waiting.size
    val title =
        when {
            count > 0 -> pluralStringResource(R.plurals.home_ready, count, count)
            state.finished -> stringResource(R.string.home_done)
            state.connectionLost -> stringResource(R.string.lost_title)
            else -> stringResource(R.string.home_searching)
        }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(colors.surfaceContainerHigh)
            .then(if (count > 0) Modifier.clickable(role = Role.Button, onClick = onStart) else Modifier)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (count > 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // As many places when there are fewer scenes: the pictures keep their size.
                repeat(READY) { index ->
                    val tile = Modifier.weight(1f).aspectRatio(1f)
                    val scene = state.waiting.getOrNull(index)
                    if (scene == null) {
                        Spacer(tile)
                    } else {
                        Box(tile.clip(RoundedCornerShape(18.dp)).background(colors.surfaceContainerHighest)) {
                            Photo(scene.best.id, false, picture, ContentScale.Crop)
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                if (count > 0 && !state.finished && !state.connectionLost) {
                    Text(
                        stringResource(R.string.home_more),
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            if (count > 0) Icon(painterResource(R.drawable.ic_next), null, tint = colors.onSurfaceVariant)
        }
        if (count == 0 && !state.finished && !state.connectionLost) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
private fun Tidy(onTidy: () -> Unit) =
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(role = Role.Button, onClick = onTidy)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.tidy_title), fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.tidy_home),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Icon(painterResource(R.drawable.ic_next), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }

/** One bar for each of the last seven days. The sentence says it all: the bars are not read out. */
@Composable
private fun Week(
    days: List<Int>,
    today: LocalDate,
    run: Int,
) = Block {
    val colors = MaterialTheme.colorScheme
    val total = days.sum()
    val locale = LocalConfiguration.current.locales[0]
    val highest = days.max()
    Text(pluralStringResource(R.plurals.home_week, total, total), fontWeight = FontWeight.SemiBold)
    // Nothing is said of a day without sorting.
    if (run > 1) Text(pluralStringResource(R.plurals.home_run, run, run))
    Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        days.forEachIndexed { index, count ->
            val isToday = index == days.lastIndex
            val name =
                today
                    .minusDays((days.lastIndex - index).toLong())
                    .dayOfWeek
                    .getDisplayName(DayStyle.SHORT, locale)
                    .removeSuffix(".")
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.height(BARS), contentAlignment = Alignment.BottomCenter) {
                    // A day without photos keeps a line: it is a day, not a hole.
                    Box(
                        Modifier
                            .width(20.dp)
                            .height(maxOf(3.dp, BARS * (count.toFloat() / highest)))
                            .background(
                                if (count > 0) colors.primary else colors.outlineVariant,
                                RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
                            ),
                    )
                }
                Text(
                    name,
                    color = if (isToday) colors.onSurface else colors.onSurfaceVariant,
                    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 13.sp),
                    fontWeight = if (isToday) FontWeight.Bold else null,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/** The ones to come are shown too: they say what there is to win. */
@Composable
private fun Trophies(won: Set<Trophy>) =
    Block {
        Text(stringResource(R.string.trophies, won.size, Trophy.entries.size), fontWeight = FontWeight.SemiBold)
        Trophy.entries.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { TrophyTile(it, it in won, Modifier.weight(1f)) }
            }
        }
    }

@Composable
private fun TrophyTile(
    trophy: Trophy,
    isWon: Boolean,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val title = stringResource(trophy.title)
    val state = stringResource(if (isWon) R.string.trophy_won else R.string.trophy_to_win)
    Column(
        modifier.clearAndSetSemantics { contentDescription = "$title, $state" },
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(56.dp)
                .background(if (isWon) colors.primaryContainer else colors.surfaceContainerHighest, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            // The picture is a surprise.
            Text(if (isWon) trophy.picture else "?", fontSize = 24.sp, color = colors.onSurfaceVariant)
        }
        Text(
            title,
            color = if (isWon) colors.onSurface else colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
internal fun levelName(sorted: Int): String {
    val names = stringArrayResource(R.array.levels)
    return names[level(sorted).coerceAtMost(names.lastIndex)]
}

/** Two by two; what is not known yet takes no room. */
@Composable
private fun Figures(state: UiState) {
    val figures =
        buildList {
            if (state.spare > 0) {
                val size = Formatter.formatShortFileSize(LocalContext.current, state.spareBytes)
                val label = pluralStringResource(R.plurals.home_spare_label, state.spare)
                add(
                    number(state.spare) to
                        if (state.spareBytes > 0) stringResource(R.string.home_spare_size, label, size) else label,
                )
            }
            if (state.trashed > 0) {
                add(number(state.trashed) to pluralStringResource(R.plurals.home_trashed_label, state.trashed))
            }
            // Before that one answer would change it too much.
            if (state.answered >= ENOUGH) {
                val percent = 100 * state.agreed / state.answered
                add(stringResource(R.string.percent, percent) to stringResource(R.string.home_agreed))
            }
            state.library?.let {
                add(number(it.images) to pluralStringResource(R.plurals.home_photos_label, it.images))
                add(number(it.videos) to pluralStringResource(R.plurals.home_videos_label, it.videos))
            }
        }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        figures.chunked(2).forEach { pair ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEachIndexed { index, (value, label) ->
                    val shape =
                        when {
                            pair.size == 1 -> RoundedCornerShape(28.dp)
                            index == 0 -> RoundedCornerShape(28.dp, 12.dp, 12.dp, 28.dp)
                            else -> RoundedCornerShape(12.dp, 28.dp, 28.dp, 12.dp)
                        }
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh, shape)
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                    ) { Number(value, label, large = false) }
                }
            }
        }
    }
}

@Composable
private fun number(count: Int) = stringResource(R.string.number, count)

@Composable
private fun dayName(day: LocalDate): String {
    val locale = LocalConfiguration.current.locales[0]
    val pattern = DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM")
    return DateTimeFormatter
        .ofPattern(pattern, locale)
        .format(day)
        .replaceFirstChar { it.titlecase() }
}

/** A number that shrinks rather than being cut, and its label; read out as one sentence. */
@Composable
private fun Number(
    number: String,
    label: String,
    large: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(Modifier.clearAndSetSemantics { contentDescription = "$number $label" }) {
        val style = if (large) type.displayLarge else type.headlineMedium
        Text(
            number,
            color = if (large) colors.onPrimaryContainer else colors.onSurface,
            autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = style.fontSize),
            maxLines = 1,
            softWrap = false,
            style = style,
        )
        Text(
            label,
            color = if (large) colors.onPrimaryContainer else colors.onSurfaceVariant,
            fontWeight = if (large) FontWeight.SemiBold else null,
        )
    }
}

/** Shown once loaded: nothing below it moves, the button is elsewhere. */
@Composable
private fun Memory(
    photo: Photo,
    picture: suspend (String, Boolean) -> Bitmap?,
) {
    val bitmap by produceState<Bitmap?>(null, photo.id) { value = picture(photo.id, false) }
    val loaded = bitmap ?: return
    val image = remember(loaded) { loaded.asImageBitmap() }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Image(image, null, Modifier.fillMaxWidth().aspectRatio(1.8f), contentScale = ContentScale.Crop)
        Text(moment(photo.takenAt), Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
    }
}

/** Pictures of the next scenes. */
private const val READY = 3

/** Answers that make a percentage mean something. */
private const val ENOUGH = 10

private val BARS = 56.dp
