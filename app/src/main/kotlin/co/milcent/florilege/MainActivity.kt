package co.milcent.florilege

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.StrictMode
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelLazy
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import java.io.IOException

class MainActivity : ComponentActivity() {
    private val model: TriViewModel by
        ViewModelLazy(
            TriViewModel::class,
            { kept },
            { defaultViewModelProviderFactory },
            { defaultViewModelCreationExtras },
        )
    private val phone = PhoneAccess(this) { model }
    private val sso = SsoTab(this) { model }

    override fun onCreate(savedInstanceState: Bundle?) {
        Crash.watch(applicationContext)
        if (BuildConfig.DEBUG) watchMistakes()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            TriRoot(model, ::share, ::askHelp, ::reportProblem, phone::allow, ::openInImmich)
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect {
                    phone.start(it.phone)
                    sso.start(it.ssoPage)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        model.onStart()
    }

    override fun onStop() {
        super.onStop()
        model.onStop()
    }

    /** Closed for good, the work stops, unless Android was told that it goes on. */
    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing && !FirstSearch.running.value && !PhoneCharging.running.value) kept.clear()
    }

    /** Slow work on the main thread and forgotten files show up in the log of the debug version. */
    private fun watchMistakes() {
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy
                .Builder()
                .detectAll()
                .penaltyLog()
                .build(),
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy
                .Builder()
                .detectLeakedClosableObjects()
                .detectActivityLeaks()
                .penaltyLog()
                .build(),
        )
    }

    /** The person chooses who gets it, in the application they know. */
    private fun askHelp() {
        val text = getString(R.string.help_message, BuildConfig.VERSION_NAME, Build.VERSION.RELEASE)
        val message = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        startActivity(Intent.createChooser(message, null))
    }

    /** Only the page is opened: the person writes there what they want, and nothing goes with it. */
    private fun reportProblem() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, ISSUES.toUri()))
        } catch (e: ActivityNotFoundException) {
            Log.w("Florilege", "No browser: ${e.javaClass.simpleName}")
            model.tell(Mishap.NO_BROWSER)
        }
    }

    private fun openInImmich(id: String) {
        if (!ImmichLink.open(this, model.origin, id)) model.tell(Mishap.NO_BROWSER)
    }

    private fun share() {
        lifecycleScope.launch {
            try {
                startActivity(Intent.createChooser(model.report(), null))
            } catch (e: IOException) {
                // No room left on the phone: there is nothing to send.
                model.tell(Mishap.NO_ROOM)
                Log.w("Florilege", "No report: ${e.javaClass.simpleName}")
            }
        }
    }

    internal companion object {
        /** Beyond the activity: the first search goes on when the app is swiped away, and [Preparation] starts without it. */
        val kept = ViewModelStore()

        private const val ISSUES = "https://github.com/LM1LC3N7/immich-florilege/issues/new/choose"
    }
}

/** The whole app on its model, apart from the activity so that the tests can use it too. */
@Composable
internal fun TriRoot(
    model: TriViewModel,
    onShare: () -> Unit,
    onAskHelp: () -> Unit,
    onReport: () -> Unit,
    onAllow: (Ask) -> Unit,
    onOpen: (id: String) -> Unit,
) {
    val state = model.state.collectAsStateWithLifecycle().value
    TriTheme {
        TriApp(
            state = state,
            actions =
                Actions(
                    findServer = model::findServer,
                    forgetServer = model::forgetServer,
                    signIn = model::signIn,
                    signInWithKey = model::signInWithKey,
                    signInWithSso = model::signInWithSso,
                    accept = model::accept,
                    change = model::change,
                    goBack = model::goBack,
                    renew = model::renew,
                    rewardSeen = model::rewardSeen,
                    prizeSeen = model::prizeSeen,
                    retry = model::retry,
                    signOut = model::signOut,
                    share = onShare,
                    askHelp = onAskHelp,
                    reportProblem = onReport,
                    setAlwaysExplain = model::setAlwaysExplain,
                    setVisits = model::setVisits,
                    setPrepares = model::setPrepares,
                    offerCharge = model::offerCharge,
                    meet = model::meet,
                    visitorGone = model::visitorGone,
                    forgetMishap = model::forgetMishap,
                    setSeriesSize = model::setSeriesSize,
                    setOrder = model::setOrder,
                    update = model::update,
                    setCheckUpdates = model::setCheckUpdates,
                    searchUpdate = { model.checkUpdate(asked = true) },
                    setTrash = model::setTrash,
                    forgetTrash = model::forgetTrash,
                    applyTrial = model::applyTrial,
                    tidy = model::tidy,
                    showMonths = model::showMonths,
                    tidyMonth = model::tidyMonth,
                    films = Films(model::film),
                    leaveTidy = model::leaveTidy,
                    keepTidy = model::keepTidy,
                    acceptTidy = model::acceptTidy,
                    backTidy = model::backTidy,
                    showRemoved = model::showRemoved,
                    recover = model::recover,
                    select = model::select,
                    showAlbums = model::showAlbums,
                    setPhone = model::setPhone,
                    allowPhone = model::allowPhone,
                    managePhone = { model.ask(Ask.MANAGE) },
                    tellReady = { model.ask(Ask.NOTIFY) },
                    allow = onAllow,
                    forgetAsk = model::forgetAsk,
                    usePhone = model::usePhone,
                    linkImmich = model::linkImmich,
                    forgetImmich = model::forgetImmich,
                    followLeftovers = model::followLeftovers,
                    askPhone = model::answerPhone,
                    seeMemory = model::seeMemory,
                    leaveMemory = model::leaveMemory,
                    hideMemory = model::hideMemory,
                    openInImmich = onOpen,
                    renewKey = model::renewKey,
                    showFamily = model::showFamily,
                    joinFamily = model::joinFamily,
                    leaveFamily = model::leaveFamily,
                    stayInFamily = model::stayInFamily,
                    albumsOf = model::albumsOf,
                    picture = { id, large -> model.pictures?.load(id, large) },
                ),
        )
    }
}
