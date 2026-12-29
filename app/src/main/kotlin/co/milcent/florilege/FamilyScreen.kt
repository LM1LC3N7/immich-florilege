package co.milcent.florilege

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import co.milcent.florilege.immich.FamilyScore
import co.milcent.florilege.immich.SharedAlbum

/** Nobody is there without having asked for it, and nobody is told that they are the last. */
@Composable
internal fun FamilyScreen(
    family: FamilyState,
    actions: Actions,
    onLeave: () -> Unit,
) {
    BackHandler(onBack = onLeave)
    LaunchedEffect(Unit) { actions.showFamily() }
    NewPlace(family.isOn)
    Page {
        Header(R.string.family_title, R.string.back, onLeave)
        if (family.isGone) Said(R.string.family_gone)
        if (!family.isOn) Text(stringResource(R.string.family_intro))
        when {
            family.lacksRights -> {
                Block {
                    Text(stringResource(R.string.family_rights))
                    SecondButton(R.string.kept_renew, actions.renewKey)
                }
            }

            family.isLost -> {
                Block {
                    Said(R.string.family_lost)
                    SecondButton(R.string.retry, actions.showFamily)
                }
            }

            family.isOn -> {
                family.scores?.let { Scores(it, family.me) } ?: LinearProgressIndicator(Modifier.fillMaxWidth())
            }

            else -> {
                family.albums?.let { Places(it, actions.joinFamily) }
                    ?: LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
        // Even when the rest is missing.
        if (family.isOn) {
            Block {
                Text(stringResource(R.string.family_leave_text))
                SecondButton(R.string.family_leave, actions.leaveFamily)
            }
        }
    }
}

@Composable
private fun Said(text: Int) = Text(stringResource(text), Modifier.semantics { liveRegion = LiveRegionMode.Polite })

@Composable
private fun Scores(
    scores: List<FamilyScore>,
    me: String?,
) {
    if (scores.isNotEmpty()) {
        Block {
            SectionTitle(R.string.family_together)
            val together = scores.sumOf { it.week }
            Text(pluralStringResource(R.plurals.family_week, together, together))
        }
        Block {
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                val best = scores.maxOf { it.week }
                scores.forEach { Score(it, it.userId == me, best) }
            }
        }
    }
    if (scores.none { it.userId == me }) {
        Text(stringResource(R.string.family_nothing))
    } else if (scores.size == 1) {
        Text(stringResource(R.string.family_alone))
    }
}

@Composable
private fun Score(
    score: FamilyScore,
    isMe: Boolean,
    best: Int,
) = Column(
    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
    verticalArrangement = Arrangement.spacedBy(6.dp),
) {
    val name = if (isMe) stringResource(R.string.family_you, score.name) else score.name
    val hasBest = score.week > 0 && score.week == best
    Text(if (hasBest) "🌟 $name" else name, fontWeight = FontWeight.SemiBold)
    if (score.week > 0) {
        Text(pluralStringResource(R.plurals.family_week, score.week, score.week))
        // The sentence says it.
        LinearProgressIndicator(
            { score.week.toFloat() / best },
            Modifier.fillMaxWidth().clearAndSetSemantics {},
        )
    }
    val size = Formatter.formatShortFileSize(LocalContext.current, score.bytes)
    Text(
        pluralStringResource(R.plurals.family_total, score.photos, score.photos, size),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun Places(
    albums: List<SharedAlbum>,
    onJoin: (SharedAlbum) -> Unit,
) {
    // Only its id: the list may change behind the question.
    var asked by rememberSaveable { mutableStateOf<String?>(null) }
    if (albums.isEmpty()) return Text(stringResource(R.string.family_no_album))
    Block {
        SectionTitle(R.string.family_albums)
        albums.forEach { album ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { asked = album.id }
                    .heightIn(min = 60.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(album.name, fontWeight = FontWeight.SemiBold)
                    val others = album.people - 1
                    Text(
                        pluralStringResource(R.plurals.family_people, others, others),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Icon(painterResource(R.drawable.ic_next), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    albums.find { it.id == asked }?.let { album ->
        Question(
            text = { QuestionText(stringResource(R.string.family_question_text, album.name)) },
            confirm = R.string.family_join,
            onConfirm = {
                asked = null
                onJoin(album)
            },
            title = R.string.family_question,
            onDismiss = { asked = null },
        )
    }
}
