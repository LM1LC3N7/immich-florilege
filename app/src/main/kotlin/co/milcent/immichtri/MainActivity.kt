package co.milcent.immichtri

import android.content.Intent
import android.os.Bundle
import android.os.StrictMode
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.io.IOException

class MainActivity : ComponentActivity() {
    private val model: TriViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        if (BuildConfig.DEBUG) watchMistakes()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            TriRoot(model, ::share)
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

    private fun share() {
        lifecycleScope.launch {
            try {
                startActivity(Intent.createChooser(model.report(), null))
            } catch (e: IOException) {
                // No room left on the phone: there is nothing to send.
                Log.w("TriPhotos", "No report: ${e.javaClass.simpleName}")
            }
        }
    }
}

/** The whole app on its model, apart from the activity so that the tests can use it too. */
@Composable
internal fun TriRoot(
    model: TriViewModel,
    onShare: () -> Unit,
) {
    val state = model.state.collectAsStateWithLifecycle().value
    TriTheme {
        TriApp(
            state = state,
            actions =
                Actions(
                    signIn = model::signIn,
                    signInWithKey = model::signInWithKey,
                    accept = model::accept,
                    change = model::change,
                    goBack = model::goBack,
                    renew = model::renew,
                    rewardSeen = model::rewardSeen,
                    retry = model::retry,
                    signOut = model::signOut,
                    share = onShare,
                    setAlwaysExplain = model::setAlwaysExplain,
                    setSeriesSize = model::setSeriesSize,
                    setOrder = model::setOrder,
                    update = model::update,
                    setCheckUpdates = model::setCheckUpdates,
                    searchUpdate = { model.checkUpdate(asked = true) },
                    setTrash = model::setTrash,
                    forgetTrash = model::forgetTrash,
                    applyTrial = model::applyTrial,
                    tidy = model::tidy,
                    leaveTidy = model::leaveTidy,
                    keepTidy = model::keepTidy,
                    acceptTidy = model::acceptTidy,
                    backTidy = model::backTidy,
                    showRemoved = model::showRemoved,
                    recover = model::recover,
                    picture = { id, large -> model.pictures?.load(id, large) },
                ),
        )
    }
}
