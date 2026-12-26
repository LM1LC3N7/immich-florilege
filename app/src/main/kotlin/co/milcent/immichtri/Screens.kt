package co.milcent.immichtri

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import co.milcent.immichtri.engine.Advice
import co.milcent.immichtri.engine.Confidence
import co.milcent.immichtri.engine.Score
import co.milcent.immichtri.immich.ConnectionProblem
import co.milcent.immichtri.immich.Order

class Actions(
    val signIn: (address: String, email: String, password: String) -> Unit,
    val answer: (kept: Set<String>, adviceSeen: Boolean) -> Unit,
    val goBack: () -> Unit,
    val retry: () -> Unit,
    val signOut: () -> Unit,
    val share: () -> Unit,
    val setAlwaysExplain: (Boolean) -> Unit,
    val setSeriesSize: (Int) -> Unit,
    val setOrder: (Order) -> Unit,
    val nextSeries: () -> Unit,
    /** Closes the app. */
    val leave: () -> Unit,
    val picture: suspend (id: String, large: Boolean) -> Bitmap?,
) {
    /** Loads the tiles in the cache behind [picture]. */
    suspend fun prepare(scene: Advice) {
        for (photo in scene.photos) if (picture(photo.id, false) == null) return
    }
}

@Composable
fun TriApp(
    state: UiState,
    actions: Actions,
) {
    var showResults by rememberSaveable { mutableStateOf(false) }
    var showOptions by rememberSaveable { mutableStateOf(false) }
    // The photos of the next scene are ready before it shows up.
    val next = state.waiting.getOrNull(1)
    LaunchedEffect(next) { next?.let { actions.prepare(it) } }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when {
            !state.signedIn -> {
                LoginScreen(state, actions)
            }

            showOptions -> {
                val leave = { showOptions = false }
                BackHandler(onBack = leave)
                OptionsScreen(state, actions, leave)
            }

            showResults -> {
                val leave = { showResults = false }
                BackHandler(onBack = leave)
                ResultsScreen(state, actions, leave)
            }

            state.seriesDone >= state.seriesSize && !(state.finished && state.waiting.isEmpty()) -> {
                SeriesDoneScreen(state, actions) { showResults = true }
            }

            state.waiting.isNotEmpty() -> {
                VoteScreen(state.waiting.first(), state, actions, { showResults = true }) { showOptions = true }
            }

            state.connectionLost -> {
                Page {
                    Title(R.string.lost_title)
                    Text(stringResource(R.string.lost_text))
                    BigButton(R.string.retry, onClick = actions.retry)
                }
            }

            state.finished -> {
                Page {
                    Title(R.string.finished_title)
                    Text(stringResource(R.string.finished_text))
                    BigButton(R.string.results) { showResults = true }
                }
            }

            else -> {
                WaitScreen(first = state.answered == 0)
            }
        }
    }
}

@Composable
internal fun Page(content: @Composable ColumnScope.() -> Unit) =
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        content = content,
    )

@Composable
internal fun Title(text: Int) =
    Text(
        stringResource(text),
        Modifier.semantics { heading() },
        style = MaterialTheme.typography.headlineMedium,
    )

@Composable
internal fun BigButton(
    text: Int,
    enabled: Boolean = true,
    onClick: () -> Unit,
) = Button(onClick, Modifier.fillMaxWidth().heightIn(min = 64.dp), enabled = enabled) { Text(stringResource(text)) }

@Composable
internal fun SecondButton(
    text: Int,
    onClick: () -> Unit,
) = OutlinedButton(onClick, Modifier.fillMaxWidth().heightIn(min = 60.dp)) { Text(stringResource(text)) }

@Composable
private fun LoginScreen(
    state: UiState,
    actions: Actions,
) {
    var address by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    // Not saveable: a password does not belong in the saved state of the system.
    val password = remember { TextFieldState() }
    var visible by remember { mutableStateOf(false) }
    val ready = address.isNotBlank() && email.isNotBlank() && password.text.isNotEmpty() && !state.signingIn
    val submit = { if (ready) actions.signIn(address, email, password.text.toString()) }
    Page {
        Title(R.string.login_title)
        Text(stringResource(R.string.login_text))
        OutlinedTextField(
            value = address,
            onValueChange = { address = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.login_address)) },
            placeholder = { Text(stringResource(R.string.login_address_hint)) },
            singleLine = true,
            keyboardOptions =
                KeyboardOptions(
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Next,
                ),
        )
        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            modifier =
                Modifier.fillMaxWidth().semantics {
                    contentType = ContentType.Username + ContentType.EmailAddress
                },
            label = { Text(stringResource(R.string.login_email)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        )
        OutlinedSecureTextField(
            state = password,
            modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Password },
            label = { Text(stringResource(R.string.login_password)) },
            trailingIcon = {
                TextButton({ visible = !visible }) {
                    Text(stringResource(if (visible) R.string.login_hide else R.string.login_show))
                }
            },
            textObfuscationMode =
                if (visible) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
            onKeyboardAction = { submit() },
        )
        state.problem?.let {
            Text(
                stringResource(it.message()),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.error,
            )
        }
        BigButton(if (state.signingIn) R.string.login_wait else R.string.login_button, ready) { submit() }
        Text(stringResource(R.string.login_privacy), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.trial_note), style = MaterialTheme.typography.bodyMedium)
    }
}

