package co.milcent.florilege

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import co.milcent.florilege.immich.Selection
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Chosen with one touch, which also starts the sorting. */
@Composable
internal fun SelectionScreen(
    state: UiState,
    actions: Actions,
    onChosen: () -> Unit,
    onLeave: () -> Unit,
) {
    var showDates by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { actions.showAlbums() }

    fun choose(selection: Selection?) {
        actions.select(selection)
        onChosen()
    }
    if (showDates) return DatesScreen(state.today, ::choose) { showDates = false }
    BackHandler(onBack = onLeave)
    Page {
        Header(R.string.selection_title, R.string.home, onLeave)
        Text(stringResource(R.string.selection_text))
        Block {
            Line(stringResource(R.string.selection_all), null, state.selection == null) { choose(null) }
        }
        Block {
            SectionTitle(R.string.selection_period)
            periods(state.today).forEach { (name, period) ->
                Line(name, null, state.selection == period) { choose(period) }
            }
            SecondButton(R.string.selection_other) { showDates = true }
        }
        Block {
            SectionTitle(if (state.isLocal) R.string.selection_folders else R.string.selection_albums)
            val albums = state.albums
            when {
                albums == null && state.albumsLost -> {
                    SecondButton(R.string.retry, actions.showAlbums)
                }

                albums == null -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }

                albums.isEmpty() -> {
                    if (state.albumsDone == 0) Text(stringResource(R.string.selection_no_album))
                }

                else -> {
                    albums.forEach { album ->
                        val count = pluralStringResource(R.plurals.selection_count, album.assetCount, album.assetCount)
                        Line(album.name, count, state.selection?.album?.id == album.id) { choose(Selection(album)) }
                    }
                }
            }
            if (state.albumsDone > 0) {
                Text(
                    pluralStringResource(R.plurals.selection_done, state.albumsDone, state.albumsDone),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** Nothing (more) to sort in there: said once, then back to the whole library, whichever way this is left. */
@Composable
internal fun SelectionEnd(
    state: UiState,
    selection: Selection,
    actions: Actions,
    onHome: () -> Unit,
) {
    val leave = {
        actions.select(null)
        onHome()
    }
    BackHandler(onBack = leave)
    // Something can be undone: it was sorted just now.
    val isSorted = state.canGoBack
    Box(Modifier.fillMaxSize()) {
        Page {
            BackButton(R.string.home, leave)
            Tick(88.dp)
            News(if (isSorted) R.string.selection_sorted else R.string.selection_nothing)
            Text(selectionName(selection), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(if (isSorted) R.string.finished_text else R.string.selection_nothing_text))
            if (selection.album !=
                null
            ) {
                Text(
                    stringResource(
                        if (state.isLocal) R.string.selection_folder_leaves else R.string.selection_album_leaves,
                    ),
                )
            }
            BigButton(R.string.finished_all) { actions.select(null) }
            if (isSorted) SmallButton(R.drawable.ic_undo, R.string.vote_back, onClick = actions.goBack)
        }
        // After an OK, there were some already.
        if (!isSorted) Confetti(seed = 0, isLarge = false)
    }
}

/** What people look for first: the last summer, and the years around it. */
@Composable
private fun periods(today: LocalDate): List<Pair<String, Selection>> {
    val summer = if (today.monthValue >= 6) today.year else today.year - 1
    return listOf(
        stringResource(R.string.selection_summer, summer.toString()) to
            Selection.of(LocalDate.of(summer, 6, 1), LocalDate.of(summer, 8, 31)),
    ) +
        listOf(today.year, today.year - 1).map {
            stringResource(R.string.selection_year, it.toString()) to
                Selection.of(LocalDate.of(it, 1, 1), LocalDate.of(it, 12, 31))
        }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DatesScreen(
    today: LocalDate,
    onChoose: (Selection) -> Unit,
    onLeave: () -> Unit,
) {
    BackHandler(onBack = onLeave)
    val dates = rememberDateRangePickerState(yearRange = FIRST_YEAR..today.year)
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(16.dp)
            .centered(),
    ) {
        Header(R.string.selection_other, R.string.back, onLeave)
        DateRangePicker(dates, Modifier.weight(1f), title = null)
        val from = dates.selectedStartDateMillis
        // One touch is a day of its own.
        val to = dates.selectedEndDateMillis ?: from
        if (from != null && to != null) {
            BigButton(R.string.selection_ok) { onChoose(Selection.of(day(from), day(to))) }
        }
    }
}

private fun day(millis: Long) = LocalDate.ofEpochDay(Math.floorDiv(millis, 24 * 3_600_000L))

@Composable
private fun Line(
    name: String,
    detail: String?,
    isChosen: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .selectable(isChosen, role = Role.RadioButton, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name)
            detail?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (isChosen) Tick(24.dp)
    }
}

@Composable
internal fun selectionName(selection: Selection?): String {
    val album = selection?.album
    val from = selection?.from
    val to = selection?.to
    return when {
        album != null -> {
            album.name
        }

        from != null && to != null -> {
            val format =
                DateTimeFormatter
                    .ofLocalizedDate(FormatStyle.MEDIUM)
                    .withLocale(LocalConfiguration.current.locales[0])
            stringResource(
                R.string.selection_dates,
                format.format(LocalDate.parse(from)),
                format.format(LocalDate.parse(to)),
            )
        }

        else -> {
            stringResource(R.string.selection_all)
        }
    }
}

private const val FIRST_YEAR = 1900
