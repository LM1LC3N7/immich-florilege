package co.milcent.florilege

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.Criterion
import co.milcent.florilege.engine.Detail
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.engine.Reason
import co.milcent.florilege.engine.Verdict
import kotlin.math.roundToInt

/**
 * Why the engine keeps this photo or not, to be read at a glance: the verdict, a note, then one bar for each thing
 * that counts. The best photo for a bar has it in color, so that two photos side by side compare themselves.
 */
@Composable
internal fun PhotoDetail(
    photo: Photo,
    advice: Advice,
    /** Their names; null when they are not known. */
    albums: suspend (id: String) -> List<String>?,
    /** False where the file is told already. */
    hasFile: Boolean = true,
) {
    val detail = advice.details[photo.id] ?: return
    val isBest = photo.id == advice.best.id
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 12.dp)
            .background(colors.surfaceContainerHigh, RoundedCornerShape(22.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (detail.values.isNotEmpty()) Note((detail.score * 100).roundToInt(), isBest)
        Text(
            if (detail.verdict == Verdict.KEPT_ALBUM) {
                inAlbum(photo, albums)
            } else {
                stringResource(detail.verdict.text())
            },
            fontWeight = FontWeight.SemiBold,
        )
        if (isBest) {
            val reasons = advice.reasons.map { it.text() }.ifEmpty { listOfNotNull(decisive(advice)) }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) { reasons.forEach { Strength(stringResource(it)) } }
        }
        bars(detail, advice).forEach { if (it.label == R.string.criterion_composition) Flawless(it) else Bar(it) }
        flaws(detail).forEach {
            Text(
                "• " + stringResource(it),
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (hasFile) FileLine(photo)
    }
}

/** Which one, as soon as the library has told it. */
@Composable
private fun inAlbum(
    photo: Photo,
    albums: suspend (id: String) -> List<String>?,
): String {
    val names by key(photo.id) { produceState<List<String>?>(null) { value = albums(photo.id) } }
    val known = names.orEmpty()
    if (known.isEmpty()) return stringResource(R.string.verdict_album)
    val quoted = known.map { stringResource(R.string.verdict_album_name, it) }
    return pluralStringResource(R.plurals.verdict_albums, known.size, quoted.joinToString())
}

@Composable
private fun Note(
    note: Int,
    isBest: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val spoken = stringResource(R.string.detail_note, note)
    Row(Modifier.clearAndSetSemantics { contentDescription = spoken }, verticalAlignment = Alignment.Bottom) {
        Text(
            "$note",
            Modifier.alignByBaseline(),
            color = if (isBest) colors.primary else colors.onSurface,
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
        )
        Text(
            stringResource(R.string.detail_out_of),
            Modifier.alignByBaseline().padding(start = 4.dp),
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** What speaks for the chosen photo. */
@Composable
private fun Strength(text: String) =
    Text(
        "✓ $text",
        Modifier
            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        style = MaterialTheme.typography.bodyMedium,
    )

@Composable
private fun FileLine(photo: Photo) {
    val size =
        android.text.format.Formatter
            .formatShortFileSize(LocalContext.current, photo.fileSize)
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val style = MaterialTheme.typography.bodySmall
    Column {
        Text(
            "${photo.width} × ${photo.height}" +
                if (photo.fileSize >
                    0
                ) {
                    ", $size"
                } else {
                    ""
                },
            color = color,
            style = style,
        )
        // Not saved with the scenes of an earlier start.
        if (photo.fileName.isNotEmpty()) {
            Text(photo.fileName, color = color, style = style, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        }
    }
}

private class BarValue(
    val label: Int,
    /** 0..1. */
    val value: Double,
    /** As good as any other photo of the scene. */
    val leads: Boolean,
)

@Composable
private fun Bar(bar: BarValue) {
    val colors = MaterialTheme.colorScheme
    val percent = (bar.value * 100).roundToInt()
    val label = stringResource(bar.label)
    val spoken = label + ", " + stringResource(R.string.detail_note, percent)
    Column(
        Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row {
            val weight = if (bar.leads) FontWeight.SemiBold else null
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = weight)
            Text("$percent", style = MaterialTheme.typography.bodyMedium, fontWeight = weight)
        }
        Box(Modifier.fillMaxWidth().height(8.dp).background(colors.surfaceContainerLowest, CircleShape)) {
            Box(
                Modifier
                    // A trace is left of the lowest ones: a bar, not a hole.
                    .fillMaxWidth(bar.value.toFloat().coerceIn(0.04f, 1f))
                    .fillMaxHeight()
                    .background(if (bar.leads) colors.primary else colors.outline, CircleShape),
            )
        }
    }
}

/** Only faults are looked for: 100 would be read as a beautiful picture. They are told below. */
@Composable
private fun Flawless(bar: BarValue) {
    val label = stringResource(bar.label)
    val state = stringResource(if (bar.value >= FINE) R.string.composition_fine else R.string.composition_flawed)
    // Under each other: two photos side by side leave little room.
    Column(Modifier.clearAndSetSemantics { contentDescription = "$label, $state" }) {
        val weight = if (bar.leads) FontWeight.SemiBold else null
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = weight)
        Text(
            state,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** The heaviest first, the composition counting as a whole. The small ones only when the photos differ there. */
private fun bars(
    detail: Detail,
    advice: Advice,
): List<BarValue> {
    val scored = advice.details.values.filter { it.values.isNotEmpty() }
    return detail.weights.keys
        .groupBy { it.text() }
        .entries
        .sortedByDescending { (_, parts) -> parts.sumOf(detail.weights::getValue) }
        .mapNotNull { (label, parts) ->
            val all = scored.map { it.share(parts) }
            val isSmall = parts.all { it in SMALL }
            if (isSmall && all.max() - all.min() < VISIBLE) return@mapNotNull null
            val value = detail.share(parts)
            BarValue(label, value, leads = value >= all.max() - 0.005)
        }
}

/** The part reached of what [parts] can bring together. */
private fun Detail.share(parts: List<Criterion>): Double {
    val most = parts.sumOf { weights[it] ?: 0.0 }
    return if (most <= 0) 0.0 else parts.sumOf(::points) / most
}

/** What lowers the composition, in plain words. */
private fun flaws(detail: Detail): List<Int> = FLAWS.filterKeys { (detail.values[it] ?: 1.0) < 0.75 }.values.toList()

private val SMALL = setOf(Criterion.FRONTAL, Criterion.SIZE)
private const val VISIBLE = 0.1

/** Of all that the composition can bring. */
private const val FINE = 0.9

private val FLAWS =
    mapOf(
        Criterion.FRAMING to R.string.flaw_framing,
        Criterion.PLACEMENT to R.string.flaw_placement,
        Criterion.LEVEL to R.string.flaw_level,
        Criterion.BALANCE to R.string.flaw_balance,
    )

private fun Detail.points(criterion: Criterion) = (values[criterion] ?: 0.0) * (weights[criterion] ?: 0.0)

/** What brings the best photo the most over the next one, the composition counting as a whole; null for a tie. */
internal fun decisive(advice: Advice): Int? {
    val best = advice.details[advice.best.id]?.takeIf { it.values.isNotEmpty() } ?: return null
    val next =
        advice.details.values
            .filter { it !== best && it.values.isNotEmpty() }
            .maxByOrNull { it.score } ?: return null
    return best.weights.keys
        .groupBy { it.text() }
        .mapValues { (_, parts) -> parts.sumOf { best.points(it) - next.points(it) } }
        .filterValues { it >= 0.002 }
        .maxByOrNull { it.value }
        ?.key
}

/** What decided between two photos as good, for the line of a scene in the series. */
@Composable
internal fun tipping(advice: Advice): String =
    decisive(advice)?.let { stringResource(R.string.series_tipping, stringResource(it).lowercase()) }.orEmpty()

private fun Verdict.text() =
    when (this) {
        Verdict.BEST -> R.string.verdict_best
        Verdict.ORIGINAL -> R.string.verdict_original
        Verdict.REMOVED -> R.string.verdict_removed
        Verdict.REMOVED_COPY -> R.string.verdict_removed_copy
        Verdict.KEPT_CLOSE -> R.string.verdict_close
        Verdict.KEPT_NO_REASON -> R.string.verdict_no_reason
        Verdict.KEPT_PROTECTED -> R.string.verdict_protected
        Verdict.KEPT_ALBUM -> R.string.verdict_album
        Verdict.KEPT_RARE -> R.string.verdict_rare
        Verdict.KEPT_SERIES -> R.string.verdict_series
    }

private fun Reason.text() =
    when (this) {
        Reason.EYES_OPEN -> R.string.reason_eyes
        Reason.SHARPER -> R.string.reason_sharper
        Reason.SMILE -> R.string.reason_smile
        Reason.LIGHT -> R.string.reason_light
        Reason.FRAMING -> R.string.reason_framing
        Reason.SUBJECT -> R.string.reason_subject
        Reason.PLACEMENT -> R.string.reason_placement
        Reason.LEVEL -> R.string.reason_level
        Reason.BALANCE -> R.string.reason_balance
        Reason.LARGER -> R.string.reason_larger
        Reason.ORIGINAL -> R.string.reason_original
        Reason.PROTECTED -> R.string.reason_protected
    }

private fun Criterion.text() =
    when (this) {
        Criterion.EYES -> R.string.criterion_eyes
        Criterion.SHARPNESS -> R.string.criterion_sharpness
        Criterion.SMILE -> R.string.criterion_smile
        Criterion.FRONTAL -> R.string.criterion_frontal
        Criterion.EXPOSURE -> R.string.criterion_exposure
        Criterion.SIZE -> R.string.criterion_size
        else -> R.string.criterion_composition
    }
