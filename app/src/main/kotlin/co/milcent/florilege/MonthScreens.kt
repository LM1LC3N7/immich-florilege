package co.milcent.florilege

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import java.time.YearMonth
import java.time.format.TextStyle

/** Its name in the figures that are kept. */
internal val YearMonth.key: String get() = "$year-${(month.ordinal + 1).toString().padStart(2, '0')}"

/** The months not gone through yet. */
internal val UiState.monthsLeft: List<YearMonth> get() = months.orEmpty().filter { it.key !in monthsDone }

/**
 * Beyond the look-alikes: one month at a time, where everything stays unless it is touched. The months already gone through are
 * marked, as in an album of stickers.
 */
@Composable
internal fun MonthsScreen(
    state: UiState,
    actions: Actions,
    onLeave: () -> Unit,
) {
    BackHandler(onBack = onLeave)
    LaunchedEffect(Unit) { actions.showMonths() }
    Page {
        Header(R.string.months_title, R.string.home, onLeave)
        if (!state.trash) return@Page NeedsTrash(state, actions)
        Text(stringResource(R.string.months_text))
        val months = state.months
        when {
            months == null && state.monthsLost -> {
                Trouble(R.string.lost_title)
                SecondButton(R.string.retry, actions.showMonths)
            }

            months == null -> {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }

            months.isEmpty() -> {
                Text(stringResource(R.string.months_none))
            }

            else -> {
                Months(state, months, actions.tidyMonth)
            }
        }
    }
}

@Composable
private fun Months(
    state: UiState,
    months: List<YearMonth>,
    onOpen: (YearMonth) -> Unit,
) {
    val left = state.monthsLeft
    val done = months.size - left.size
    Block {
        Text(pluralStringResource(R.plurals.months_done, done, done, months.size))
        LinearProgressIndicator({ done / months.size.toFloat() }, Modifier.fillMaxWidth())
    }
    if (left.isNotEmpty()) BigButton(R.string.months_any) { onOpen(left.random()) }
    months.groupBy { it.year }.forEach { (year, ofYear) ->
        Block {
            Text("$year", style = MaterialTheme.typography.titleMedium)
            ofYear.sorted().chunked(ACROSS).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { month ->
                        MonthTile(month, month.key in state.monthsDone, Modifier.weight(1f)) { onOpen(month) }
                    }
                    repeat(ACROSS - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun MonthTile(
    month: YearMonth,
    isDone: Boolean,
    modifier: Modifier,
    onOpen: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val name = monthName(month)
    val state = stringResource(if (isDone) R.string.months_is_done else R.string.months_is_left)
    val locale = LocalConfiguration.current.locales[0]
    Row(
        modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (isDone) colors.primaryContainer else colors.surfaceContainerHighest)
            .clickable(role = Role.Button, onClick = onOpen)
            .semantics(mergeDescendants = true) {
                contentDescription = name
                stateDescription = state
            }.padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isDone) Tick(16.dp)
        Text(
            month.month.getDisplayName(TextStyle.SHORT_STANDALONE, locale),
            color = if (isDone) colors.onPrimaryContainer else colors.onSurface,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
    }
}

/** "Juin 2019". */
@Composable
internal fun monthName(month: YearMonth): String {
    val locale = LocalConfiguration.current.locales[0]
    val name = month.month.getDisplayName(TextStyle.FULL_STANDALONE, locale)
    return name.replaceFirstChar { it.titlecase(locale) } + " ${month.year}"
}

/** Three hold on the narrowest phone with the largest text. */
private const val ACROSS = 3
