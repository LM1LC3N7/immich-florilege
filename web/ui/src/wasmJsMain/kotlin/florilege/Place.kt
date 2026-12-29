package co.milcent.florilege

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import java.time.format.pageLanguage

// The page is given either by the small server that stands in front of Immich, or by any site that keeps files, such as GitHub
// Pages: then the person tells where Immich is, and Immich must accept to be asked from there.

/** The address of Immich has to be asked: see index.html. */
internal val asksAddress: Boolean = asks()

/** What the page says and the application does not: in English, then in French. */
internal fun Pair<String, String>.said() = if (pageLanguage() == "fr") second else first

/** A browser never tells a page why it got no answer: both reasons are said. */
internal fun notReached(): @Composable () -> Unit =
    {
        Text(
            NOT_REACHED.said(),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
        )
    }

private val NOT_REACHED =
    "No answer. Check the address first. If Immich opens there in this browser, it does not accept this page yet: " +
        "whoever installed it has to allow it (docs/web.md, in the project)." to
        "Pas de réponse. Vérifiez d’abord l’adresse. Si Immich s’ouvre à cette adresse dans ce navigateur, c’est " +
        "qu’il n’accepte pas encore cette page : la personne qui l’a installé doit l’autoriser (docs/web.md, dans " +
        "le projet)."

/** Without encryption, a browser lets no page of another site ask anything. */
internal val ONLY_HTTPS =
    "This page can only talk to an Immich whose address starts with https://" to
        "Cette page ne peut parler qu’à un Immich dont l’adresse commence par https://"

/**
 * Nothing stands between such a page and Immich to refuse what deletes for good, and any other page of the same site could read
 * its key: it gets one that can only look.
 */
internal fun noTrashHere() = NO_TRASH.said()

private val NO_TRASH =
    "Opened from this site, Florilège only shows what would be kept: it cannot use the trash. The page installed " +
        "beside Immich can." to
        "Ouvert depuis ce site, Florilège montre seulement ce qui serait gardé : il ne se sert pas de la corbeille. " +
        "La page installée à côté d’Immich sait le faire."

internal fun openPage(address: String): Unit = js("{ window.open(address, '_blank', 'noopener,noreferrer'); }")

private fun asks(): Boolean = js("document.querySelector('meta[name=immich]')?.content === 'asked'")
