package co.milcent.florilege

import android.animation.ValueAnimator
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import co.milcent.florilege.immich.Clutter

/**
 * What the app is doing meanwhile, in small: three photos of the same animal are dealt, looked at one by one, and the good
 * one is kept. Below, how many photos of the person were really looked at.
 */
@Composable
internal fun SortingShow(state: UiState) {
    val time by showTime()
    val round by remember { derivedStateOf { (time / ROUND).toInt() } }
    // Another order each time: the wait is not always the same.
    val order = remember { Visitor.entries.filter { it.comesIn(state.season) }.shuffled() }
    val visitor = order[round % order.size]
    val colors = MaterialTheme.colorScheme
    val show: @Composable (Modifier) -> Unit = {
        Canvas(
            it
                .widthIn(max = 420.dp)
                .aspectRatio(1.35f)
                .clipToBounds()
                .clearAndSetSemantics {},
        ) {
            cards(visitor, round, time - round * ROUND, colors.primary, colors.onPrimary)
        }
    }
    val words: @Composable () -> Unit = {
        if (state.visits) {
            val isMet = visitor in state.met
            Text(
                stringResource(
                    if (isMet) R.string.wait_met else R.string.wait_unmet,
                    stringResource(visitor.title),
                ),
                // A decoration: a screen reader would say it again and again.
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = fade(time - round * ROUND) }
                    .clearAndSetSemantics {},
                textAlign = TextAlign.Center,
                // What is below stays in place, whoever comes.
                minLines = 2,
            )
        }
        Text(
            if (state.looked > 0) {
                pluralStringResource(R.plurals.wait_looked, state.looked, state.looked)
            } else {
                stringResource(R.string.wait_text)
            },
            Modifier.fillMaxWidth(),
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        // A wait without a reason looks like a failure.
        if (state.lookedInVain >= LONG) {
            Text(stringResource(R.string.wait_long), Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        }
    }
    if (isWide()) {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            show(Modifier.weight(1f))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { words() }
        }
    } else {
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            show(Modifier.fillMaxWidth())
            words()
        }
    }
}

/** Seconds since the show began; stands on the choice when animations are off. */
@Composable
private fun showTime(): State<Float> {
    val moves = remember { ValueAnimator.areAnimatorsEnabled() }
    val time = remember { mutableFloatStateOf(if (moves) 0f else CHOSEN) }
    if (moves) {
        LaunchedEffect(Unit) {
            val start = withInfiniteAnimationFrameNanos { it }
            while (true) time.floatValue = withInfiniteAnimationFrameNanos { (it - start) / 1e9f }
        }
    }
    return time
}

/** The cleaning in small: of three pictures dealt, the one without a value falls, and the others stay. */
@Composable
internal fun CleaningShow(
    clutter: Clutter,
    modifier: Modifier = Modifier,
) {
    val time by showTime()
    val order = remember { Visitor.USUAL.shuffled() }
    val colors = MaterialTheme.colorScheme
    Canvas(
        modifier
            // On its side, the words below must stay in sight.
            .widthIn(max = if (isWide()) 260.dp else 420.dp)
            .fillMaxWidth()
            .aspectRatio(1.35f)
            .clipToBounds()
            .clearAndSetSemantics {},
    ) {
        val round = (time / ROUND).toInt()
        cleaned(clutter, order, round, time - round * ROUND, colors.primary, colors.onPrimary)
    }
}

