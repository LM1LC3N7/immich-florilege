package co.milcent.immichtri

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    private val model: TriViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val state = model.state.collectAsStateWithLifecycle().value
            TriTheme {
                TriApp(
                    state = state,
                    actions =
                        Actions(
                            signIn = model::signIn,
                            accept = model::accept,
                            change = model::change,
                            goBack = model::goBack,
                            renew = model::renew,
                            retry = model::retry,
                            signOut = model::signOut,
                            share = ::share,
                            setAlwaysExplain = model::setAlwaysExplain,
                            setSeriesSize = model::setSeriesSize,
                            setOrder = model::setOrder,
                            update = model::update,
                            setCheckUpdates = model::setCheckUpdates,
                            picture = { id, large -> model.pictures?.load(id, large) },
                        ),
                )
            }
        }
    }

    private fun share() {
        val send =
            Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, model.export())
        startActivity(Intent.createChooser(send, null))
    }
}
