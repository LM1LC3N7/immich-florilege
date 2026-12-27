package co.milcent.florilege

import android.graphics.Bitmap
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * After each OK: it was heard, here is what it brought. A usual one leaves by itself; a goal or a trophy waits.
 * It also keeps a hand that taps twice away from the next series.
 */
@Composable
internal fun RewardScreen(
    reward: Reward,
    visit: Visit?,
    picture: suspend (String, Boolean) -> Bitmap?,
    onGoOn: () -> Unit,
    onHome: () -> Unit,
) {
    BackHandler(onBack = onHome)
    val goOn by rememberUpdatedState(onGoOn)
    var seen by remember(reward) { mutableStateOf(false) }
    val access = LocalAccessibilityManager.current
    // Time to see who passes by.
    val shown = remember(reward) { if (visit == null) SHOWN else VISITED }
    LaunchedEffect(reward) {
        delay(LOOK)
        seen = true
        if (!reward.isLarge) {
            // Longer for who asked Android for more time, or has the screen read out.
            val time = access?.calculateRecommendedTimeoutMillis(shown, containsText = true, containsControls = true)
            delay(time ?: shown)
            goOn()
        }
    }
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(24.dp)
                .centered(),
        ) {
            Box(Modifier.weight(1f)) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                ) { Gains(reward, picture) }
                Visiting(visit)
            }
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton(R.string.reward_next) { if (seen) onGoOn() }
                SmallButton(R.drawable.ic_previous, R.string.reward_stop, Modifier.fillMaxWidth(), onHome)
            }
        }
        Confetti(reward.sorted, reward.isLarge)
    }
}

@Composable
private fun Gains(
    reward: Reward,
    picture: suspend (String, Boolean) -> Bitmap?,
) {
    val colors = MaterialTheme.colorScheme
    val praises = stringArrayResource(R.array.praises)
    News(praises[reward.run % praises.size])
    reward.best?.let { photo ->
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.5f)
                    .clip(RoundedCornerShape(36.dp))
                    .background(colors.surfaceContainerHighest),
            ) { Photo(photo.id, false, picture, ContentScale.Crop) }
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
                pluralStringResource(R.plurals.reward_photos, reward.photos, reward.photos),
                color = colors.onPrimaryContainer,
                style = MaterialTheme.typography.headlineMedium,
            )
            if (reward.spareBytes > 0) {
                val size = Formatter.formatShortFileSize(LocalContext.current, reward.spareBytes)
                Text(stringResource(R.string.reward_size, size), color = colors.onPrimaryContainer)
            }
            Text(
                stringResource(R.string.home_goal, goal - reward.sorted, goal),
                color = colors.onPrimaryContainer,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        ProgressRing(reward.sorted.toFloat() / goal, Modifier.size(72.dp))
    }
    if (reward.goal != null) {
        Prize("🏆", stringResource(R.string.reward_goal, reward.goal), levelName(reward.sorted))
    }
    reward.trophies.forEach { Prize(it.picture, stringResource(R.string.reward_trophy), stringResource(it.title)) }
    if (reward.run > 1) Text(pluralStringResource(R.plurals.reward_run, reward.run, reward.run))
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

/**
 * Falls once, over everything; not at all when animations are off in Android. Like paper: each piece at its own steady
 * pace, swinging and turning over. Time is in seconds, speed in heights of the screen.
 */
@Composable
internal fun Confetti(
    seed: Int,
    isLarge: Boolean,
) {
    var falling by remember(seed) { mutableStateOf(false) }
    LaunchedEffect(seed) { falling = true }
    val length = if (isLarge) 6f else 3.6f
    val passed by animateFloatAsState(
        if (falling) length else 0f,
        tween((length * 1_000).toInt(), easing = LinearEasing),
    )
    val scheme = MaterialTheme.colorScheme
    val colors = listOf(scheme.primary, scheme.tertiary, scheme.secondary, scheme.primaryContainer)
    val pieces =
        remember(seed) {
            val random = Random(seed)
            List(if (isLarge) 160 else 80) { List(5) { random.nextFloat() } }
        }
    if (passed <= 0f || passed >= length) return
    Canvas(Modifier.fillMaxSize()) {
        val thick = 10.dp.toPx()
        pieces.forEachIndexed { index, (x, delay, speed, turn, width) ->
            val time = passed - delay * length / 3
            if (time <= 0f) return@forEachIndexed
            val swing = sin(time * (2 + 2 * turn) + TURN * turn)
            val center = Offset((x + 0.04f * swing) * size.width, time * (0.34f + 0.2f * speed) * size.height - thick)
            // Seen from the side, then flat again.
            val piece = Size((7 + 6 * width).dp.toPx(), thick * (0.15f + 0.85f * abs(cos(time * (3 + 3 * width)))))
            rotate(TURN_DEGREES * turn + 40 * swing, center) {
                drawRoundRect(
                    colors[index % colors.size],
                    center - Offset(piece.width / 2, piece.height / 2),
                    piece,
                    CornerRadius(2.dp.toPx()),
                    alpha = minOf(1f, 2 * (length - passed)),
                )
            }
        }
    }
}

private const val TURN = 6.28f
private const val TURN_DEGREES = 360
private const val SHOWN = 3_000L
private const val VISITED = 12_000L
