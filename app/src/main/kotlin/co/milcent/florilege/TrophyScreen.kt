package co.milcent.florilege

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** On the home screen: the ones within reach, all of them behind a touch. */
@Composable
internal fun NextTrophies(
    state: UiState,
    onOpen: () -> Unit,
) = Column(
    Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(28.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        .clickable(role = Role.Button, onClick = onOpen)
        .padding(20.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.trophies, state.trophies.size, Trophy.entries.size),
            Modifier.weight(1f),
            fontWeight = FontWeight.SemiBold,
        )
        Icon(painterResource(R.drawable.ic_next), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    state.nextTrophies.forEach { TrophyRow(it, isWon = false, state.towards[it] ?: 0f) }
}

@Composable
internal fun TrophiesScreen(
    state: UiState,
    onFamily: () -> Unit,
    onLeave: () -> Unit,
) {
    BackHandler(onBack = onLeave)
    Page {
        Header(R.string.trophies_title, R.string.home, onLeave)
        Text(stringResource(R.string.trophies, state.trophies.size, Trophy.entries.size))
        // Without Immich, there is nobody else.
        if (!state.isLocal) {
            HomeRow(
                stringResource(R.string.family_title),
                stringResource(R.string.family_row),
                onFamily,
            )
        }
        val (won, left) = Trophy.entries.partition { it in state.trophies }
        // The latest one first.
        listOf(won.asReversed(), left.sortedByDescending { state.towards[it] ?: 0f })
            .filter { it.isNotEmpty() }
            .forEach { trophies ->
                Block {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        trophies.forEach { TrophyRow(it, it in state.trophies, state.towards[it] ?: 0f) }
                    }
                }
            }
    }
}

@Composable
private fun TrophyRow(
    trophy: Trophy,
    isWon: Boolean,
    progress: Float,
) {
    val colors = MaterialTheme.colorScheme
    val title = stringResource(trophy.title)
    // Not 100 % for what is nearly there.
    val percent = stringResource(R.string.percent, (progress * 100).toInt())
    val state = if (isWon) stringResource(R.string.trophy_won) else percent
    Row(
        Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "$title, $state" },
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(44.dp)
                .background(if (isWon) colors.primaryContainer else colors.surfaceContainerHighest, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            // The picture is a surprise.
            Text(if (isWon) trophy.picture else "?", fontSize = 20.sp, color = colors.onSurfaceVariant)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title)
            if (!isWon) LinearProgressIndicator({ progress }, Modifier.fillMaxWidth())
        }
    }
}
