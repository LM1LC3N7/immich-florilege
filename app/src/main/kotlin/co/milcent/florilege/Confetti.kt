package co.milcent.florilege

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Falls once, all over its place; not at all when animations are off in Android. Like paper: each piece at its own steady
 * pace, swinging and turning over. Time is in seconds, speed in heights of that place. In [season], petals, seeds, leaves
 * or flakes take the place of the paper.
 */
@Composable
internal fun Confetti(
    seed: Int,
    isLarge: Boolean,
    season: Season?,
) {
    var falling by remember(seed) { mutableStateOf(false) }
    LaunchedEffect(seed) { falling = true }
    val length = if (isLarge) 6f else 3.6f
    val passed by animateFloatAsState(
        if (falling) length else 0f,
        tween((length * 1_000).toInt(), easing = LinearEasing),
    )
    val scheme = MaterialTheme.colorScheme
    val fall = remember(season) { season?.let(::Fall) }
    val colors =
        when (season) {
            // Blue leaves say nothing of the autumn.
            Season.AUTUMN -> LEAVES

            // Thin lines: the palest color would not be seen.
            Season.SUMMER, Season.WINTER -> listOf(scheme.primary, scheme.tertiary, scheme.secondary)

            else -> listOf(scheme.primary, scheme.tertiary, scheme.secondary, scheme.primaryContainer)
        }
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
            if (fall != null) {
                // Larger than paper: fewer of them.
                if (index % 2 == 0) {
                    val alpha = minOf(1f, 2 * (length - passed))
                    val side = (0.8f + 0.5f * width).dp.toPx()
                    withTransform({
                        translate(center.x, center.y)
                        rotate(TURN_DEGREES * turn + 40 * swing, Offset.Zero)
                        // Flakes and seeds are never seen from the side.
                        scale(side, side * if (fall.turnsOver) flat(time, width) else 1f, Offset.Zero)
                    }) { with(fall) { draw(index / 2, colors[index / 2 % colors.size], alpha) } }
                }
                return@forEachIndexed
            }
            // Seen from the side, then flat again.
            val piece = Size((7 + 6 * width).dp.toPx(), thick * flat(time, width))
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

/** From 1, flat, to almost nothing, from the side. */
private fun flat(
    time: Float,
    width: Float,
) = 0.15f + 0.85f * abs(cos(time * (3 + 3 * width)))

/** The shapes of a season, in dp around their middle. */
private class Fall(
    private val season: Season,
) {
    val turnsOver get() = season == Season.SPRING || season == Season.AUTUMN
    private val shapes =
        when (season) {
            Season.SPRING -> listOf(PETAL)
            Season.SUMMER -> listOf(SEED)
            Season.AUTUMN -> listOf(BEECH, MAPLE, LIME)
            Season.WINTER -> listOf(FLAKE)
        }.map { PathParser().parsePathString(it).toPath() }
    private val stem = PathParser().parsePathString(STEM).toPath()

    fun DrawScope.draw(
        index: Int,
        color: Color,
        alpha: Float,
    ) {
        val shape = shapes[index % shapes.size]
        if (turnsOver) {
            drawPath(shape, color, alpha)
            if (season == Season.AUTUMN) drawPath(stem, color, alpha, Stroke(1.7f, cap = StrokeCap.Round))
        } else {
            drawPath(shape, color, alpha, Stroke(1.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** On any wallpaper and in the dark: the one place where a color is not that of the phone, drawings of animals aside. */
private val LEAVES = listOf(Color(0xFFD9822B), Color(0xFFC4502E), Color(0xFFE3AE3C), Color(0xFFA5663A))

private const val PETAL = "M0 9C-9 4 -9 -6 -3 -9C-1 -10 0 -8 0 -6.5C0 -8 1 -10 3 -9C9 -6 9 4 0 9Z"
private const val SEED =
    "M0 11V-1M0 -1L-8 -7M0 -1L-4.5 -10M0 -1L0 -11M0 -1L4.5 -10M0 -1L8 -7M-0.8 9L0.8 12M0.8 9L-0.8 12"
private const val BEECH = "M0 -11C9 -6 9 5 0 11C-9 5 -9 -6 0 -11Z"
private const val MAPLE = "M0 -13L3 -6L9 -9L7 -2L13 1L6 4L7 9L0 7L-7 9L-6 4L-13 1L-7 -2L-9 -9L-3 -6Z"
private const val LIME = "M0 -11C14 -4 13 9 5 9C2 9 0 8 0 7C0 8 -2 9 -5 9C-13 9 -14 -4 0 -11Z"
private const val STEM = "M0 6V16"
private const val FLAKE =
    "M0 -9V9M-7.8 -4.5L7.8 4.5M-7.8 4.5L7.8 -4.5" +
        "M-2.5 -7.6L0 -5L2.5 -7.6M-2.5 7.6L0 5L2.5 7.6" +
        "M5.3 -6L4.3 -2.5L7.8 -1.6M-5.3 6L-4.3 2.5L-7.8 1.6M7.8 1.6L4.3 2.5L5.3 6M-7.8 -1.6L-4.3 -2.5L-5.3 -6"

private const val TURN = 6.28f
private const val TURN_DEGREES = 360