private fun DrawScope.cleaned(
    clutter: Clutter,
    order: List<Visitor>,
    round: Int,
    time: Float,
    accent: Color,
    onAccent: Color,
) {
    val bad = (round + 1) % CARDS
    val width = size.width * 0.27f
    val card = Size(width, width * 1.3f)
    val leaves = part(time, LEAVES, ROUND)
    val falls = part(time, CHOICE, CHOSEN + 0.4f)
    for (index in 0 until CARDS) {
        val dealt = part(time, index * 0.18f, index * 0.18f + 0.55f)
        val looked = part(time, look(index), look(index) + 0.18f) - part(time, look(index) + 0.38f, look(index) + 0.55f)
        val x = size.width * (0.5f + (index - 1) * 0.3f)
        val fall = if (index == bad) falls * falls else 0f
        val y =
            between(-card.height, size.height * 0.48f, dealt) - size.height * 0.05f * looked +
                size.height * 0.95f * fall
        val visitor = order[(round + index) % order.size]
        withTransform({
            translate(x - card.width / 2, y - card.height / 2)
            rotate((index - 1) * 4f + 35f * fall, Offset(card.width / 2, card.height / 2))
        }) {
            pale(Rect(Offset.Zero, card).inflate(width * 0.25f), if (index == bad) 1 - fall else 1 - leaves) {
                when {
                    index != bad -> photo(visitor, card, null, time, looked, accent)
                    clutter == Clutter.BLURRED -> photo(visitor, card, 0, time, looked, accent)
                    clutter == Clutter.REMINDERS -> parking(card, looked, accent)
                    clutter == Clutter.PHOTO_COPIES -> photo(visitor, card, 0, time, looked, accent)
                    clutter.isVideo -> film(card, looked, accent)
                    else -> page(clutter, card, looked, accent)
                }
                if (index != bad) tick(Offset(card.width, 0f), width * 0.16f * falls, accent, onAccent)
            }
        }
    }
}

/** A screenshot with its messages, or a receipt with its lines and its total. */
private fun DrawScope.page(
    clutter: Clutter,
    card: Size,
    looked: Float,
    accent: Color,
) {
    val isScreen = clutter != Clutter.RECEIPTS
    val edge = card.width * 0.07f
    val corner = CornerRadius(card.width * if (isScreen) 0.14f else 0.03f)
    drawRoundRect(Color.Black.copy(alpha = 0.14f), Offset(0f, edge * 0.6f), card, corner)
    drawRoundRect(if (isScreen) INK else Color.White, Offset.Zero, card, corner)
    if (isScreen) {
        drawRoundRect(
            SKY,
            Offset(edge, edge * 1.6f),
            Size(card.width - 2 * edge, card.height - 3.2f * edge),
            CornerRadius(edge),
        )
    }
    val lines = 6
    for (line in 0 until lines) {
        val y = card.height * (0.24f + line * 0.115f)
        val isLast = line == lines - 1
        val stroke = card.height * if (isLast) 0.05f else 0.028f
        val left = card.width * 0.2f
        val right = card.width * 0.8f
        if (isScreen) {
            // Messages, from one side then the other.
            val from = if (line % 2 == 0) left else card.width * 0.42f
            val to = if (line % 2 == 0) card.width * 0.58f else right
            drawLine(
                if (line % 2 ==
                    0
                ) {
                    Color.White
                } else {
                    GRASS
                },
                Offset(from, y),
                Offset(to, y),
                stroke * 2,
                StrokeCap.Round,
            )
        } else {
            drawLine(PENCIL, Offset(left, y), Offset(left + card.width * 0.3f, y), stroke)
            drawLine(PENCIL, Offset(right - card.width * 0.14f, y), Offset(right, y), stroke)
        }
    }
    drawRoundRect(accent.copy(alpha = looked), Offset.Zero, card, corner, style = Stroke(edge * 0.7f))
}

/** The sign of a car park, and the number of the space below. */
private fun DrawScope.parking(
    card: Size,
    looked: Float,
    accent: Color,
) {
    val edge = card.width * 0.07f
    val corner = CornerRadius(card.width * 0.08f)
    drawRoundRect(Color.Black.copy(alpha = 0.14f), Offset(0f, edge * 0.6f), card, corner)
    drawRoundRect(Color.White, Offset.Zero, card, corner)
    val sign = Size(card.width * 0.6f, card.width * 0.6f)
    val at = Offset(card.width * 0.2f, card.height * 0.13f)
    drawRoundRect(SIGN, at, sign, CornerRadius(sign.width * 0.16f))
    val stroke = Stroke(sign.width * 0.13f)
    val stem = at.x + sign.width * 0.36f
    drawLine(
        Color.White,
        Offset(stem, at.y + sign.height * 0.2f),
        Offset(stem, at.y + sign.height * 0.82f),
        stroke.width,
    )
    drawArc(
        Color.White,
        startAngle = -90f,
        sweepAngle = 180f,
        useCenter = false,
        Offset(stem - sign.width * 0.27f, at.y + sign.height * 0.265f),
        Size(sign.width * 0.54f, sign.height * 0.29f),
        style = stroke,
    )
    for (line in 0..1) {
        val y = card.height * (0.74f + line * 0.1f)
        drawLine(
            PENCIL,
            Offset(card.width * 0.25f, y),
            Offset(card.width * (0.75f - line * 0.15f), y),
            card.height * 0.035f,
        )
    }
    drawRoundRect(accent.copy(alpha = looked), Offset.Zero, card, corner, style = Stroke(edge * 0.7f))
}

