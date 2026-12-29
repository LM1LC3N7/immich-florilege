package co.milcent.florilege

import android.animation.ValueAnimator
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** Who is on its way, and what to tell when it was seen and when it is gone. */
internal class Visit(
    val visitor: Visitor,
    val isNew: Boolean,
    /** Nobody was met yet: this one comes at once, before the person goes on. */
    val isFirst: Boolean,
    val onMet: () -> Unit,
    val onGone: () -> Unit,
)

/** Nobody comes for whoever turned animations off in Android. */
internal fun visit(
    state: UiState,
    actions: Actions,
): Visit? =
    state.visitor?.takeIf { ValueAnimator.areAnimatorsEnabled() }?.let { visitor ->
        Visit(visitor, visitor !in state.met, state.met.isEmpty(), { actions.meet(visitor) }, actions.visitorGone)
    }

/**
 * Crosses the bottom of this place once, over what is there. Only the animal itself takes a touch. Meant for where nothing is
 * chosen, and above the main buttons: never beside the photos to sort.
 */
@Composable
internal fun Visiting(
    visit: Visit?,
    modifier: Modifier = Modifier,
) {
    if (visit == null) return
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        Crossing(visit, maxWidth.value, maxHeight.value)
    }
}

/** Everything is in dp and seconds, and read while placing and drawing: nothing is composed again at each frame. */
@Composable
private fun Crossing(
    visit: Visit,
    width: Float,
    height: Float,
) {
    val visitor = visit.visitor
    val now by rememberUpdatedState(visit)
    val haptics = LocalHapticFeedback.current
    val isNew = remember(visitor) { visit.isNew }
    val toLeft = remember(visitor) { Random.nextBoolean() }
    val road = Road(visitor, width, height)
    var age by remember(visitor) {
        mutableFloatStateOf(
            if (visit.isFirst) {
                -AT_ONCE
            } else {
                -Random.nextFloat() * LATEST -
                    EARLIEST
            },
        )
    }
    var walked by remember(visitor) { mutableFloatStateOf(0f) }
    var touchedAt by remember(visitor) { mutableStateOf<Float?>(null) }
    var isMet by remember(visitor) { mutableStateOf(false) }
    var words by remember(visitor) { mutableStateOf<String?>(null) }
    val name = stringResource(visitor.title)
    val news = stringResource(R.string.visitor_new, name)
    val answer = stringResource(visitor.answer)

    LaunchedEffect(visitor, width) {
        var last = withFrameNanos { it }
        while (walked < road.length) {
            val frame = withFrameNanos { it }
            // A frame that took long must not make it jump.
            val time = ((frame - last) / 1e9f).coerceAtMost(0.05f)
            last = frame
            age += time
            val touched = touchedAt
            if (touched != null && !visitor.flies && age - touched > ANSWER) touchedAt = null
            if (age > 0 && (touchedAt == null || visitor.flies)) walked += time
            // Well in sight.
            if (!isMet && walked > visitor.size.width.value * 1.5f / visitor.speed) {
                isMet = true
                if (isNew && touchedAt == null) words = news
                now.onMet()
            }
            val isSaid = touchedAt?.let { age - it > ANSWER } ?: (walked > road.said)
            if (words != null && isSaid) words = null
        }
        now.onGone()
    }
    DisposableEffect(visitor) {
        // Another screen was opened: it does not start again from the beginning.
        onDispose { if (isMet) now.onGone() }
    }

    fun pose() =
        Pose(
            maxOf(age, 0f),
            road.moving(walked),
            road.isResting(walked) && touchedAt == null,
            touchedAt?.let { age - it },
        )

    fun left() = road.left(walked).let { if (toLeft) width - it - visitor.size.width.value else it }

    fun top() = road.top(walked, touchedAt?.let { age - it })
    val touch = {
        if (touchedAt == null) {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            touchedAt = age
            words = answer
        }
    }
    Canvas(
        Modifier
            .layout { measurable, limits ->
                val placed = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
                layout(placed.width, placed.height) { placed.place(left().dp.roundToPx(), top().dp.roundToPx()) }
            }.size(visitor.size)
            .pointerInput(visitor) { detectTapGestures { touch() } }
            .clearAndSetSemantics {
                contentDescription = name
                onClick {
                    touch()
                    true
                }
            },
    ) {
        scale(if (toLeft) -1f else 1f, 1f) { draw(visitor, pose()) }
    }
    words?.let { text ->
        Text(
            text,
            Modifier
                .layout { measurable, limits ->
                    val placed = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
                    layout(placed.width, placed.height) {
                        val x = (left() + visitor.size.width.value / 2).dp.roundToPx() - placed.width / 2
                        val y = (top() - 4).dp.roundToPx() - placed.height
                        placed.place(x.coerceIn(0, maxOf(0, limits.maxWidth - placed.width)), maxOf(0, y))
                    }
                }.padding(horizontal = 8.dp)
                .background(MaterialTheme.colorScheme.inverseSurface, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.inverseOnSurface,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Where a visitor is after some seconds of walking, from the left to the right. */
internal class Road(
    private val visitor: Visitor,
    private val width: Float,
    private val height: Float,
) {
    private val half = (width + visitor.size.width.value) / visitor.speed / 2

    /** In seconds, the rest included. */
    val length = 2 * half + visitor.rest

    /** Until when a new one is named. */
    val said = minOf(length * 0.7f, visitor.size.width.value * 1.5f / visitor.speed + 4)

    fun isResting(time: Float) = time > half && time < half + visitor.rest

    fun moving(time: Float) = if (time < half) time else maxOf(half, time - visitor.rest)

    fun left(time: Float) = moving(time) * visitor.speed - visitor.size.width.value

    /** On the ground, or in the air. */
    fun top(
        time: Float,
        touched: Float?,
    ): Float {
        val ground = height - visitor.size.height.value
        val lift =
            when {
                visitor == Visitor.BUTTERFLY -> {
                    // Down to the middle, where it lands, then up again.
                    val far = abs(moving(time) - half) / half
                    ground * 0.75f * far + 14 * minOf(1f, far * 4) * sin(time * 3)
                }

                visitor == Visitor.SWALLOW -> {
                    // One long dive, down to the ground and up again.
                    val far = abs(moving(time) - half) / half
                    ground * 0.7f * far * far * (3 - 2 * far)
                }

                // In the sky all along, a little lower in the middle.
                visitor == Visitor.BALLOON -> {
                    val far = abs(moving(time) - half) / half
                    ground * (0.35f + 0.3f * far) + 5 * sin(time)
                }

                visitor == Visitor.OWL -> {
                    // Glides down, stays on the ground for a while, and goes up again.
                    val far = abs(moving(time) - half) / half
                    ground * 0.8f * far * far
                }

                else -> {
                    0f
                }
            }
        val flight = if (visitor.flies && touched != null) 90 * touched * touched else 0f
        return ground - lift - flight
    }
}

/** Who was met, and the shapes of those still to come. */
@Composable
internal fun MeetingsScreen(
    state: UiState,
    onLeave: () -> Unit,
) {
    BackHandler(onBack = onLeave)
    Page {
        Header(R.string.meetings_title, R.string.home, onLeave)
        Text(stringResource(R.string.meetings_text))
        // The one of these days on top, then the ones met: the others are what is still to be discovered. Nothing is said of
        // those of a season nor of the rare ones before they came: they cannot be waited for.
        val shown = Visitor.entries.filter { it in Visitor.USUAL || it in state.met }
        val isNow = { visitor: Visitor -> visitor.season != null && visitor.season == state.season }
        shown.sortedWith(compareBy({ !isNow(it) }, { it !in state.met })).forEach { visitor ->
            val times = state.met[visitor] ?: 0
            Meeting(visitor, times)
        }
    }
}

@Composable
private fun Meeting(
    visitor: Visitor,
    times: Int,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .background(
                if (times > 0) colors.secondaryContainer else colors.surfaceContainerHigh,
                RoundedCornerShape(28.dp),
            ).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(120.dp, 72.dp)) {
            if (times > 0) draw(visitor, Pose(isResting = true)) else drawShadow(visitor, colors.outline)
        }
        val text = if (times > 0) colors.onSecondaryContainer else colors.onSurfaceVariant
        Column(Modifier.weight(1f)) {
            if (times > 0) {
                Text(stringResource(visitor.title), color = text, style = MaterialTheme.typography.titleLarge)
                Text(pluralStringResource(R.plurals.meetings_times, times, times), color = text)
                (visitor.season?.liked() ?: R.string.meetings_rare.takeIf { visitor.isRare })?.let {
                    Text(stringResource(it), color = text, style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                Text(stringResource(R.string.meetings_unknown), color = text)
            }
        }
    }
}

private fun Season.liked() =
    when (this) {
        Season.SPRING -> R.string.meetings_spring
        Season.SUMMER -> R.string.meetings_summer
        Season.AUTUMN -> R.string.meetings_autumn
        Season.WINTER -> R.string.meetings_winter
    }

/** Seconds before one comes in: at once, it would not be a surprise. */
private const val AT_ONCE = 0.3f
private const val EARLIEST = 1.5f
private const val LATEST = 4f

/** Seconds that an answer to a touch lasts. */
private const val ANSWER = 2.2f
