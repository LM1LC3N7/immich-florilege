package co.milcent.florilege

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Before each question of Android: why, what is never done, and what comes next. Nothing is asked behind the back of the
 * person, and saying no is one touch away.
 */
@Composable
internal fun PermissionScreen(
    what: Ask,
    state: UiState,
    actions: Actions,
    canRefuse: Boolean = true,
) = Page {
    val words = what.words(state)
    Title(words.title)
    Block {
        SectionTitle(R.string.ask_why)
        Text(stringResource(words.why))
    }
    Block {
        SectionTitle(R.string.ask_never)
        Text(stringResource(words.never))
    }
    Block {
        SectionTitle(R.string.ask_next)
        Text(stringResource(words.next))
    }
    if (state.isRefused) {
        Text(
            stringResource(words.refused),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.error,
        )
    }
    BigButton(R.string.phone_go) { actions.allow(what) }
    if (canRefuse) {
        TextButton(actions.forgetAsk, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.ask_later))
        }
        Text(stringResource(words.without), style = MaterialTheme.typography.bodyMedium)
    }
}

private class Words(
    val title: Int,
    val why: Int,
    val never: Int,
    val next: Int,
    val refused: Int,
    /** What still works after a no. */
    val without: Int,
)

private fun Ask.words(state: UiState): Words {
    val hasImmich = state.signedIn && !state.isLocal
    return when (this) {
        Ask.PHOTOS -> {
            Words(
                R.string.ask_photos_title,
                if (hasImmich) R.string.ask_photos_why_immich else R.string.ask_photos_why,
                if (hasImmich) R.string.ask_photos_never_immich else R.string.ask_photos_never,
                R.string.ask_photos_next,
                R.string.phone_refused,
                if (hasImmich) R.string.ask_photos_without_immich else R.string.ask_photos_without,
            )
        }

        Ask.MANAGE -> {
            Words(
                R.string.ask_manage_title,
                R.string.ask_manage_why,
                R.string.ask_manage_never,
                R.string.ask_settings_next,
                R.string.ask_settings_refused,
                R.string.ask_manage_without,
            )
        }

        Ask.NETWORK -> {
            Words(
                R.string.ask_network_title,
                R.string.ask_network_why,
                R.string.ask_network_never,
                R.string.ask_network_next,
                R.string.ask_network_refused,
                R.string.ask_network_without,
            )
        }

        Ask.INSTALL -> {
            Words(
                R.string.ask_install_title,
                R.string.ask_install_why,
                R.string.ask_install_never,
                R.string.ask_settings_next,
                R.string.ask_settings_refused,
                R.string.ask_install_without,
            )
        }
    }
}