/** A piece of film, with the sign to play it. */
private fun DrawScope.film(
    card: Size,
    looked: Float,
    accent: Color,
) {
    val edge = card.width * 0.07f
    val corner = CornerRadius(card.width * 0.08f)
    drawRoundRect(Color.Black.copy(alpha = 0.14f), Offset(0f, edge * 0.6f), card, corner)
    drawRoundRect(INK, Offset.Zero, card, corner)
    val hole = Size(card.width * 0.09f, card.width * 0.09f)
    for (row in 0 until 7) {
        val y = card.height * (0.06f + row * 0.135f)
        for (x in listOf(card.width * 0.05f, card.width * 0.86f)) {
            drawRoundRect(Color.White, Offset(x, y), hole, CornerRadius(hole.width * 0.25f))
        }
    }
    drawRect(SKY, Offset(card.width * 0.2f, card.height * 0.06f), Size(card.width * 0.6f, card.height * 0.88f))
    val sign =
        Path().apply {
            moveTo(card.width * 0.4f, card.height * 0.38f)
            lineTo(card.width * 0.66f, card.height * 0.5f)
            lineTo(card.width * 0.4f, card.height * 0.62f)
            close()
        }
    drawPath(sign, Color.White)
    drawRoundRect(accent.copy(alpha = looked), Offset.Zero, card, corner, style = Stroke(edge * 0.7f))
}

/** In and out with the cards. */
private fun fade(time: Float) = minOf(part(time, 0.2f, 0.7f), 1 - part(time, LEAVES, ROUND))

/** How far between two moments, slowing down at both ends. */
private fun part(
    time: Float,
    from: Float,
    to: Float,
): Float = ((time - from) / (to - from)).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

private fun between(
    from: Float,
    to: Float,
    share: Float,
) = from + (to - from) * share

/** The good one is not always at the same place. */
private fun DrawScope.cards(
    visitor: Visitor,
    round: Int,
    time: Float,
    accent: Color,
    onAccent: Color,
) {
    val best = (round + 1) % CARDS
    val width = size.width * 0.31f
    val card = Size(width, width * 1.3f)
    val chosen = part(time, CHOICE, CHOSEN)
    val leaves = part(time, LEAVES, ROUND)
    // The good one last, on top of the others.
    for (index in (0 until CARDS).sortedBy { it == best }) {
        val isBest = index == best
        val dealt = part(time, index * 0.18f, index * 0.18f + 0.55f)
        val place = size.width * (0.5f + (index - 1) * 0.325f)
        val looked = part(time, look(index), look(index) + 0.18f) - part(time, look(index) + 0.38f, look(index) + 0.55f)
        val x = if (isBest) between(place, size.width / 2, chosen) else place
        val y =
            between(size.height + card.height, size.height * 0.52f, dealt) - size.height * 0.05f * looked +
                if (isBest) -size.height * 0.75f * leaves * leaves else size.height * 0.3f * chosen
        val zoom = 1 + 0.05f * looked + if (isBest) 0.5f * chosen else 0f
        val tilt = (index - 1) * 5f * if (isBest) 1 - chosen else 1 + chosen
        withTransform({
            translate(x - card.width / 2, y - card.height / 2)
            rotate(tilt, Offset(card.width / 2, card.height / 2))
            scale(zoom, zoom, Offset(card.width / 2, card.height / 2))
        }) {
            // As one thing: what is behind must not show through its parts.
            pale(Rect(Offset.Zero, card).inflate(width * 0.2f), if (isBest) 1 - leaves else 1 - chosen) {
                val first = (0 until CARDS).first { it != best }
                val flaw = if (isBest) null else (round + if (index == first) 0 else 1) % 2
                photo(visitor, card, flaw, time, looked, accent)
                if (isBest) tick(Offset(card.width, 0f), width * 0.16f * chosen, accent, onAccent)
            }
        }
    }
}

/** One after the other. */
private fun look(index: Int) = 0.95f + index * 0.42f

