package co.milcent.florilege

import android.graphics.Bitmap
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.Confidence
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.engine.Score
import co.milcent.florilege.immich.Clutter
import co.milcent.florilege.immich.ConnectionProblem
import co.milcent.florilege.immich.Connector
import co.milcent.florilege.immich.Order
import co.milcent.florilege.immich.Selection
import co.milcent.florilege.immich.Server
import co.milcent.florilege.immich.ServerAddress
import co.milcent.florilege.immich.SharedAlbum
import java.time.YearMonth

class Actions(
    val findServer: (address: String) -> Unit,
    val forgetServer: () -> Unit,
    val signIn: (address: String, email: String, password: String, withTrash: Boolean) -> Unit,
    val signInWithKey: (address: String, apiKey: String, withTrash: Boolean) -> Unit,
    val signInWithSso: (address: String, withTrash: Boolean) -> Unit,
    val accept: (series: List<Advice>) -> Unit,
    val change: (scene: Advice, kept: Set<String>) -> Unit,
    val goBack: () -> Unit,
    val renew: () -> Unit,
    val rewardSeen: () -> Unit,
    val prizeSeen: () -> Unit,
    val retry: () -> Unit,
    val signOut: () -> Unit,
    val share: () -> Unit,
    val askHelp: () -> Unit,
    val reportProblem: () -> Unit,
    val setAlwaysExplain: (Boolean) -> Unit,
    val setVisits: (Boolean) -> Unit,
    val setPrepares: (Boolean) -> Unit,
    val offerCharge: () -> Unit,
    val meet: (Visitor) -> Unit,
    val visitorGone: () -> Unit,
    val forgetMishap: () -> Unit,
    val setSeriesSize: (Int) -> Unit,
    val setOrder: (Order) -> Unit,
    val update: () -> Unit,
    val setCheckUpdates: (Boolean) -> Unit,
    val searchUpdate: () -> Unit,
    val setTrash: (Boolean) -> Unit,
    val forgetTrash: () -> Unit,
    val applyTrial: () -> Unit,
    val tidy: (Clutter) -> Unit,
    val leaveTidy: () -> Unit,
    val keepTidy: (id: String) -> Unit,
    val acceptTidy: (page: List<Photo>) -> Unit,
    val backTidy: () -> Unit,
    val showMonths: () -> Unit,
    val tidyMonth: (YearMonth) -> Unit,
    val films: Films,
    val showRemoved: () -> Unit,
    val recover: (id: String) -> Unit,
    val select: (Selection?) -> Unit,
    val showAlbums: () -> Unit,
    val setPhone: (Boolean) -> Unit,
    /** Says why, asks Android for the photos of the phone, then turns this on. */
    val allowPhone: () -> Unit,
    val managePhone: () -> Unit,
    /** Says why, then asks Android to let the app tell that the first series is ready. */
    val tellReady: () -> Unit,
    /** Why was read: Android may ask. */
    val allow: (Ask) -> Unit,
    val forgetAsk: () -> Unit,
    val usePhone: () -> Unit,
    val linkImmich: () -> Unit,
    val forgetImmich: () -> Unit,
    val followLeftovers: (toTrash: Boolean) -> Unit,
    val askPhone: () -> Unit,
    /** One of the old photos of the home screen is on the whole screen. */
    val seeMemory: (id: String) -> Unit,
    val leaveMemory: () -> Unit,
    val hideMemory: (id: String, isHidden: Boolean) -> Unit,
    val openInImmich: (id: String) -> Unit,
    /** Signs in once more, for the rights that this version needs. */
    val renewKey: () -> Unit,
    val showFamily: () -> Unit,
    val joinFamily: (SharedAlbum) -> Unit,
    val leaveFamily: () -> Unit,
    val stayInFamily: () -> Unit,
    val albumsOf: suspend (id: String) -> List<String>?,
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
) = CompositionLocalProvider(LocalTaps provides remember { Taps() }) {
    Surface(Modifier.fillMaxSize().oneTapAtATime(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.followsBack(), propagateMinConstraints = true) { Screens(state, actions) }
        state.mishap?.let {
            Question(
                { QuestionText(stringResource(it.text)) },
                R.string.mishap_ok,
                actions.forgetMishap,
                hasCancel = false,
                onDismiss = actions.forgetMishap,
            )
        }
    }
}

