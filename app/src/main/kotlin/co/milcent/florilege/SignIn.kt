package co.milcent.florilege

import android.content.SharedPreferences
import android.os.Build
import androidx.core.content.edit
import co.milcent.florilege.immich.Connection
import co.milcent.florilege.immich.ConnectionFailure
import co.milcent.florilege.immich.ConnectionProblem
import co.milcent.florilege.immich.Connector
import co.milcent.florilege.immich.Sso
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** From the address of an Immich to a key of its own, with a password, in the browser, or with a key made there. */
internal class SignIn(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<UiState>,
    private val options: SharedPreferences,
    private val connections: Connections,
    private val access: Access,
    private val asking: Asking,
    private val journal: Journal,
    /** Work under way with the key in use. */
    private val underWay: () -> List<Job>,
    /** The key is saved; [isOther]: the last one was somebody else's. */
    private val onDone: (connection: Connection, isOther: Boolean) -> Unit,
    /** What [underWay] was doing can start again: the key in use still works. */
    private val onFailure: () -> Unit,
) {
    fun withPassword(
        address: String,
        email: String,
        password: String,
        withTrash: Boolean,
    ) = signIn(address, Way.PASSWORD, withTrash) { canTrash -> connect(address, email, password, canTrash) }

    /** [apiKey] is empty when the one [inUse] was given more rights in Immich. */
    fun withKey(
        address: String,
        apiKey: String,
        withTrash: Boolean,
        inUse: Connection?,
    ) {
        val same = inUse.takeIf { apiKey.isBlank() }
        signIn(same?.origin ?: address, Way.KEY, withTrash) { canTrash ->
            // Never the key in use to another address.
            connect(same?.origin ?: address, same?.apiKey ?: apiKey, canTrash)
        }
    }

    private fun signIn(
        address: String,
        way: Way,
        withTrash: Boolean,
        connect: Connector.(canTrash: Boolean) -> Connection,
    ) = reach(address) { signInNow(way, withTrash, connect) }

    /** Asked first: the rest depends on what this Immich accepts. */
    fun find(address: String) =
        reach(address) {
            scope.launch {
                try {
                    val found = withContext(Dispatchers.IO) { connector().find(address) }
                    state.update { it.copy(signingIn = false, address = found.address, server = found) }
                } catch (e: ConnectionFailure) {
                    failed(e)
                }
            }
        }

    /** Through the browser: first the page to open there, asked to Immich. */
    fun withSso(
        address: String,
        withTrash: Boolean,
    ) = reach(address) {
        scope.launch {
            try {
                val canTrash = withTrash || state.value.asksTrash
                val started = withContext(Dispatchers.IO) { connector().startSso(address, canTrash) }
                sso = SsoUnderWay(started, withTrash)
                state.update { it.copy(ssoPage = started.page) }
            } catch (e: ConnectionFailure) {
                failed(e)
            }
        }
    }

    fun ssoShown(hasBrowser: Boolean) {
        state.update { it.copy(ssoPage = null) }
        if (!hasBrowser) {
            sso = null
            failed(ConnectionFailure(ConnectionProblem.SSO_NO_BROWSER))
        }
    }

    /** What the browser gave back; null when the person closed it. */
    fun ssoAnswered(answer: String?) {
        val underWay = sso
        sso = null
        when {
            answer == null -> {
                state.update { it.copy(signingIn = false) }
            }

            // Android stopped the app meanwhile, and what proves that the answer is for it went away too.
            underWay == null -> {
                failed(ConnectionFailure(ConnectionProblem.REFUSED))
            }

            else -> {
                signInNow(Way.SSO, underWay.withTrash) { canTrash -> finishSso(underWay.sso, answer, canTrash) }
            }
        }
    }

    private class SsoUnderWay(
        val sso: Sso,
        val withTrash: Boolean,
    )

    private var sso: SsoUnderWay? = null

    private fun connector() = Connector("Florilège - ${Build.MODEL} - ${connections.installation}")

    private fun failed(e: ConnectionFailure) {
        journal.log("Sign in failed: ${e.problem}", e)
        state.update {
            it.copy(
                signingIn = false,
                problem = e.problem,
                missingRights = e.missing,
                // Said under the address, where it can be put right.
                server = it.server.takeIf { e.problem !in ADDRESS_PROBLEMS },
            )
        }
    }

    /** Then [go], once Android lets the app speak to that address. */
    private fun reach(
        address: String,
        go: () -> Unit,
    ) {
        if (state.value.signingIn) return
        state.update {
            it.copy(
                signingIn = true,
                problem = null,
                missingRights = emptyList(),
                address = address,
            )
        }
        scope.launch {
            if (withContext(Dispatchers.IO) { access.canReach(address) }) {
                go()
            } else {
                state.update { it.copy(signingIn = false) }
                asking.ask(Ask.NETWORK) { reach(address, go) }
            }
        }
    }

    private fun signInNow(
        way: Way,
        withTrash: Boolean,
        connect: Connector.(canTrash: Boolean) -> Connection,
    ) {
        val canTrash = withTrash || state.value.asksTrash
        // Its key is about to be replaced: a refusal in the meantime would look like a key removed by somebody.
        val before = underWay()
        val lastUser = connections.userId
        val renews = state.value.renewsKey
        before.forEach { it.cancel() }
        scope.launch {
            before.forEach { it.join() }
            try {
                val connection =
                    withContext(Dispatchers.IO) {
                        connector().connect(canTrash).also(connections::save)
                    }
                options.edit {
                    putBoolean(Stored.BY_KEY, way == Way.KEY)
                    putBoolean(Stored.BY_SSO, way == Way.SSO)
                    // For the figures only: the person did not ask to turn the trash on.
                    if (!renews) putBoolean(Stored.TRASH, canTrash)
                }
                onDone(connection, lastUser != null && lastUser != connection.userId)
            } catch (e: ConnectionFailure) {
                failed(e)
                onFailure()
            }
        }
    }
}