/** Printed on paper, with a white edge. [flaw]: 0 blurred, 1 badly framed, null for the good one. */
internal fun DrawScope.photo(
    visitor: Visitor,
    card: Size,
    flaw: Int?,
    time: Float,
    looked: Float,
    accent: Color,
) {
    val edge = card.width * 0.07f
    val corner = CornerRadius(card.width * 0.08f)
    drawRoundRect(Color.Black.copy(alpha = 0.14f), Offset(0f, edge * 0.6f), card, corner)
    drawRoundRect(Color.White, Offset.Zero, card, corner)
    drawRoundRect(
        accent.copy(alpha = looked),
        Offset.Zero,
        card,
        corner,
        style = Stroke(edge * 0.7f),
    )
    val picture = Size(card.width - 2 * edge, card.height - 4 * edge)
    clipRect(edge, edge, edge + picture.width, edge + picture.height) {
        inset(edge, edge, size.width - edge - picture.width, size.height - edge - picture.height) {
            drawRect(SKY)
            drawOval(
                GRASS,
                Offset(-picture.width * 0.3f, picture.height * 0.68f),
                Size(picture.width * 1.6f, picture.height * 0.8f),
            )
            drawCircle(SUN, picture.width * 0.1f, Offset(picture.width * 0.8f, picture.height * 0.18f))
            animal(visitor, picture, flaw, time)
        }
    }
}

private fun DrawScope.animal(
    visitor: Visitor,
    picture: Size,
    flaw: Int?,
    time: Float,
) {
    // A family is wider than the paper.
    val wide = if (visitor == Visitor.DUCKS) 1.05f else 0.82f
    val side = Offset(picture.width * (1 - wide) / 2, picture.height * 0.34f)
    val room = Size(picture.width * wide, picture.height * 0.5f)

    fun one(
        shift: Offset,
        pose: Pose,
    ) = withTransform({ translate(side.x + shift.x, side.y + shift.y) }) {
        inset(0f, 0f, size.width - room.width, size.height - room.height) { draw(visitor, pose) }
    }
    when (flaw) {
        null -> {
            one(Offset.Zero, Pose(age = time, isResting = true))
        }

        // It moved: several of it, each one pale.
        0 -> {
            for (step in -2..2) {
                pale(
                    Rect(Offset.Zero, picture),
                    0.3f,
                ) { one(Offset(step * picture.width * 0.045f, 0f), Pose(walk = 0.3f)) }
            }
        }

        // Tilted, too close, and half out of the picture.
        else -> {
            withTransform({
                rotate(-14f, Offset(picture.width / 2, picture.height / 2))
                scale(1.35f, 1.35f, Offset(picture.width / 2, picture.height / 2))
            }) { one(Offset(picture.width * 0.42f, picture.height * 0.08f), Pose()) }
        }
    }
}

private fun DrawScope.pale(
    place: Rect,
    alpha: Float,
    content: DrawScope.() -> Unit,
) {
    val paint =
        Paint().apply { this.alpha = alpha }
    drawContext.canvas.saveLayer(
        place,
        paint,
    )
    content()
    drawContext.canvas.restore()
}

internal fun DrawScope.tick(
    center: Offset,
    radius: Float,
    color: Color,
    mark: Color,
) {
    if (radius <= 0f) return
    drawCircle(color, radius, center)
    val points =
        listOf(Offset(-0.42f, 0.04f), Offset(-0.1f, 0.34f), Offset(0.45f, -0.3f)).map { center + it * radius }
    for ((from, to) in points.zipWithNext()) drawLine(mark, from, to, radius * 0.2f, StrokeCap.Round)
}

private const val CARDS = 3

/** Photos looked at without a scene, before saying that this is normal. */
private const val LONG = 60

/** Seconds: the choice begins, is made, the good one flies away, and the next animal comes. */
private const val CHOICE = 2.4f
private const val CHOSEN = 2.95f
private const val LEAVES = 4f
private const val ROUND = 4.6f

private val INK = Color(0xFF3A3F4B)
private val PENCIL = Color(0xFF8A8F99)

/** Of the car parks, everywhere. */
private val SIGN = Color(0xFF2F6FC4)
private val SKY = Color(0xFFBFE0F5)
private val GRASS = Color(0xFF8CC084)
private val SUN = Color(0xFFFFD766)