@Composable
private fun Screens(
    state: UiState,
    actions: Actions,
) {
    // The home screen greets at each start; meanwhile the first scenes get ready.
    var started by rememberSaveable { mutableStateOf(false) }
    var showResults by rememberSaveable { mutableStateOf(false) }
    var showOptions by rememberSaveable { mutableStateOf(false) }
    var shownTidy by rememberSaveable { mutableStateOf<TidyPart?>(null) }
    var showRemoved by rememberSaveable { mutableStateOf(false) }
    var showSelection by rememberSaveable { mutableStateOf(false) }
    var showTrophies by rememberSaveable { mutableStateOf(false) }
    var showFamily by rememberSaveable { mutableStateOf(false) }
    var showHow by rememberSaveable { mutableStateOf(false) }
    var showMeetings by rememberSaveable { mutableStateOf(false) }
    var shownMemory by rememberSaveable { mutableStateOf<String?>(null) }
    val isMemoryShown = state.memories.photos.any { it.id == shownMemory }
    // Found again later, it must not take the place of another screen by itself.
    LaunchedEffect(isMemoryShown) { if (!isMemoryShown) shownMemory = null }
    // From the reward: the main button of the home screen is where the finger was.
    var hasStopped by remember { mutableStateOf(false) }
    val visit = visit(state, actions)
    // The top of the next series is ready before it shows up.
    val next = state.waiting.drop(state.seriesSize).take(3)
    LaunchedEffect(next) { next.forEach { actions.prepare(it) } }
    run {
        when {
            state.asking != null -> {
                BackHandler(onBack = actions.forgetAsk)
                PermissionScreen(state.asking, state, actions)
            }

            // Before the next one: this is the way out of it.
            state.signedIn && state.asksImmich -> {
                BackHandler(onBack = actions.forgetImmich)
                SignInScreens(state, actions)
            }

            // Taken back in the settings of Android: nothing works without it.
            state.isLocal && state.signedIn && !state.phone.canRead -> {
                PermissionScreen(Ask.PHOTOS, state, actions, canRefuse = false)
            }

            !state.signedIn -> {
                SignInScreens(state, actions)
            }

            state.asksTrash -> {
                BackHandler(onBack = actions.forgetTrash)
                SignInScreens(state, actions)
            }

            // Wherever it was won.
            state.challengeWon != null -> {
                PrizeScreen(
                    CHALLENGE,
                    stringResource(R.string.challenge_done),
                    state.challengeWon.achieved(),
                    stringResource(R.string.challenge_next),
                    look = 0,
                    state.season,
                    actions.prizeSeen,
                )
            }

            state.prizes.isNotEmpty() -> {
                val trophy = state.prizes.first()
                key(trophy) {
                    PrizeScreen(
                        trophy.picture,
                        stringResource(R.string.prize_won),
                        stringResource(trophy.title),
                        stringResource(R.string.trophies, state.trophies.size, Trophy.entries.size),
                        look = trophy.ordinal,
                        state.season,
                        actions.prizeSeen,
                    )
                }
            }

            // Above the options, where these two open from.
            showHow -> {
                HowScreen(state) { showHow = false }
            }

            showResults -> {
                val leave = { showResults = false }
                BackHandler(onBack = leave)
                ResultsScreen(state, actions, leave)
            }

            showOptions -> {
                val leave = { showOptions = false }
                BackHandler(onBack = leave)
                OptionsScreen(state, actions, onHow = { showHow = true }, onResults = { showResults = true }, leave)
            }

            shownTidy != null -> {
                TidyScreen(shownTidy ?: TidyPart.CLEANING, state, actions) { shownTidy = null }
            }

            showRemoved -> {
                val undo = {
                    actions.goBack()
                    // To see what came back.
                    showRemoved = false
                    started = true
                }
                RemovedScreen(state, actions, undo) { showRemoved = false }
            }

            showSelection -> {
                SelectionScreen(
                    state,
                    actions,
                    onChosen = {
                        showSelection = false
                        started = true
                    },
                ) { showSelection = false }
            }

            // Above the trophies, where it may open from.
            showFamily -> {
                FamilyScreen(state.family, actions) { showFamily = false }
            }

            showTrophies -> {
                TrophiesScreen(state, actions, onFamily = { showFamily = true }) { showTrophies = false }
            }

            showMeetings -> {
                MeetingsScreen(state) { showMeetings = false }
            }

            // Android may bring this screen back on other photos: then it is the home screen again.
            isMemoryShown -> {
                MemoryViewer(state.memories, shownMemory.orEmpty(), canOpen = !state.isLocal, actions) {
                    shownMemory = null
                    actions.leaveMemory()
                }
            }

            !started -> {
                LaunchedEffect(state.offersCharge) { if (state.offersCharge) actions.offerCharge() }
                HomeScreen(
                    state,
                    actions,
                    visit,
                    hasStopped,
                    onStart = {
                        hasStopped = false
                        started = true
                    },
                    onOptions = { showOptions = true },
                    onTidy = { shownTidy = it },
                    onRemoved = { showRemoved = true },
                    onSelect = { showSelection = true },
                    onHow = { showHow = true },
                    onTrophies = { showTrophies = true },
                    onFamily = { showFamily = true },
                    onMeetings = { showMeetings = true },
                    onMemory = { shownMemory = it },
                )
            }

            state.reward != null -> {
                RewardScreen(
                    state.reward,
                    state.season,
                    visit,
                    actions.picture,
                    state.canGoBack,
                    state.trash,
                    onGoOn = actions.rewardSeen,
                    onUndo = actions.goBack,
                    onHome = {
                        actions.rewardSeen()
                        hasStopped = true
                        started = false
                    },
                )
            }

            state.waiting.isNotEmpty() -> {
                SeriesScreen(state, actions) { started = false }
            }

            state.connectionLost -> {
                BackHandler { started = false }
                Ending({
                    BackButton(R.string.home) { started = false }
                    News(R.string.lost_title)
                    Text(stringResource(R.string.lost_text))
                }) { BigButton(R.string.retry, onClick = actions.retry) }
            }

            state.finished && state.selection != null -> {
                SelectionEnd(state, state.selection, actions) { started = false }
            }

            state.finished -> {
                BackHandler { started = false }
                Ending({
                    BackButton(R.string.home) { started = false }
                    Tick(88.dp)
                    News(R.string.finished_title)
                    Text(stringResource(R.string.finished_text))
                }) {
                    if (state.canGoBack) {
                        SmallButton(R.drawable.ic_undo, R.string.vote_back, Modifier.fillMaxWidth(), actions.goBack)
                    }
                    BigButton(R.string.finished_renew, onClick = actions.renew)
                }
            }

            else -> {
                BackHandler { started = false }
                WaitScreen(state, visit, actions.tellReady) { started = false }
            }
        }
    }
}

