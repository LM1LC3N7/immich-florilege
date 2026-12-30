package co.milcent.florilege

import android.graphics.Bitmap
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
    /** Under what was won: how much is left. */
    rest: @Composable () -> Unit = {},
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
                    rest()
                }
                Visiting(visit)
            }
        }) {
            if (canGoBack) SmallButton(R.drawable.ic_undo, R.string.vote_back, Modifier.fillMaxWidth(), onUndo)
            SmallButton(R.drawable.ic_home, R.string.go_home, Modifier.fillMaxWidth(), onHome)
            // Last: the next OK comes at this place, and never under a button that means the opposite.
            BigButton(R.string.reward_next) { if (seen) onGoOn() }
        }
        if (!isInside) Confetti(reward.sorted, reward.isLarge, season)
    }
}

/** A trophy or a challenge that was just won, on the whole screen: the picture was a surprise until now. */
@Composable
internal fun PrizeScreen(
    picture: String,
    news: String,
    name: String,
    more: String,
    /** The confetti do not always fall the same way. */
    look: Int,
    season: Season?,
    onGoOn: () -> Unit,
) {
    var seen by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LOOK)
        seen = true
    }
    val goOn = { if (seen) onGoOn() }
    BackHandler(onBack = goOn)
    val size by animateFloatAsState(if (seen) 1f else 0.7f, spring(Spring.DampingRatioMediumBouncy))
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize()) {
        Framed(content = { modifier ->
            Column(
                modifier.centered().fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(200.dp).scale(size).background(colors.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    // As large as it is with the text of any size.
                    val large = with(LocalDensity.current) { 96.dp.toSp() }
                    Text(picture, Modifier.clearAndSetSemantics {}, fontSize = large)
                }
                News(news, TextAlign.Center)
                Text(
                    name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Text(more, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }) { BigButton(R.string.reward_next, onClick = goOn) }
        Confetti(look, isLarge = true, season)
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
    // Under each other with a large text.
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        News(praises[reward.run % praises.size])
        if (reward.run > 1) Streak(reward.run)
    }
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
}

/** One OK after the other: the longer it lasts, the more it burns. It jumps in, as something that was won. */
@Composable
private fun Streak(run: Int) {
    var isThere by remember(run) { mutableStateOf(false) }
    LaunchedEffect(run) { isThere = true }
    val size by animateFloatAsState(if (isThere) 1f else 0.4f, spring(Spring.DampingRatioMediumBouncy))
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .scale(size)
            .background(colors.tertiaryContainer, CircleShape)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val flames =
            if (run >= BLAZE) {
                3
            } else if (run >= FIRE) {
                2
            } else {
                1
            }
        Text(FLAME.repeat(flames), Modifier.clearAndSetSemantics {}, fontSize = 24.sp)
        Text(
            pluralStringResource(R.plurals.reward_run, run, run),
            color = colors.onTertiaryContainer,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
    }
}

private const val FLAME = "🔥"

/** From this many OKs in a row, a second flame, then a third one. */
private const val FIRE = 5
private const val BLAZE = 10

/** What was done, and not what was asked for: one is proud of it. */
@Composable
internal fun Challenge.achieved(): String =
    when (quest) {
        Quest.SORT -> {
            pluralStringResource(R.plurals.challenge_sorted, done.toInt(), done)
        }

        Quest.SPACE -> {
            stringResource(R.string.challenge_spared, Formatter.formatShortFileSize(LocalContext.current, done))
        }

        Quest.MONTH -> {
            stringResource(R.string.challenge_month_seen)
        }

        Quest.TIDY -> {
            pluralStringResource(R.plurals.challenge_tidied, done.toInt(), done)
        }
    }

internal const val CHALLENGE = "🎯"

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
