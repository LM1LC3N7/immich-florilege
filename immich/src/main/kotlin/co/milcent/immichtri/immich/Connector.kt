package co.milcent.immichtri.immich

import java.io.IOException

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
    TOO_OLD,
    WRONG_PASSWORD,
    PASSWORD_LOGIN_OFF,
    REFUSED,

    /** Asked to use the trash of a server that has none. */
    TRASH_OFF,

    /** Connected by a version that did not keep all that is needed now. */
    SIGN_IN_AGAIN,
}

class ConnectionFailure(
    val problem: ConnectionProblem,
    cause: Throwable? = null,
) : Exception(problem.name, cause)

/**
 * Signs in once with the usual Immich email and password, has the server create a key limited to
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
                        400, 401 -> ConnectionProblem.WRONG_PASSWORD

                        403 -> ConnectionProblem.PASSWORD_LOGIN_OFF

                        else -> ConnectionProblem.REFUSED
                    },
                    e,
                )
            } catch (e: IOException) {
                throw ConnectionFailure(ConnectionProblem.NOT_FOUND, e)
            }
        val session = ImmichApi(origin, Credential.Session(login.accessToken))
        try {
            // Signing in again on this phone replaces its key instead of piling them up.
            val previous = session.apiKeys().filter { it.name == keyName }
            val key = session.createApiKey(keyName, if (canTrash) READ + CHANGE else READ)
            previous.forEach { session.deleteApiKey(it.id) }
            return Connection(origin, key.secret, login.userId, login.name.orEmpty(), canTrash)
        } catch (e: IOException) {
            throw ConnectionFailure(ConnectionProblem.REFUSED, e)
        } finally {
            closeQuietly(session)
        }
    }

    /** The session expires by itself if the network drops right now: not worth failing the login. */
    private fun closeQuietly(session: ImmichApi) {
        try {
            session.logout()
        } catch (_: IOException) {
        }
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
        val failure = ConnectionFailure(ConnectionProblem.NOT_FOUND)
        for (origin in candidates) {
            val api = ImmichApi(origin)
            try {
                if (!api.ping()) continue
                if (api.version().major < MIN_VERSION) throw ConnectionFailure(ConnectionProblem.TOO_OLD)
                return origin
            } catch (e: IOException) {
                // One per address tried: the last one alone would often hide the real cause.
                failure.addSuppressed(e)
            }
        }
        throw failure
    }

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

        /** Only once the person has turned the trash on. Immich has no right for the trash alone. */
        val CHANGE = listOf("asset.delete", "tag.create", "tag.asset", "albumAsset.create")
    }
}