@Composable
internal fun Page(content: @Composable ColumnScope.() -> Unit) {
    NewPlace()
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
            .centered(),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        content = content,
    )
}

internal fun Modifier.centered() = wrapContentWidth().widthIn(max = WIDEST).fillMaxWidth()

/** Side by side, or one above the other when the text is large. */
@Composable
internal fun Pair(
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit,
) {
    if (LocalDensity.current.fontScale > LARGE) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            first(Modifier.fillMaxWidth())
            second(Modifier.fillMaxWidth())
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            first(Modifier.weight(1f))
            second(Modifier.weight(1f))
        }
    }
}

/** From this size of text, two buttons no longer fit side by side. */
internal const val LARGE = 1.25f

internal fun toggleFeedback(on: Boolean) = if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff

@Composable
internal fun Title(text: Int) = Title(stringResource(text))

/** The title of a screen one can leave, with the way back where every phone puts it. */
@Composable
internal fun Header(
    text: Int,
    back: Int,
    onBack: () -> Unit,
) = Header(stringResource(text), back, onBack)

@Composable
internal fun Header(
    text: String,
    back: Int,
    onBack: () -> Unit,
) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
    BackButton(back, onBack)
    Title(text)
}

/** Alone where the title is news, or a welcome. An arrow of its own: the one without a stem goes to the photo before. */
@Composable
internal fun BackButton(
    name: Int,
    onBack: () -> Unit,
) = FilledTonalIconButton(onBack, Modifier.size(48.dp)) {
    Icon(painterResource(R.drawable.ic_back), stringResource(name))
}

/** For what comes by itself: a screen reader says it at once. */
@Composable
internal fun News(text: Int) = News(stringResource(text))

@Composable
internal fun News(
    text: String,
    align: TextAlign? = null,
) = Text(
    text,
    Modifier.semantics {
        heading()
        liveRegion = LiveRegionMode.Polite
    },
    textAlign = align,
    style = MaterialTheme.typography.headlineMedium,
)

@Composable
internal fun Title(text: String) =
    Text(
        text,
        Modifier.semantics { heading() },
        style = MaterialTheme.typography.headlineMedium,
    )

@Composable
internal fun BigButton(
    text: Int,
    enabled: Boolean = true,
    onClick: () -> Unit,
) = BigButton(stringResource(text), enabled, onClick)

@Composable
internal fun BigButton(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) = Button(
    onClick,
    Modifier.fillMaxWidth().heightIn(min = 56.dp),
    enabled = enabled,
    // The usual disabled button is too pale to be read.
    colors =
        ButtonDefaults.buttonColors(
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
) { Text(text) }

@Composable
internal fun SecondButton(
    text: Int,
    onClick: () -> Unit,
) = OutlinedButton(onClick, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(text)) }

/** For what is not the next step: smaller and paler, but clearly a button. */
@Composable
internal fun SmallButton(
    icon: Int?,
    text: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) = SmallButton(icon, stringResource(text), modifier, onClick)

