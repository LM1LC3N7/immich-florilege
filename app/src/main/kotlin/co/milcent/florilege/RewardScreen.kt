package co.milcent.florilege

import android.graphics.Bitmap
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * After each OK: it was heard, here is what it brought, and it can be undone. It waits for the person: leaving by itself,
 * it once put the next OK under a finger that was going for another button.
 */
@Composable
internal fun RewardScreen(
    reward: Reward,
    season: Season?,
    visit: Visit?,
    picture: suspend (String, Boolean) -> Bitmap?,
    canGoBack: Boolean,
    toTrash: Boolean,
    onGoOn: () -> Unit,
    onUndo: () -> Unit,
    onHome: () -> Unit,
) {
    BackHandler(onBack = onHome)
    var seen by remember(reward) { mutableStateOf(false) }
    LaunchedEffect(reward) {
        delay(LOOK)
        seen = true
    }
    // On its side, the words are beside the photo or right under it: the paper falls on the photo alone.
    val isInside = isWide() && reward.best != null
    Box(Modifier.fillMaxSize()) {
        Framed(content = { modifier ->
            Box(modifier.centered()) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                ) {
                    Gains(reward, toTrash, picture) { if (isInside) Confetti(reward.sorted, reward.isLarge, season) }
                }
                Visiting(visit)
            }
        }) {
            if (canGoBack) SmallButton(R.drawable.ic_undo, R.string.vote_back, Modifier.fillMaxWidth(), onUndo)
            SmallButton(R.drawable.ic_home, R.string.reward_stop, Modifier.fillMaxWidth(), onHome)
            // Last: the next OK comes at this place, and never under a button that means the opposite.
            BigButton(R.string.reward_next) { if (seen) onGoOn() }
        }
        if (!isInside) Confetti(reward.sorted, reward.isLarge, season)
    }
}

@Composable
internal fun Gains(
    reward: Reward,
    toTrash: Boolean,
    picture: suspend (String, Boolean) -> Bitmap?,
    onPhoto: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val praises = stringArrayResource(R.array.praises)
    News(praises[reward.run % praises.size])
    reward.best?.let { photo ->
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    // On its side, the gains must show without a scroll.
                    .aspectRatio(if (isWide()) 3f else 1.5f)
                    .clip(RoundedCornerShape(36.dp))
                    .background(colors.surfaceContainerHighest),
            ) {
                Photo(photo.id, false, picture, if (photo.isTall) ContentScale.Fit else ContentScale.Crop)
                onPhoto()
            }
            Text(moment(photo.takenAt), style = MaterialTheme.typography.bodyMedium)
        }
    }
    val goal = nextGoal(reward.sorted)
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.primaryContainer, RoundedCornerShape(36.dp))
            .padding(20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                pluralStringResource(reward.count, reward.photos, reward.photos),
                color = colors.onPrimaryContainer,
                style = MaterialTheme.typography.headlineMedium,
            )
            if (reward.spareBytes > 0) {
                val size = Formatter.formatShortFileSize(LocalContext.current, reward.spareBytes)
                val text = if (toTrash) R.string.reward_size else R.string.reward_size_trial
                Text(stringResource(text, size), color = colors.onPrimaryContainer)
            }
            Text(
                pluralStringResource(R.plurals.home_goal, goal - reward.sorted, goal - reward.sorted, goal),
                color = colors.onPrimaryContainer,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        ProgressRing(reward.sorted.toFloat() / goal, Modifier.size(72.dp))
    }
    if (reward.goal != null) {
        Prize("🏆", pluralStringResource(R.plurals.reward_goal, reward.goal, reward.goal), levelName(reward.sorted))
    }
    reward.trophies.forEach { Prize(it.picture, stringResource(R.string.reward_trophy), stringResource(it.title)) }
    if (reward.run > 1) Text(pluralStringResource(R.plurals.reward_run, reward.run, reward.run))
}

private val Reward.count get() =
    when {
        isLookedOver && isFilm -> R.plurals.reward_films_seen
        isLookedOver -> R.plurals.reward_photos_seen
        isFilm -> R.plurals.reward_films
        else -> R.plurals.reward_photos
    }

@Composable
private fun Prize(
    picture: String,
    title: String,
    name: String,
) = Block {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        // Says nothing more than the words beside it.
        Text(picture, Modifier.clearAndSetSemantics {}, fontSize = 36.sp)
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}
