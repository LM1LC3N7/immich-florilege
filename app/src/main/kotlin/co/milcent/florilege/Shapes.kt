package co.milcent.florilege

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The large rounded block that groups what goes together, on every screen. */
@Composable
internal fun Block(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) = Column(
    modifier
        .fillMaxWidth()
        .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(28.dp))
        .padding(20.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
    content = content,
)

/** The mark of a kept photo. */
@Composable
internal fun Tick(
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier.size(size)) {
        drawCircle(colors.primary)
        drawTick(colors.onPrimary, scale = 1f)
    }
}

/** The mark of a photo that is not kept: a sign as well as a paler picture. */
@Composable
internal fun Leaving(
    size: Dp,
    toTrash: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.size(size).background(colors.surface, CircleShape), contentAlignment = Alignment.Center) {
        val icon = painterResource(if (toTrash) R.drawable.ic_trash else R.drawable.ic_close)
        Icon(icon, null, Modifier.size(size * 0.65f), tint = colors.onSurface)
    }
}

/** The way to the next goal, on a primaryContainer: what is done stands out, not what is left. */
@Composable
internal fun ProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val color = MaterialTheme.colorScheme.onPrimaryContainer
    // Fills up when the screen opens; at once when animations are off in Android.
    var target by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(progress) { target = progress.coerceIn(0f, 1f) }
    val shown by animateFloatAsState(target, tween(700))
    Canvas(modifier) {
        val width = size.minDimension * 0.11f
        val stroke = Stroke(width, cap = StrokeCap.Round)
        val corner = Offset(width / 2, width / 2)
        val inside = Size(size.width - width, size.height - width)
        drawArc(color.copy(alpha = 0.25f), 0f, 360f, false, corner, inside, style = stroke)
        if (shown > 0) {
            drawArc(color, -90f, 360 * shown, false, corner, inside, style = stroke)
        }
        drawTick(color, scale = 0.8f)
    }
}

private fun DrawScope.drawTick(
    color: Color,
    scale: Float,
) {
    val unit = size.minDimension / 2 * scale
    val tick =
        Path().apply {
            moveTo(center.x - 0.42f * unit, center.y + 0.03f * unit)
            lineTo(center.x - 0.12f * unit, center.y + 0.33f * unit)
            lineTo(center.x + 0.45f * unit, center.y - 0.28f * unit)
        }
    drawPath(tick, color, style = Stroke(0.2f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