@Composable
internal fun SmallButton(
    icon: Int?,
    name: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) = FilledTonalButton(
    onClick,
    modifier.heightIn(min = 48.dp),
    contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
) {
    if (icon != null) {
        Icon(painterResource(icon), null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
    }
    val style = LocalTextStyle.current
    // A word cut in two is harder to read than a slightly smaller one; several words may take two lines.
    val isWord = ' ' !in name
    Text(
        name,
        // The size set in Android already makes it larger.
        autoSize = TextAutoSize.StepBased(12.sp / LocalDensity.current.fontScale.coerceAtLeast(1f), style.fontSize),
        maxLines = if (isWord) 1 else 2,
        softWrap = !isWord,
    )
}

/** The address of Immich, then the login that it accepts. */
@Composable
private fun SignInScreens(
    state: UiState,
    actions: Actions,
) {
    val server = state.server
    if (server == null) {
        AddressScreen(state, actions)
    } else {
        // Those of the trash and of the move to Immich are left at once.
        if (!state.signedIn) BackHandler(onBack = actions.forgetServer)
        LoginScreen(state, server, actions)
    }
}

/** Why the person is here: at the first start, or to go on from the options. */
@Composable
private fun SignInHeader(
    state: UiState,
    actions: Actions,
    onBack: (() -> Unit)?,
) {
    if (state.asksTrash) {
        Header(if (state.renewsKey) R.string.renew_title else R.string.trash_title, R.string.back, actions.forgetTrash)
    } else if (state.asksImmich) {
        Header(R.string.link_title, R.string.back, actions.forgetImmich)
        Text(stringResource(R.string.link_text))
    } else {
        onBack?.let { BackButton(R.string.back, it) }
        Welcome()
    }
    // Why this screen is back: before anything is typed.
    state.problem?.takeIf { it in EXPIRED }?.let { Trouble(it.message()) }
}

/** One question at a time: most people have Immich, the others have a way out below. */
@Composable
private fun AddressScreen(
    state: UiState,
    actions: Actions,
) {
    var address by rememberSaveable { mutableStateOf(state.address.orEmpty()) }
    var hasTried by rememberSaveable { mutableStateOf(false) }
    NewPlace(hasTried)
    val place = remember { FocusRequester() }
    val lacks = hasTried && address.isBlank()
    val submit: () -> Unit = {
        if (address.isBlank()) {
            hasTried = true
            place.requestFocus()
        } else if (!state.signingIn) {
            actions.findServer(address)
        }
    }
    var warn by rememberSaveable { mutableStateOf(false) }
    if (warn) {
        NoFaces(onAgree = {
            warn = false
            actions.usePhone()
        }) { warn = false }
    }
    Page {
        SignInHeader(state, actions, onBack = null)
        if (!state.signedIn) Text(stringResource(R.string.login_goal))
        // Here too: an update may be what repairs the login.
        state.update?.let { UpdateBlock(it.step, actions.update) }
        Text(stringResource(R.string.where_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.where_text))
        OutlinedTextField(
            value = address,
            onValueChange = { address = it },
            modifier = Modifier.fillMaxWidth().focusRequester(place),
            label = { Text(stringResource(R.string.login_address)) },
            placeholder = { Text(stringResource(R.string.login_address_hint)) },
            isError = lacks || state.problem in ADDRESS_PROBLEMS,
            supportingText = if (lacks) told(R.string.login_no_address) else trouble(state, ADDRESS_PROBLEMS),
            colors = fieldColors(),
            singleLine = true,
            keyboardOptions =
                KeyboardOptions(
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Go,
                ),
            keyboardActions = KeyboardActions(onGo = { submit() }),
        )
        OtherProblem(state, ADDRESS_PROBLEMS)
        BigButton(if (state.signingIn) R.string.where_wait else R.string.phone_go, !state.signingIn) { submit() }
        if (!state.signedIn) {
            TextButton({ warn = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.where_none))
            }
        }
    }
}

/** What the phone alone does, and does not: finding faces is the work of Immich. Said before starting. */
@Composable
private fun NoFaces(
    onAgree: () -> Unit,
    onCancel: () -> Unit,
) = Question(
    {
        Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
            for (text in listOf(R.string.where_phone_text, R.string.no_faces_text, R.string.where_later)) {
                QuestionText(stringResource(text))
            }
        }
    },
    R.string.no_faces_agree,
    onAgree,
    R.string.no_faces_title,
    onDismiss = onCancel,
)

@Composable
private fun LoginScreen(
    state: UiState,
    server: Server,
    actions: Actions,
) {
    var email by rememberSaveable { mutableStateOf("") }
    // Not saveable: a password does not belong in the saved state of the system.
    val password = remember { TextFieldState() }
    val ways =
        Way.entries.filter {
            when (it) {
                Way.PASSWORD -> server.takesPassword
                Way.SSO -> server.hasSso
                Way.KEY -> true
            }
        }
    var way by rememberSaveable { mutableStateOf(state.way.takeIf { it in ways } ?: ways.first()) }
    val withKey = way == Way.KEY
    // Chosen here, there is no need to sign in twice.
    var withTrash by rememberSaveable { mutableStateOf(state.asksTrash || state.wantsTrash) }
    // Immich shows a key only once: the one in use may have been given more rights there.
    val sameKey = withKey && state.way == Way.KEY && state.asksTrash
    // From the top of the screen: the cursor goes to the first one.
    val missing =
        buildSet {
            if (way == Way.PASSWORD && email.isBlank()) add(Field.EMAIL)
            if (password.text.isEmpty() && way != Way.SSO && !sameKey) add(Field.SECRET)
        }
    // Said once the person wants to go on, not while they type.
    var hasTried by rememberSaveable { mutableStateOf(false) }
    // What is missing pushes the rest down: the button is no longer under the finger.
    NewPlace(hasTried)
    NewPlace(way)
    val places = remember { Field.entries.associateWith { FocusRequester() } }
    val submit: () -> Unit = {
        if (missing.isNotEmpty()) {
            hasTried = true
            places.getValue(missing.first()).requestFocus()
        } else if (!state.signingIn) {
            val secret = password.text.toString()
            when (way) {
                Way.PASSWORD -> actions.signIn(server.address, email, secret, withTrash)
                Way.SSO -> actions.signInWithSso(server.address, withTrash)
                Way.KEY -> actions.signInWithKey(server.address, secret, withTrash)
            }
        }
    }
    val lacks = { field: Field -> hasTried && field in missing }
    val lack = { field: Field, text: Int -> if (lacks(field)) told(text) else null }
    NewPlace()
    Page {
        SignInHeader(state, actions, actions.forgetServer)
        // Here too: an update may be what repairs the login.
        state.update?.let { UpdateBlock(it.step, actions.update) }
        if (state.renewsKey) {
            Text(stringResource(R.string.renew_text))
        } else if (state.asksTrash && !sameKey) {
            Text(stringResource(R.string.trash_sign_in))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            // https goes without saying; the other one does not.
            Text(
                server.address.removePrefix("https://"),
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
            )
            SmallButton(null, R.string.where_change, onClick = actions.forgetServer)
        }
        Text(stringResource(way.text))
        if (withKey) KeyRights(withTrash)
        if (sameKey) Text(stringResource(R.string.login_key_same))
        if (way == Way.PASSWORD) {
            EmailField(
                email,
                lacks(Field.EMAIL) || state.problem == ConnectionProblem.WRONG_PASSWORD,
                lack(Field.EMAIL, R.string.login_no_email),
                Modifier.focusRequester(places.getValue(Field.EMAIL)),
            ) { email = it }
        }
        val secretProblems =
            when (way) {
                Way.PASSWORD -> PASSWORD_PROBLEMS
                Way.SSO -> emptySet()
                Way.KEY -> KEY_PROBLEMS
            }
        if (way != Way.SSO) {
            SecretField(
                password,
                withKey,
                lacks(Field.SECRET) || state.problem in secretProblems,
                lack(Field.SECRET, if (withKey) R.string.login_no_key else R.string.login_no_password)
                    ?: trouble(state, secretProblems),
                Modifier.focusRequester(places.getValue(Field.SECRET)),
                submit,
            )
        }
        // The others find it in the options, once they have seen what it is about.
        if (!state.asksTrash && (way != Way.PASSWORD || state.problem == ConnectionProblem.TRASH_OFF)) {
            Block {
                Toggle(R.string.options_trash, withTrash) { withTrash = it }
                SafetyNote(state.copy(trash = withTrash, isLocal = false, trashDays = null, trashTrouble = null))
            }
        }
        OtherProblem(state, secretProblems)
        BigButton(if (state.signingIn) R.string.login_wait else way.button, !state.signingIn) { submit() }
        Text(
            stringResource(way.privacy),
            style = MaterialTheme.typography.bodyMedium,
        )
        for (other in ways - way) {
            SmallButton(null, other.choice) {
                password.clearText()
                hasTried = false
                way = other
            }
        }
    }
}

