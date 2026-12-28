package co.milcent.florilege.immich

import java.net.URI
import java.net.URISyntaxException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** A sign in under way in the browser. Kept in memory only: [verifier] proves that the answer is for this app. */
class Sso internal constructor(
    internal val origin: String,
    /** To be opened in the browser. */
    val page: String,
    internal val state: String,
    internal val verifier: String,
) {
    /** One asked for here, that brings a code: not an old one, nor one made up by another app. */
    internal fun isAnswer(url: String): Boolean {
        val uri =
            try {
                URI(url)
            } catch (_: URISyntaxException) {
                return false
            }
        if (uri.scheme != SCHEME || uri.path != URI(RETURN).path) return false
        val values =
            uri.rawQuery
                .orEmpty()
                .split(
                    '&',
                ).associate { it.substringBefore('=') to it.substringAfter('=', "") }
        return values["state"] == state && !values["code"].isNullOrEmpty()
    }

    companion object {
        /**
         * Where the browser comes back: the address of the app of Immich, the only one that the service already accepts (and
         * that Immich replaces when its administrator chose another). The browser hands it over to who opened the page, so
         * that app does not get it, even on the same phone: see SsoTab.
         */
        internal const val RETURN = "app.immich:///oauth-callback"
        const val SCHEME = "app.immich"
    }
}

private val encoder = Base64.getUrlEncoder().withoutPadding()

internal fun random(): String = encoder.encodeToString(ByteArray(32).also(SecureRandom()::nextBytes))

/** Of RFC 7636, in its S256 form. */
internal fun challenge(verifier: String): String =
    encoder.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.encodeToByteArray()))
