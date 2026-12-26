package co.milcent.immichtri

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import co.milcent.immichtri.engine.Advice
import co.milcent.immichtri.engine.Criterion
import co.milcent.immichtri.engine.Photo
import co.milcent.immichtri.engine.Reason
import co.milcent.immichtri.engine.Verdict
import kotlin.math.roundToInt

/** Why the engine keeps this photo or not: the verdict, then the points of each criterion. */
@Composable
internal fun PhotoDetail(
    photo: Photo,
    advice: Advice,
) {
    val detail = advice.details[photo.id] ?: return
    Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Line(stringResource(detail.verdict.text()), bold = true)
        if (photo.id == advice.best.id) advice.reasons.forEach { Line("• " + stringResource(it.text())) }
        if (detail.values.isNotEmpty()) {
            Points(stringResource(R.string.detail_score), detail.score, 1.0, bold = true)
            // The heaviest first: that is where the difference comes from.
            detail.weights.entries.sortedByDescending { it.value }.forEach { (criterion, weight) ->
                Points(stringResource(criterion.text()), (detail.values[criterion] ?: 0.0) * weight, weight)
            }
        }
        val size =
            android.text.format.Formatter
                .formatShortFileSize(LocalContext.current, photo.fileSize)
        Line("${photo.width} × ${photo.height}" + if (photo.fileSize > 0) ", $size" else "")
        // Not saved with the scenes of an earlier start.
        if (photo.fileName.isNotEmpty()) Line(photo.fileName)
    }
}

@Composable
private fun Line(
    text: String,
    bold: Boolean = false,
) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
    fontWeight = if (bold) FontWeight.SemiBold else null,
)

@Composable
private fun Points(
    label: String,
    points: Double,
    limit: Double,
    bold: Boolean = false,
) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    val weight = if (bold) FontWeight.SemiBold else null
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = weight)
    Text(
        stringResource(R.string.detail_points, (points * 100).roundToInt(), (limit * 100).roundToInt()),
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = weight,
    )
}

private fun Verdict.text() =
    when (this) {
        Verdict.BEST -> R.string.verdict_best
        Verdict.ORIGINAL -> R.string.verdict_original
        Verdict.REMOVED -> R.string.verdict_removed
        Verdict.REMOVED_COPY -> R.string.verdict_removed_copy
        Verdict.KEPT_CLOSE -> R.string.verdict_close
        Verdict.KEPT_NO_REASON -> R.string.verdict_no_reason
        Verdict.KEPT_PROTECTED -> R.string.verdict_protected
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
        Criterion.FRAMING -> R.string.criterion_framing
        Criterion.PLACEMENT -> R.string.criterion_placement
        Criterion.LEVEL -> R.string.criterion_level
        Criterion.SIZE -> R.string.criterion_size
    }
