package co.milcent.florilege

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

/** On the home screen: who sorted this week, and once, that the app joined by itself. */
@Composable
internal fun FamilyNews(
    family: FamilyState,
    actions: Actions,
    onOpen: () -> Unit,
) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    // Nothing was written yet for who has sorted nothing.
    if (family.isNew && family.scores?.none { it.userId == family.me } != true) {
        Block {
            Text(stringResource(R.string.family_new, family.album.orEmpty()))
            Pair(
                { SmallButton(null, R.string.family_leave, it, actions.leaveFamily) },
                { SmallButton(null, R.string.family_stay, it, actions.stayInFamily) },
            )
        }
    }
    val scores = family.scores.orEmpty()
    if (scores.isNotEmpty()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.family_title), fontWeight = FontWeight.SemiBold)
                val best = scores.maxOf { it.week }
                atAGlance(scores, family.me).forEach { ShortScore(it, it.userId == family.me, best) }
            }
            Icon(painterResource(R.drawable.ic_next), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The first ones, and always the person. */
internal fun atAGlance(
    scores: List<FamilyScore>,
    me: String?,
): List<FamilyScore> {
    val first = scores.take(ON_HOME)
    val mine = scores.find { it.userId == me }
    return if (mine == null || mine in first) first else first.dropLast(1) + mine
}

@Composable
private fun ShortScore(
    score: FamilyScore,
    isMe: Boolean,
    best: Int,
) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(shownName(score, isMe, best), Modifier.weight(1f))
    val isOver = score.week == 0
    Text(
        stringResource(
            if (isOver) R.string.family_short_total else R.string.family_short_week,
            number(if (isOver) score.photos else score.week),
        ),
        Modifier.padding(end = 8.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Above the trophies: everyone's figures, or the way to have them. */
@Composable
internal fun FamilySummary(
    family: FamilyState,
    actions: Actions,
    onOpen: () -> Unit,
) {
    if (!family.isOn) {
        return HomeRow(stringResource(R.string.family_title), stringResource(R.string.family_row), onOpen)
    }
    LaunchedEffect(Unit) { actions.showFamily() }
    val scores = family.scores
    when {
        scores != null -> Scores(scores, family.me)
        family.isLost -> Said(R.string.family_lost)
        !family.lacksRights -> LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    HomeRow(
        family.album?.let { stringResource(R.string.family_album, it) } ?: stringResource(R.string.family_title),
        stringResource(R.string.family_manage),
        onOpen,
    )
}

/** Nobody is told that they are the last. */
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
    Text(shownName(score, isMe, best), fontWeight = FontWeight.SemiBold)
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
private fun shownName(
    score: FamilyScore,
    isMe: Boolean,
    best: Int,
): String {
    val name = if (isMe) stringResource(R.string.family_you, score.name) else score.name
    return if (score.week > 0 && score.week == best) "🌟 $name" else name
}

@Composable
private fun Places(
    albums: List<SharedAlbum>,
    onJoin: (SharedAlbum) -> Unit,
) {
    // Only its id: the list may change behind the question.
    var asked by rememberSaveable { mutableStateOf<String?>(null) }
    if (albums.isEmpty()) return Text(stringResource(R.string.family_no_album))
    var text by rememberSaveable { mutableStateOf("") }
    var shown by rememberSaveable { mutableIntStateOf(ALBUMS) }
    // The one made for that comes first, the others stay in their order.
    val found =
        remember(albums, text) {
            albums.filter { it.name.isFoundWith(text) }.sortedByDescending { it.name.isForFigures() }
        }
    Block {
        SectionTitle(R.string.family_albums)
        if (albums.size > AT_A_GLANCE) {
            SearchField(text) {
                text = it
                shown = ALBUMS
            }
        }
        if (found.isEmpty()) Text(stringResource(R.string.selection_not_found))
        found.take(shown).forEachIndexed { index, album ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { asked = album.id }
                    .heightIn(min = 60.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(album.name, fontWeight = FontWeight.SemiBold)
                    if (index == 0 && album.name.isForFigures()) {
                        Text(
                            stringResource(R.string.family_suggested),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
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
        MoreAlbums(found.size - shown) { shown += ALBUMS }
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

/** People on the home screen. */
private const val ON_HOME = 3

/** Fewer albums than that are found without writing. */
private const val AT_A_GLANCE = 5