/** What is not told under a field, nor at the top. */
@Composable
private fun OtherProblem(
    state: UiState,
    told: Set<ConnectionProblem>,
) {
    val problem = state.problem?.takeIf { it !in EXPIRED + told } ?: return
    Text(
        stringResource(problem.message()),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error,
    )
}

private enum class Field { EMAIL, SECRET }

private val Way.text get() =
    when (this) {
        Way.PASSWORD -> R.string.login_text
        Way.SSO -> R.string.login_sso_text
        Way.KEY -> R.string.login_key_text
    }

private val Way.button get() = if (this == Way.SSO) R.string.login_sso_button else R.string.login_button

private val Way.privacy get() =
    when (this) {
        Way.PASSWORD -> R.string.login_privacy
        Way.SSO -> R.string.login_sso_privacy
        Way.KEY -> R.string.login_key_privacy
    }

/** What leads to it from another one. */
private val Way.choice get() =
    when (this) {
        Way.PASSWORD -> R.string.login_with_password
        Way.SSO -> R.string.login_with_sso
        Way.KEY -> R.string.login_with_key
    }

/** What to tick in Immich, in its own words, to be copied. */
@Composable
private fun KeyRights(canTrash: Boolean) =
    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(Connector.needed(canTrash).joinToString("\n"), style = MaterialTheme.typography.bodyMedium)
            if (canTrash) {
                Text(stringResource(R.string.login_key_more))
                Text(Connector.EXTRA.joinToString("\n"), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

// The usual outline is a little pale for old eyes.
@Composable
private fun fieldColors() =
    OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun EmailField(
    email: String,
    isWrong: Boolean,
    trouble: (@Composable () -> Unit)?,
    modifier: Modifier,
    onChange: (String) -> Unit,
) = OutlinedTextField(
    value = email,
    onValueChange = onChange,
    modifier =
        modifier.fillMaxWidth().semantics {
            contentType = ContentType.Username + ContentType.EmailAddress
        },
    label = { Text(stringResource(R.string.login_email)) },
    isError = isWrong,
    supportingText = trouble,
    colors = fieldColors(),
    singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
)

/** The password, or the key of who prefers to make one. */
@Composable
private fun SecretField(
    secret: TextFieldState,
    isKey: Boolean,
    isWrong: Boolean,
    trouble: (@Composable () -> Unit)?,
    modifier: Modifier,
    onDone: () -> Unit,
) {
    var visible by remember(isKey) { mutableStateOf(false) }
    OutlinedSecureTextField(
        state = secret,
        // A key is no password: the password manager has nothing to offer, nor to keep.
        modifier =
            if (isKey) {
                modifier.fillMaxWidth()
            } else {
                modifier.fillMaxWidth().semantics { contentType = ContentType.Password }
            },
        label = { Text(stringResource(if (isKey) R.string.login_key else R.string.login_password)) },
        isError = isWrong,
        supportingText = trouble,
        colors = fieldColors(),
        trailingIcon = {
            IconButton({ visible = !visible }) {
                Icon(
                    painterResource(if (visible) R.drawable.ic_hide else R.drawable.ic_show),
                    stringResource(if (visible) R.string.login_hide else R.string.login_show),
                )
            }
        },
        textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
        onKeyboardAction = { onDone() },
    )
}

@Composable
private fun Welcome() =
    Row(verticalAlignment = Alignment.CenterVertically) {
        // The icon just touched on the phone: this is the right place.
        Image(
            painterResource(R.drawable.ic_launcher_foreground),
            null,
            // The drawing has the margin that launchers cut.
            Modifier
                .padding(end = 16.dp)
                .size(68.dp)
                .clip(CircleShape)
                .background(colorResource(R.color.ic_launcher_background))
                .scale(1.4f),
        )
        Title(R.string.login_title)
    }

/** What becomes of the photos that are not kept. */
@Composable
internal fun SafetyNote(state: UiState) {
    // Nothing goes there meanwhile: this would not be true.
    if (state.trash && state.trashTrouble != null) return
    val days = state.trashDays
    Text(
        when {
            !state.trash -> stringResource(if (state.isLocal) R.string.trial_note_phone else R.string.trial_note)
            state.isLocal -> stringResource(R.string.trash_note_phone)
            days == null -> stringResource(R.string.trash_note)
            else -> pluralStringResource(R.plurals.trash_note_days, days, days)
        },
        style = MaterialTheme.typography.bodyMedium,
    )
}

internal val ADDRESS_PROBLEMS =
    setOf(ConnectionProblem.BAD_ADDRESS, ConnectionProblem.NOT_FOUND, ConnectionProblem.UNKNOWN_CERTIFICATE)

private val PASSWORD_PROBLEMS = setOf(ConnectionProblem.WRONG_PASSWORD)

private val KEY_PROBLEMS = setOf(ConnectionProblem.WRONG_KEY, ConnectionProblem.MISSING_RIGHTS)

/** Under the field it is about: that is where the person looks. */
private fun trouble(
    state: UiState,
    problems: Set<ConnectionProblem>,
): (@Composable () -> Unit)? {
    val problem = state.problem?.takeIf { it in problems } ?: return null
    if (problem == ConnectionProblem.NOT_FOUND && ServerAddress.mayNeedHttp(state.address.orEmpty())) {
        return told(R.string.problem_not_found_home)
    }
    return told(problem.message(), state.missingRights)
}

private fun told(
    text: Int,
    details: List<String> = emptyList(),
): @Composable () -> Unit =
    {
        Text(
            stringResource(text) + details.joinToString("") { "\n$it" },
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
        )
    }

private val EXPIRED = setOf(ConnectionProblem.SIGNED_OUT, ConnectionProblem.SIGN_IN_AGAIN)

private fun ConnectionProblem.message() =
    when (this) {
        ConnectionProblem.BAD_ADDRESS -> R.string.problem_address
        ConnectionProblem.NOT_FOUND -> R.string.problem_not_found
        ConnectionProblem.UNKNOWN_CERTIFICATE -> R.string.problem_certificate
        ConnectionProblem.TOO_OLD -> R.string.problem_too_old
        ConnectionProblem.WRONG_PASSWORD -> R.string.problem_password
        ConnectionProblem.WRONG_KEY -> R.string.problem_key
        ConnectionProblem.MISSING_RIGHTS -> R.string.problem_rights
        ConnectionProblem.PASSWORD_LOGIN_OFF -> R.string.problem_password_off
        ConnectionProblem.SSO_OFF -> R.string.problem_sso_off
        ConnectionProblem.SSO_REFUSED -> R.string.problem_sso_refused
        ConnectionProblem.SSO_NO_BROWSER -> R.string.problem_sso_browser
        ConnectionProblem.REFUSED -> R.string.problem_refused
        ConnectionProblem.TRASH_OFF -> R.string.trash_off
        ConnectionProblem.SIGN_IN_AGAIN -> R.string.problem_again
        ConnectionProblem.SIGNED_OUT -> R.string.problem_signed_out
    }

@Composable
private fun WaitScreen(
    state: UiState,
    visit: Visit?,
    onTell: () -> Unit,
    onHome: () -> Unit,
) = Box(Modifier.fillMaxSize()) {
    Page {
        BackButton(R.string.home, onHome)
        if (state.selection == null) {
            News(if (state.answered == 0) R.string.wait_title else R.string.wait_next_title)
        } else {
            News(R.string.wait_selection)
            Text(selectionName(state.selection), style = MaterialTheme.typography.titleLarge)
        }
        SortingShow(state)
        if (state.goesOn) {
            val text = if (state.canTell) R.string.wait_leave_told else R.string.wait_leave
            Text(stringResource(text), Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            if (!state.canTell) SmallButton(null, R.string.wait_tell, Modifier.fillMaxWidth(), onTell)
        }
        SafetyNote(state)
    }
    Visiting(visit, Modifier.safeDrawingPadding())
}

@Composable
private fun ResultsScreen(
    state: UiState,
    actions: Actions,
    onLeave: () -> Unit,
) {
    Page {
        Header(R.string.results_title, R.string.back, onLeave)
        Text(
            when {
                state.answered == 0 -> stringResource(R.string.results_none)
                state.answered >= TriViewModel.GOAL -> stringResource(R.string.goal_text)
                else -> pluralStringResource(R.plurals.results_count, state.answered, state.answered, TriViewModel.GOAL)
            },
        )
        if (state.answered > 0) Agreement(state.agreed, state.answered)
        ScoreBlock(R.string.results_sure, state.scores[Confidence.SURE])
        ScoreBlock(R.string.results_likely, state.scores[Confidence.LIKELY])
        ScoreBlock(R.string.results_unsure, state.scores[Confidence.UNSURE])
        if (state.answered > 0) {
            SecondButton(R.string.results_share, actions.share)
            Text(stringResource(R.string.results_share_note), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Nothing else tells, in the morning, whether the phone worked at all. */
@Composable
private fun preparedText(prepared: Prepared?): String {
    if (prepared == null) return stringResource(R.string.options_prepared_never)
    val minute = DateUtils.MINUTE_IN_MILLIS
    val since = 2 * DateUtils.DAY_IN_MILLIS
    val date = DateUtils.getRelativeDateTimeString(LocalContext.current, prepared.at, minute, since, 0).toString()
    return pluralStringResource(R.plurals.options_prepared, prepared.series, date, prepared.series)
}

@Composable
private fun OptionsScreen(
    state: UiState,
    actions: Actions,
    onHow: () -> Unit,
    onResults: () -> Unit,
    onLeave: () -> Unit,
) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    Page {
        Header(R.string.options, R.string.back, onLeave)
        Part(R.string.options_sorting)
        Block { Toggle(R.string.options_explain, state.alwaysExplain, actions.setAlwaysExplain) }
        Block(Modifier.selectableGroup()) {
            SectionTitle(R.string.options_order)
            Choice(R.string.options_surprise, state.order == Order.SURPRISE) { actions.setOrder(Order.SURPRISE) }
            Choice(R.string.options_recent, state.order == Order.RECENT) { actions.setOrder(Order.RECENT) }
        }
        Block(Modifier.selectableGroup()) {
            SectionTitle(R.string.options_series)
            TriViewModel.SERIES_SIZES.forEach { size ->
                Choice(pluralStringResource(R.plurals.options_series_size, size, size), size == state.seriesSize) {
                    actions.setSeriesSize(size)
                }
            }
        }
        state.prepares?.let {
            Block {
                Toggle(R.string.options_prepares, it, actions.setPrepares)
                val text = if (state.isLocal) R.string.options_prepares_phone else R.string.options_prepares_text
                Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
                if (it) {
                    Text(stringResource(R.string.options_prepares_when), style = MaterialTheme.typography.bodyMedium)
                    Text(preparedText(state.prepared))
                }
            }
        }
        // Something to read, not something to set: no button.
        HomeRow(stringResource(R.string.how_title), stringResource(R.string.how_row), onHow)
        HomeRow(stringResource(R.string.results), stringResource(R.string.results_row), onResults)
        Part(R.string.removed_title)
        TrashBlock(state, actions)
        Part(R.string.options_account)
        Block {
            Text(accountName(state))
            SecondButton(if (state.isLocal) R.string.start_again else R.string.sign_out) { confirm = true }
        }
        KeptBlock(state.kept, actions.renewKey)
        if (state.isLocal) {
            Block {
                SectionTitle(R.string.link_question)
                Text(stringResource(R.string.link_option))
                SecondButton(R.string.link_button, actions.linkImmich)
            }
        }
        Part(R.string.options_app)
        Block { Toggle(R.string.options_visits, state.visits, actions.setVisits) }
        state.checkUpdates?.let { UpdateOptions(state, it, actions) }
        Block {
            SectionTitle(R.string.help)
            Text(stringResource(R.string.help_text))
            SecondButton(R.string.help_button, actions.askHelp)
            Text(stringResource(R.string.report_text))
            SecondButton(R.string.report_button, actions.reportProblem)
        }
        Text(
            stringResource(R.string.options_version, BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    if (confirm) {
        // What is not in Immich yet goes too.
        val unsent = if (state.isLocal) 0 else state.pending
        Question(
            confirm = if (state.isLocal) R.string.start_again_yes else R.string.sign_out_yes,
            onConfirm = {
                confirm = false
                onLeave()
                actions.signOut()
            },
            title = if (state.isLocal) R.string.start_again_title else R.string.sign_out_title,
            onDismiss = { confirm = false },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    QuestionText(stringResource(R.string.sign_out_text))
                    if (state.kept == Kept.IN_IMMICH) QuestionText(stringResource(R.string.kept_sign_out))
                    if (unsent > 0) {
                        Text(
                            pluralStringResource(R.plurals.sign_out_unsent, unsent, unsent),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    if (!state.isLocal) {
                        QuestionText(stringResource(R.string.sign_out_access))
                    }
                }
            },
        )
    }
}

/** Where the figures are, for the day the app is installed again. */
@Composable
private fun KeptBlock(
    kept: Kept,
    onRenew: () -> Unit,
) {
    if (kept == Kept.UNKNOWN) return
    Block {
        SectionTitle(R.string.kept_title)
        if (kept == Kept.IN_IMMICH) {
            Text(stringResource(R.string.kept_text))
        } else {
            Text(stringResource(R.string.kept_renew_text))
            SecondButton(R.string.kept_renew, onRenew)
        }
    }
}

/** What the blocks below are about. */
@Composable
private fun Part(name: Int) =
    Text(stringResource(name), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)

/** Whose photos these are, and where. */
@Composable
private fun accountName(state: UiState): String {
    val place = state.address?.substringAfter("://")
    return when {
        state.isLocal || place == null -> stringResource(R.string.options_local)
        state.userName.isBlank() -> stringResource(R.string.options_signed_in_nobody, place)
        else -> stringResource(R.string.options_signed_in, state.userName, place)
    }
}

@Composable
private fun TrashBlock(
    state: UiState,
    actions: Actions,
) = Block {
    var confirm by rememberSaveable { mutableStateOf(false) }
    Toggle(if (state.isLocal) R.string.options_trash_phone else R.string.options_trash, state.trash, actions.setTrash)
    SafetyNote(state)
    state.trashTrouble?.let { Text(stringResource(it.message()), color = MaterialTheme.colorScheme.error) }
    if (state.pending > 0 &&
        !state.isLocal
    ) {
        Text(pluralStringResource(R.plurals.trash_pending, state.pending, state.pending))
    }
    if (state.trash && state.isLocal && !state.phone.canManage) SecondButton(R.string.phone_manage, actions.managePhone)
    if (state.trash && !state.isLocal) {
        Toggle(R.string.options_phone, state.phone.on == true) {
            if (it) actions.allowPhone() else actions.setPhone(false)
        }
        Text(stringResource(R.string.options_phone_text), style = MaterialTheme.typography.bodyMedium)
        if (state.phone.on == true && state.phone.canRead && !state.phone.canManage) {
            SecondButton(R.string.phone_manage, actions.managePhone)
        }
    }
    if (state.trash && state.aside > 0) {
        Text(
            pluralStringResource(
                if (state.isLocal) R.plurals.trash_aside_phone else R.plurals.trash_aside,
                state.aside,
                state.aside,
            ),
        )
        SecondButton(R.string.trash_aside_send) { confirm = true }
    }
    if (confirm) {
        Question(
            {
                QuestionText(
                    pluralStringResource(
                        if (state.isLocal) R.plurals.trash_aside_confirm_phone else R.plurals.trash_aside_confirm,
                        state.aside,
                        state.aside,
                    ),
                )
            },
            R.string.trash_aside_send,
            onConfirm = {
                confirm = false
                actions.applyTrial()
            },
        ) { confirm = false }
    }
}

internal fun TrashTrouble.message() =
    when (this) {
        TrashTrouble.OFF -> R.string.trash_trouble_off
        TrashTrouble.REFUSED -> R.string.trash_refused
    }

@Composable
private fun UpdateOptions(
    state: UiState,
    on: Boolean,
    actions: Actions,
) = Block {
    Toggle(R.string.options_updates, on, actions.setCheckUpdates)
    val update = state.update
    if (update != null) {
        UpdateBlock(update.step, actions.update)
    } else if (state.updateSearch == UpdateSearch.RUNNING) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    } else if (on) {
        state.updateSearch?.let {
            val answer = if (it == UpdateSearch.NONE) R.string.update_none else R.string.update_lost
            Text(stringResource(answer), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        SecondButton(R.string.update_search, actions.searchUpdate)
    }
}

@Composable
private fun Toggle(
    text: Int,
    on: Boolean,
    onChange: (Boolean) -> Unit,
) = Row(
    Modifier
        .fillMaxWidth()
        .heightIn(min = 56.dp)
        .toggleable(on, role = Role.Switch, onValueChange = onChange),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(stringResource(text), Modifier.weight(1f))
    Switch(on, onCheckedChange = null)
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
internal fun SectionTitle(text: Int) =
    Text(
        stringResource(text),
        Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
    )

/** The one figure that sums up the others. */
@Composable
private fun Agreement(
    agreed: Int,
    answered: Int,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.primaryContainer, RoundedCornerShape(36.dp))
            .padding(24.dp)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(R.string.results_ratio, agreed, answered),
            color = colors.onPrimaryContainer,
            style = MaterialTheme.typography.displayLarge.copy(fontSize = 36.sp, lineHeight = 42.sp),
        )
        Text(stringResource(R.string.results_agreed), color = colors.onPrimaryContainer)
        LinearProgressIndicator({ agreed.toFloat() / answered }, Modifier.fillMaxWidth(), trackColor = colors.surface)
    }
}

@Composable
private fun ScoreBlock(
    title: Int,
    score: Score?,
) {
    if (score == null || score.answers == 0) return
    Block {
        SectionTitle(title)
        if (score.advisedRemovals > 0) {
            ScoreLine(R.string.results_safe, score.safe, score.answers)
            ScoreLine(R.string.results_lost, score.lostPhotos, score.advisedRemovals)
        }
        ScoreLine(R.string.results_best, score.sameBest, score.answers)
    }
}

@Composable
private fun ScoreLine(
    label: Int,
    count: Int,
    total: Int,
) = Row(
    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    Text(stringResource(label), Modifier.weight(1f))
    Text(stringResource(R.string.results_ratio, count, total), fontWeight = FontWeight.SemiBold)
}