private fun ConnectionProblem.message() =
    when (this) {
        ConnectionProblem.BAD_ADDRESS -> R.string.problem_address
        ConnectionProblem.NOT_FOUND -> R.string.problem_not_found
        ConnectionProblem.TOO_OLD -> R.string.problem_too_old
        ConnectionProblem.WRONG_PASSWORD -> R.string.problem_password
        ConnectionProblem.PASSWORD_LOGIN_OFF -> R.string.problem_password_off
        ConnectionProblem.REFUSED -> R.string.problem_refused
    }

@Composable
private fun WaitScreen(first: Boolean) =
    Page {
        Title(if (first) R.string.wait_title else R.string.wait_next_title)
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(stringResource(R.string.wait_text))
        Text(stringResource(R.string.trial_note), style = MaterialTheme.typography.bodyMedium)
    }

@Composable
private fun SeriesDoneScreen(
    state: UiState,
    actions: Actions,
    onResults: () -> Unit,
) = Page {
    Title(R.string.series_title)
    Text(pluralStringResource(R.plurals.series_text, state.seriesDone, state.seriesDone))
    BigButton(R.string.series_next, onClick = actions.nextSeries)
    SecondButton(R.string.series_stop, actions.leave)
    if (state.canGoBack) TextButton(actions.goBack) { Text(stringResource(R.string.vote_back)) }
    TextButton(onResults) { Text(stringResource(R.string.results)) }
}

@Composable
private fun ResultsScreen(
    state: UiState,
    actions: Actions,
    onLeave: () -> Unit,
) {
    Page {
        Title(R.string.results_title)
        Text(
            when {
                state.answered == 0 -> stringResource(R.string.results_none)
                state.answered >= TriViewModel.GOAL -> stringResource(R.string.goal_text)
                else -> pluralStringResource(R.plurals.results_count, state.answered, state.answered, TriViewModel.GOAL)
            },
        )
        ScoreBlock(R.string.results_sure, state.scores[Confidence.SURE])
        ScoreBlock(R.string.results_likely, state.scores[Confidence.LIKELY])
        ScoreBlock(R.string.results_unsure, state.scores[Confidence.UNSURE])
        if (state.guided > 0) Text(stringResource(R.string.results_guided, state.guided))
        BigButton(R.string.results_continue, onClick = onLeave)
        if (state.answered > 0) {
            SecondButton(R.string.results_share, actions.share)
            Text(stringResource(R.string.results_share_note), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun OptionsScreen(
    state: UiState,
    actions: Actions,
    onLeave: () -> Unit,
) {
    var confirm by remember { mutableStateOf(false) }
    Page {
        Title(R.string.options)
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .toggleable(state.alwaysExplain, role = Role.Switch, onValueChange = actions.setAlwaysExplain),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.options_explain), Modifier.weight(1f))
            Switch(state.alwaysExplain, onCheckedChange = null)
        }
        Text(stringResource(R.string.options_explain_note), style = MaterialTheme.typography.bodyMedium)
        Column(Modifier.selectableGroup()) {
            Text(stringResource(R.string.options_order))
            Choice(R.string.options_recent, state.order == Order.RECENT) { actions.setOrder(Order.RECENT) }
            Choice(R.string.options_surprise, state.order == Order.SURPRISE) { actions.setOrder(Order.SURPRISE) }
        }
        Column(Modifier.selectableGroup()) {
            Text(stringResource(R.string.options_series))
            TriViewModel.SERIES_SIZES.forEach { size ->
                Choice(pluralStringResource(R.plurals.options_series_size, size, size), size == state.seriesSize) {
                    actions.setSeriesSize(size)
                }
            }
        }
        BigButton(R.string.results_continue, onClick = onLeave)
        SecondButton(R.string.sign_out) { confirm = true }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            confirmButton = {
                TextButton({
                    confirm = false
                    onLeave()
                    actions.signOut()
                }) { Text(stringResource(R.string.sign_out)) }
            },
            dismissButton = { TextButton({ confirm = false }) { Text(stringResource(R.string.cancel)) } },
            text = { Text(stringResource(R.string.sign_out_text), style = MaterialTheme.typography.bodyLarge) },
        )
    }
}

@Composable
private fun Choice(
    text: Int,
    selected: Boolean,
    onSelect: () -> Unit,
) = Choice(stringResource(text), selected, onSelect)

@Composable
private fun Choice(
    text: String,
    selected: Boolean,
    onSelect: () -> Unit,
) = Row(
    Modifier
        .fillMaxWidth()
        .heightIn(min = 56.dp)
        .selectable(selected, role = Role.RadioButton, onClick = onSelect),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    RadioButton(selected, onClick = null)
    Text(text)
}

@Composable
private fun ScoreBlock(
    title: Int,
    score: Score?,
) {
    if (score == null || score.answers == 0) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(title),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
        )
        if (score.advisedRemovals > 0) {
            Text(stringResource(R.string.results_safe, score.safe, score.answers))
            Text(stringResource(R.string.results_lost, score.lostPhotos, score.advisedRemovals))
        }
        Text(stringResource(R.string.results_best, score.sameBest, score.answers))
    }
}
