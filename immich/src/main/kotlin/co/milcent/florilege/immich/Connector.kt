package co.milcent.florilege.immich

import java.io.IOException
import java.security.cert.CertificateException
import javax.net.ssl.SSLPeerUnverifiedException

/** What the app keeps after a login. The password is never part of it. */
data class Connection(
    val origin: String,
    val apiKey: String,
    val userId: String,
    val userName: String,
    /** The key may also tag photos and put them in the trash. */
    val canTrash: Boolean = false,
)

enum class ConnectionProblem {
    BAD_ADDRESS,
    NOT_FOUND,

    /** Something answers, but the phone cannot tell that it is the right server. */
    UNKNOWN_CERTIFICATE,
    TOO_OLD,
    WRONG_PASSWORD,
    WRONG_KEY,

    /** The key given by the person lacks some rights: see [ConnectionFailure.missing]. */
    MISSING_RIGHTS,
    PASSWORD_LOGIN_OFF,

    /** This Immich signs in without any other service. */
    SSO_OFF,

    /** The service knows the person, but Immich does not let them in; or the service itself said no. */
    SSO_REFUSED,

    /** No browser of the phone can give the answer back to the app. */
    SSO_NO_BROWSER,
    REFUSED,

    /** Asked to use the trash of a server that has none. */
    TRASH_OFF,

    /** Connected by a version that did not keep all that is needed now. */
    SIGN_IN_AGAIN,

    /** The key that worked until now is refused: somebody removed it in Immich. */
    SIGNED_OUT,
}

/** An Immich that answers, and how it lets people in. */
data class Server(
    val address: String,
    val takesPassword: Boolean = true,
    val hasSso: Boolean = true,
)

class ConnectionFailure(
    val problem: ConnectionProblem,
    cause: Throwable? = null,
    val missing: List<String> = emptyList(),
) : Exception(problem.name, cause)

/**
 * Signs in once, with the usual Immich email and password or through a browser ([startSso]), has the server create a key limited to
 * [READ], and to [CHANGE] if asked, then closes the session. Nobody has to know what an API key is.
 */
