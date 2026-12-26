package co.milcent.immichtri

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/** What is in the library, what was done since the beginning, and one button. */
@Composable
internal fun HomeScreen(
    state: UiState,
    onStart: () -> Unit,
    onResults: () -> Unit,
    onOptions: () -> Unit,
) = Page {
    if (state.userName.isBlank()) {
        Title(
            R.string.home_hello,
        )
    } else {
        Title(stringResource(R.string.home_name, state.userName))
    }
    state.library?.let {
        Column {
            Text(
                pluralStringResource(R.plurals.home_photos, it.images, it.images),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                pluralStringResource(R.plurals.home_videos, it.videos, it.videos),
                style = MaterialTheme.typography.titleLarge,
            )
        }
    }
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.primary.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            pluralStringResource(R.plurals.home_sorted, state.sorted, state.sorted),
            color = colors.primary,
            style = MaterialTheme.typography.headlineMedium,
        )
        if (state.spare > 0) Text(pluralStringResource(R.plurals.home_spare, state.spare, state.spare))
        val goal = nextGoal(state.sorted)
        LinearProgressIndicator({ state.sorted.toFloat() / goal }, Modifier.fillMaxWidth())
        Text(pluralStringResource(R.plurals.home_goal, goal - state.sorted, goal - state.sorted, goal))
    }
    BigButton(if (state.answered == 0) R.string.home_start else R.string.home_go_on, onClick = onStart)
    Text(stringResource(R.string.trial_note), style = MaterialTheme.typography.bodyMedium)
    Column {
        TextButton(onResults) { Text(stringResource(R.string.results)) }
        TextButton(onOptions) { Text(stringResource(R.string.options)) }
    }
}

/** 50, 100, 250, 500, 1000, 2500, and so on: near at first, always one ahead. */
internal fun nextGoal(sorted: Int): Int {
    var goal = 50
    var step = 0
    while (goal <= sorted) {
        goal = if (step % 3 == 1) goal / 2 * 5 else goal * 2
        step++
    }
    return goal
}
