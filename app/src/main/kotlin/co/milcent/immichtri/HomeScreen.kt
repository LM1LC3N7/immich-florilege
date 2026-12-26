package co.milcent.immichtri

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.milcent.immichtri.engine.Photo

/** What was done since the beginning, what is in the library, a memory, and one button that never moves. */
@Composable
internal fun HomeScreen(
    state: UiState,
    actions: Actions,
    onStart: () -> Unit,
    onResults: () -> Unit,
    onOptions: () -> Unit,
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
        state.update?.let { UpdateBlock(it.step, actions.update) }
        Progress(state)
        state.library?.let {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Count(
                    it.images,
                    pluralStringResource(R.plurals.home_photos_label, it.images),
                    RoundedCornerShape(28.dp, 12.dp, 12.dp, 28.dp),
                    Modifier.weight(1f),
                )
                Count(
                    it.videos,
                    pluralStringResource(R.plurals.home_videos_label, it.videos),
                    RoundedCornerShape(12.dp, 28.dp, 28.dp, 12.dp),
                    Modifier.weight(1f),
                )
            }
        }
        state.memory?.let { Memory(it, actions.picture) }
        Text(stringResource(R.string.trial_note), style = MaterialTheme.typography.bodyMedium)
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
            Number(state.sorted, label, large = true)
            val lines =
                buildList {
                    if (state.spare > 0) add(pluralStringResource(R.plurals.home_spare, state.spare, state.spare))
                    add(stringResource(R.string.home_goal, goal - state.sorted, goal))
                }
            lines.forEach {
                Text(it, color = colors.onPrimaryContainer, style = MaterialTheme.typography.bodyMedium)
            }
        }
        ProgressRing(state.sorted.toFloat() / goal, Modifier.size(88.dp))
    }
}

@Composable
private fun Count(
    count: Int,
    label: String,
    shape: Shape,
    modifier: Modifier,
) = Column(
    modifier
        .background(MaterialTheme.colorScheme.surfaceContainerHigh, shape)
        .padding(horizontal = 20.dp, vertical = 16.dp),
) { Number(count, label, large = false) }

/** A number that shrinks rather than being cut, and its label; read out as one sentence. */
@Composable
private fun Number(
    count: Int,
    label: String,
    large: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val number = stringResource(R.string.number, count)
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

/** 50, 100, 250, 500, 1000, 2500, and so on: near at first, always one ahead. */
internal fun nextGoal(sorted: Int): Int {
    var goal = 50
    var step = 0
    while (goal <= sorted) {
        goal = if (step % 3 == 1) goal / 2 * 5 else goal * 2
        step++
    }
    return goal
}