class Connector(
    /** Name of the key in the Immich settings, stable for one installation. */
    private val keyName: String,
) {
    fun connect(
        address: String,
        email: String,
        password: String,
        canTrash: Boolean = false,
    ): Connection {
        val origin = findServer(address)
        // Before the login: it would replace a key that works.
        if (canTrash && !hasTrash(origin)) throw ConnectionFailure(ConnectionProblem.TRASH_OFF)
        val login =
            try {
                ImmichApi(origin).login(email.trim(), password)
            } catch (e: ImmichException) {
                throw ConnectionFailure(
                    when (e.status) {
                        // 400: the server found the email malformed.
                        // 401 too when no password is taken at all: the person would look for a mistake of theirs.
                        400, 401, 403 -> {
                            if (takesPasswords(origin)) {
                                ConnectionProblem.WRONG_PASSWORD
                            } else {
                                ConnectionProblem.PASSWORD_LOGIN_OFF
                            }
                        }

                        else -> {
                            ConnectionProblem.REFUSED
                        }
                    },
                    e,
                )
            } catch (e: IOException) {
                throw ConnectionFailure(ConnectionProblem.NOT_FOUND, e)
            }
        return keep(origin, login, canTrash)
    }

    /** Before anything is asked: only what this Immich accepts has to be shown. */
    fun find(address: String): Server {
        val origin = findServer(address)
        return try {
            val features = ImmichApi(origin).features()
            Server(origin, features.passwordLogin, features.oauth)
        } catch (_: IOException) {
            // It has just answered: the sign in will tell.
            Server(origin)
        }
    }

    /**
     * First half of a sign in through the service that Immich trusts (OAuth). The password is typed in the browser, on the
     * page of that service: the app never sees it. Then [finishSso], with what the browser gave back.
     */
    fun startSso(
        address: String,
        canTrash: Boolean = false,
    ): Sso {
        val origin = findServer(address)
        val api = ImmichApi(origin)
        try {
            if (canTrash && api.trashDays() == null) throw ConnectionFailure(ConnectionProblem.TRASH_OFF)
            if (!api.features().oauth) throw ConnectionFailure(ConnectionProblem.SSO_OFF)
            val state = random()
            val verifier = random()
            val page = api.ssoPage(SsoRequest(Sso.RETURN, state, challenge(verifier)))
            // It goes to the browser: nothing else may be opened from there.
            if (!page.startsWith("https://") && !page.startsWith("http://")) {
                throw ConnectionFailure(ConnectionProblem.REFUSED)
            }
            return Sso(origin, page, state, verifier)
        } catch (e: ImmichException) {
            throw ConnectionFailure(ConnectionProblem.REFUSED, e)
        } catch (e: IOException) {
            throw ConnectionFailure(ConnectionProblem.NOT_FOUND, e)
        }
    }

    /** [answer] is the address where the browser was sent back: [Sso.RETURN], and a code that is good once. */
    fun finishSso(
        sso: Sso,
        answer: String,
        canTrash: Boolean = false,
    ): Connection {
        if (!sso.isAnswer(answer)) throw ConnectionFailure(ConnectionProblem.SSO_REFUSED)
        val url = Sso.RETURN + "?" + answer.substringAfter('?')
        val login =
            try {
                ImmichApi(sso.origin).loginWithSso(SsoAnswer(url, sso.state, sso.verifier))
            } catch (e: ImmichException) {
                throw ConnectionFailure(
                    // 400: nobody of that name in Immich, and it does not add them by itself.
                    if (e.status in 400..403) ConnectionProblem.SSO_REFUSED else ConnectionProblem.REFUSED,
                    e,
                )
            } catch (e: IOException) {
                throw ConnectionFailure(ConnectionProblem.NOT_FOUND, e)
            }
        return keep(sso.origin, login, canTrash)
    }

    /** Leaves the session for a key that can do little. */
    private fun keep(
        origin: String,
        login: Login,
        canTrash: Boolean,
    ): Connection {
        val session = ImmichApi(origin, Credential.Session(login.accessToken))
        try {
            // Signing in again on this phone replaces its key instead of piling them up.
            val previous = session.apiKeys().filter { it.name == keyName }
            val key = session.createApiKey(keyName, if (canTrash) READ + CHANGE + EXTRA else READ)
            previous.forEach { session.deleteApiKey(it.id) }
            return Connection(origin, key.secret, login.userId, login.name.orEmpty(), canTrash)
        } catch (e: IOException) {
            throw ConnectionFailure(ConnectionProblem.REFUSED, e)
        } finally {
            closeQuietly(session)
        }
    }

    /**
     * With a key that the person made in Immich. It is left as it is, there and in what it may do: only checked, so
     * that a right that lacks is said now and not in the middle of the work.
     */
    fun connect(
        address: String,
        apiKey: String,
        canTrash: Boolean = false,
    ): Connection {
        val origin = findServer(address)
        if (canTrash && !hasTrash(origin)) throw ConnectionFailure(ConnectionProblem.TRASH_OFF)
        val api = ImmichApi(origin, Credential.ApiKey(apiKey.trim()))
        try {
            val missing = api.lacking(needed(canTrash))
            if (missing.isNotEmpty()) {
                throw ConnectionFailure(ConnectionProblem.MISSING_RIGHTS, missing = missing)
            }
            val user = api.me()
            return Connection(origin, apiKey.trim(), user.id, user.name, canTrash = api.lacking(CHANGE).isEmpty())
        } catch (e: ImmichException) {
            throw ConnectionFailure(
                if (e.status == 401) ConnectionProblem.WRONG_KEY else ConnectionProblem.REFUSED,
                e,
            )
        } catch (e: IllegalArgumentException) {
            // A line break inside what was pasted: no header may hold it.
            throw ConnectionFailure(ConnectionProblem.WRONG_KEY, e)
        } catch (e: IOException) {
            throw ConnectionFailure(ConnectionProblem.NOT_FOUND, e)
        }
    }

    /** The session expires by itself if the network drops right now: not worth failing the login. */
    private fun closeQuietly(session: ImmichApi) {
        try {
            session.logout()
        } catch (_: IOException) {
        }
    }

    private fun takesPasswords(origin: String) =
        try {
            ImmichApi(origin).features().passwordLogin
        } catch (_: IOException) {
            true
        }

    private fun hasTrash(origin: String) =
        try {
            ImmichApi(origin).trashDays() != null
        } catch (e: IOException) {
            throw ConnectionFailure(ConnectionProblem.NOT_FOUND, e)
        }

    private fun findServer(address: String): String {
        val candidates = ServerAddress.candidates(address)
        if (candidates.isEmpty()) throw ConnectionFailure(ConnectionProblem.BAD_ADDRESS)
        val failures = ArrayList<IOException>()
        for (origin in candidates) {
            val api = ImmichApi(origin)
            try {
                if (!api.ping()) continue
                if (api.version().major < MIN_VERSION) throw ConnectionFailure(ConnectionProblem.TOO_OLD)
                return origin
            } catch (e: IOException) {
                failures += e
            }
        }
        val isUnknown = failures.any(::isCertificate)
        val failure =
            ConnectionFailure(if (isUnknown) ConnectionProblem.UNKNOWN_CERTIFICATE else ConnectionProblem.NOT_FOUND)
        // One per address tried: the last one alone would often hide the real cause.
        failures.forEach(failure::addSuppressed)
        throw failure
    }

    /** Not any failure of https: a server without it, on the same port, fails there too. */
    private fun isCertificate(failure: IOException) =
        generateSequence<Throwable>(failure) { it.cause }
            // The second one is the name of another address, as Android tells it.
            .any { it is CertificateException || it is SSLPeerUnverifiedException }

    companion object {
        const val MIN_VERSION = 4

        /** Enough to look and to choose: with these, the server itself refuses any change. */
        val READ =
            listOf(
                "asset.read",
                "asset.view",
                "asset.statistics",
                "duplicate.read",
                "face.read",
                "album.read",
                "tag.read",
            )

        internal const val ALL = "all"

        /** What a key made by hand must allow: also to tell who it belongs to, as there is no login for that. */
        fun needed(canTrash: Boolean) = READ + "user.read" + if (canTrash) CHANGE else emptyList()

        /** Only once the person has turned the trash on. Immich has no right for the trash alone. */
        val CHANGE = listOf("asset.delete", "tag.create", "tag.asset", "albumAsset.create")

        /** To keep the figures in Immich, and to compare them in family. A key made by hand may do without. */
        val EXTRA = FigureNotes.RIGHTS + Family.RIGHTS
    }
}
