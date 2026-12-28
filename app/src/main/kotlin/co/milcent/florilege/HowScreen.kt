package co.milcent.florilege

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import co.milcent.florilege.engine.Weights

/** How the app works, in plain words and small drawings: whoever wonders finds it, nobody has to read it. */
@Composable
internal fun HowScreen(
    state: UiState,
    onLeave: () -> Unit,
) {
    BackHandler(onBack = onLeave)
    Page {
        Header(R.string.how_title, R.string.back, onLeave)
        Text(stringResource(R.string.how_intro))
        Block {
            SectionTitle(R.string.how_near)
            Drawing { near(it) }
            Text(stringResource(R.string.how_near_text))
        }
        if (!state.isLocal) {
            Block {
                SectionTitle(R.string.how_immich)
                Text(stringResource(R.string.how_immich_text))
            }
        }
        Block {
            SectionTitle(R.string.how_same)
            Drawing { apart(it) }
            Text(stringResource(R.string.how_same_text))
            stringArrayResource(if (state.isLocal) R.array.how_apart_phone else R.array.how_apart).forEach {
                Text("•\u00a0$it")
            }
        }
        Block {
            SectionTitle(R.string.how_best)
            Drawing { best(it) }
            Text(stringResource(if (state.isLocal) R.string.how_best_text_phone else R.string.how_best_text))
            weights(state.isLocal).forEach { (name, weight) -> Weight(stringResource(name), weight) }
            Text(stringResource(R.string.how_best_more), style = MaterialTheme.typography.bodyMedium)
        }
        Block {
            SectionTitle(R.string.how_doubt)
            Text(stringResource(if (state.isLocal) R.string.how_doubt_text_phone else R.string.how_doubt_text))
        }
        Block {
            SectionTitle(R.string.how_home)
            Text(stringResource(if (state.isLocal) R.string.how_home_text_phone else R.string.how_home_text))
        }
    }
}

/** Those of the engine, so that this page never tells something else. Without faces, theirs go to the sharpness. */
internal fun weights(isLocal: Boolean): List<Pair<Int, Double>> {
    val all = Weights()
    val faces = all.eyes + all.smile + all.frontal + all.placement
    return if (isLocal) {
        listOf(
            R.string.criterion_sharpness to all.sharpness + faces,
            R.string.criterion_composition to all.framing + all.level + all.balance,
            R.string.criterion_exposure to all.exposure,
            R.string.criterion_size to all.size,
        )
    } else {
        listOf(
            R.string.criterion_eyes to all.eyes,
            R.string.criterion_sharpness to all.sharpness,
            R.string.criterion_composition to all.framing + all.placement + all.level + all.balance,
            R.string.criterion_exposure to all.exposure,
            R.string.criterion_smile to all.smile,
            R.string.criterion_frontal to all.frontal,
            R.string.criterion_size to all.size,
        )
    }.sortedByDescending { it.second }
}

@Composable
private fun Weight(
    name: String,
    weight: Double,
) = Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
    val colors = MaterialTheme.colorScheme
    Row {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(
            stringResource(R.string.how_weight, Math.round(weight * 100).toInt()),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    val shape = RoundedCornerShape(4.dp)
    Box(Modifier.fillMaxWidth().height(8.dp).background(colors.surfaceContainerLowest, shape)) {
        Box(Modifier.fillMaxWidth(weight.toFloat()).fillMaxHeight().background(colors.primary, shape))
    }
}

/** Says nothing that the words beside it do not. */
@Composable
private fun Drawing(draw: DrawScope.(Pair<Color, Color>) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(150.dp)
            .padding(vertical = 8.dp)
            .clipToBounds()
            .clearAndSetSemantics {},
    ) { draw(colors.primary to colors.onPrimary) }
}

private fun DrawScope.card(
    visitor: Visitor,
    x: Float,
    flaw: Int? = null,
    tilt: Float = 0f,
    content: DrawScope.(Size) -> Unit = {},
) {
    val card = Size(size.height * 0.62f, size.height * 0.8f)
    withTransform({
        translate(center.x + x * size.height - card.width / 2, center.y - card.height / 2)
        rotate(tilt, Offset(card.width / 2, card.height / 2))
    }) {
        photo(visitor, card, flaw, time = 0f, looked = 0f, Color.Transparent)
        content(card)
    }
}

/** Two of one moment, close to each other; the third one is of another. */
private fun DrawScope.near(colors: Pair<Color, Color>) {
    card(Visitor.CAT, -0.62f, tilt = -5f)
    card(Visitor.CAT, -0.2f, tilt = 4f)
    card(Visitor.DUCKS, 0.75f)
    val y = size.height * 0.97f
    val stroke = size.height * 0.035f

    fun line(
        from: Float,
        to: Float,
    ) = drawLine(
        colors.first,
        Offset(center.x + from * size.height, y),
        Offset(center.x + to * size.height, y),
        stroke,
        StrokeCap.Round,
    )
    line(-0.85f, 0.05f)
    line(0.5f, 1f)
}

/** The same place, but somebody else: both stay. */
private fun DrawScope.apart(colors: Pair<Color, Color>) {
    card(Visitor.CAT, -0.55f)
    card(Visitor.HEDGEHOG, 0.55f)
    val stroke = size.height * 0.04f
    val half = size.height * 0.1f
    for (side in listOf(-0.045f, 0.045f)) {
        val y = center.y + side * size.height
        drawLine(colors.first, Offset(center.x - half, y), Offset(center.x + half, y), stroke, StrokeCap.Round)
    }
    drawLine(
        colors.first,
        Offset(center.x - half * 0.6f, center.y + half * 1.3f),
        Offset(center.x + half * 0.6f, center.y - half * 1.3f),
        stroke,
        StrokeCap.Round,
    )
}

/** Blurred, good, badly framed. */
private fun DrawScope.best(colors: Pair<Color, Color>) {
    card(Visitor.CAT, -0.75f, flaw = 0)
    card(Visitor.CAT, 0.75f, flaw = 1)
    card(Visitor.CAT, 0f) { tick(Offset(it.width, 0f), it.width * 0.17f, colors.first, colors.second) }
}
