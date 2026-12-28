package co.milcent.florilege

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Lines that cross a whole tablet are hard to follow. */
internal val WIDEST = 640.dp

/** Photos may take more room than words. */
private val WIDEST_PHOTOS = 1200.dp

/** Width of the buttons beside the photos. */
internal val SIDE = 280.dp

/** From here, two blocks side by side are each as wide as on a phone. */
private val TWO_COLUMNS = 680.dp

/** On its side: the height is for the photos, the buttons go beside them. A phone, a tablet or a half of its screen. */
@Composable
internal fun isWide(): Boolean {
    val size = LocalWindowInfo.current.containerDpSize
    return size.width > size.height && size.width >= SIDE * 2
}

/** What is looked at, and the buttons that never move: below it, or beside it when the screen is on its side. */
@Composable
internal fun Framed(
    content: @Composable (Modifier) -> Unit,
    buttons: @Composable ColumnScope.() -> Unit,
) {
    NewPlace()
    val frame = Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)
    if (isWide()) {
        Row(
            frame.wrapContentWidth().widthIn(max = WIDEST_PHOTOS + SIDE),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            content(Modifier.weight(1f).fillMaxHeight())
            Column(
                Modifier.width(SIDE).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                content = buttons,
            )
        }
    } else {
        Column(
            frame,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            content(Modifier.weight(1f).wrapContentWidth().widthIn(max = WIDEST_PHOTOS))
            Column(Modifier.centered(), verticalArrangement = Arrangement.spacedBy(12.dp), content = buttons)
        }
    }
}

/** The end of something, or a stop on the way: what is said, and what comes next at the usual place. */
@Composable
internal fun Ending(
    text: @Composable ColumnScope.() -> Unit,
    buttons: @Composable ColumnScope.() -> Unit,
) = Framed(content = { modifier ->
    Column(
        modifier.verticalScroll(rememberScrollState()).centered(),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        content = text,
    )
}, buttons)

/** Two choices of the same weight: both on screen at once, whichever way it is held. */
@Composable
internal fun Choices(
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit,
) = if (isWide()) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        first(Modifier.weight(1f))
        second(Modifier.weight(1f))
    }
} else {
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        first(Modifier)
        second(Modifier)
    }
}

/** One column on a phone, two where there is room; each block goes where the column is the shortest, and stays there. */
@Composable
internal fun Blocks(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) = Layout(content, modifier) { measurables, constraints ->
    val gap = 12.dp.roundToPx()
    val columns = if (constraints.maxWidth >= TWO_COLUMNS.roundToPx()) 2 else 1
    val width = (constraints.maxWidth - gap * (columns - 1)) / columns
    val heights = IntArray(columns)
    val placed =
        measurables.map { measurable ->
            val block = measurable.measure(Constraints.fixedWidth(width))
            val column = heights.indices.minBy { heights[it] }
            val top = heights[column]
            heights[column] += block.height + gap
            Triple(block, column * (width + gap), top)
        }
    layout(constraints.maxWidth, (heights.max() - gap).coerceAtLeast(0)) {
        placed.forEach { (block, x, y) -> block.placeRelative(x, y) }
    }
}

/** As many photos across as fit, but no more than [most]: three photos fill a tablet, instead of a corner of it. */
internal class Across(
    private val least: Dp,
    private val most: Int,
) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(
        availableSize: Int,
        spacing: Int,
    ): List<Int> {
        val count = ((availableSize + spacing) / (least.roundToPx() + spacing)).coerceIn(1, maxOf(1, most))
        val room = availableSize - spacing * (count - 1)
        return List(count) { room / count + if (it < room % count) 1 else 0 }
    }

    override fun equals(other: Any?) = other is Across && other.least == least && other.most == most

    override fun hashCode() = least.hashCode() * 31 + most
}
