package co.milcent.florilege

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import co.milcent.florilege.immich.Album
import co.milcent.florilege.immich.Selection
import java.text.Normalizer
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
    var showYears by rememberSaveable { mutableStateOf(false) }
    NewPlace(showYears)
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
            val years = state.years.orEmpty()
            val near = listOf(state.today.year, state.today.year - 1)

            @Composable
            fun year(year: Int) {
                val period = Selection.of(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31))
                val name = stringResource(R.string.selection_year, year.toString())
                Line(name, years[year]?.let { photoCount(it, state) }, state.selection == period) { choose(period) }
            }
            summer(state.today).let { (name, period) ->
                Line(name, null, state.selection == period) { choose(period) }
            }
            // An empty one leads nowhere; as long as nobody has counted, both are offered.
            near.filter { state.years == null || it in years }.forEach { year(it) }
            val others = (years.keys - near.toSet()).filter { it <= state.today.year }.sortedDescending()
            if (showYears) {
                others.forEach { year(it) }
            } else if (others.isNotEmpty()) {
                SecondButton(R.string.selection_more_years) { showYears = true }
            }
            SecondButton(R.string.selection_other) { showDates = true }
        }
        Block {
            SectionTitle(if (state.isLocal) R.string.selection_folders else R.string.selection_albums)
            val albums = state.albums
            when {
                albums == null && state.albumsLost -> {
                    Text(
                        stringResource(if (state.isLocal) R.string.selection_folders_lost else R.string.selection_lost),
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    SecondButton(R.string.retry, actions.showAlbums)
                }

                albums == null -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }

                albums.isEmpty() -> {
                    if (state.albumsDone == 0) Text(stringResource(R.string.selection_no_album))
                }

                else -> {
                    Albums(albums, state.selection?.album?.id, actions.picture) { choose(Selection(it)) }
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

/** With the pictures that tell them apart; a few at first, for they are loaded all at once. */
@Composable
private fun Albums(
    albums: List<Album>,
    chosen: String?,
    picture: suspend (String, Boolean) -> Bitmap?,
    onChoose: (Album) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var shown by rememberSaveable { mutableIntStateOf(ALBUMS) }
    val found = remember(albums, text) { albums.filter { it.name.isFoundWith(text) } }
    if (albums.size > ALBUMS) {
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                shown = ALBUMS
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.selection_search)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )
    }
    if (found.isEmpty()) Text(stringResource(R.string.selection_not_found))
    found.take(shown).forEach { album ->
        key(album.id) {
            val count = pluralStringResource(R.plurals.selection_count, album.assetCount, album.assetCount)
            Line(album.name, count, chosen == album.id, album.cover, picture) { onChoose(album) }
        }
    }
    val left = found.size - shown
    if (left > 0) {
        val more = minOf(left, ALBUMS)
        OutlinedButton({ shown += ALBUMS }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(pluralStringResource(R.plurals.selection_more, more, more))
        }
    }
}

/** Word by word, and without the accents, which are long to type: "mamie noel" finds "Noël chez Mamie". */
internal fun String.isFoundWith(text: String): Boolean {
    val name = plain()
    return text.plain().split(' ').all { it in name }
}

private fun String.plain() = Normalizer.normalize(lowercase(), Normalizer.Form.NFD).replace(ACCENTS, "").trim()

private val ACCENTS = Regex("\\p{Mn}+")

@Composable
private fun photoCount(
    count: Int,
    state: UiState,
): String {
    // Immich counts both together.
    val hasVideos = (state.library?.videos ?: 0) > 0
    return pluralStringResource(
        if (hasVideos) R.plurals.selection_count_all else R.plurals.selection_count,
        count,
        count,
    )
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
        Ending({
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
            if (isSorted) Text(stringResource(R.string.selection_last_undo), fontWeight = FontWeight.SemiBold)
        }) {
            if (isSorted) SmallButton(R.drawable.ic_undo, R.string.vote_back, Modifier.fillMaxWidth(), actions.goBack)
            BigButton(R.string.finished_all) { actions.select(null) }
        }
        // After an OK, there were some already.
        if (!isSorted) Confetti(seed = 0, isLarge = false, state.season)
    }
}

/** What people look for first. */
@Composable
private fun summer(today: LocalDate): Pair<String, Selection> {
    val year = if (today.monthValue >= 6) today.year else today.year - 1
    return stringResource(R.string.selection_summer, year.toString()) to
        Selection.of(LocalDate.of(year, 6, 1), LocalDate.of(year, 8, 31))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DatesScreen(
    today: LocalDate,
    onChoose: (Selection) -> Unit,
    onLeave: () -> Unit,
) {
    BackHandler(onBack = onLeave)
    NewPlace()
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
    cover: String? = null,
    picture: (suspend (String, Boolean) -> Bitmap?)? = null,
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
        // As in the options: something to choose.
        RadioButton(isChosen, onClick = null)
        if (picture != null) {
            val place =
                Modifier
                    .padding(vertical = 4.dp)
                    .size(56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            Box(place) { cover?.let { Cover(it, picture) } }
        }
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
    }
}

/** Says nothing when it is missing: there is no room, and the name is enough. */
@Composable
private fun Cover(
    id: String,
    picture: suspend (String, Boolean) -> Bitmap?,
) {
    val bitmap by produceState<Bitmap?>(null, id) { value = picture(id, false) }
    val image = bitmap?.let { remember(it) { it.asImageBitmap() } } ?: return
    Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
}

/** What is being sorted, said on its own. */
@Composable
internal fun partName(
    selection: Selection,
    isLocal: Boolean,
): String {
    val name = selectionName(selection)
    if (selection.album == null) return name
    return stringResource(if (isLocal) R.string.selection_folder else R.string.selection_album, name)
}

/** Albums shown at once. */
private const val ALBUMS = 15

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
                firstOfMonth(format.format(LocalDate.parse(from))),
                firstOfMonth(format.format(LocalDate.parse(to))),
            )
        }

        else -> {
            stringResource(R.string.selection_all)
        }
    }
}

private const val FIRST_YEAR = 1900
