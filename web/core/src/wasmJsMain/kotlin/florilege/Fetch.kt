package co.milcent.florilege.immich

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.await
import java.io.IOException
import kotlin.js.Promise

/** What stands in front of the page, when it does: the login of the home, whose session ends after some hours. */
object Door {
    /** Told at each call that it stopped: only opening the page again goes through the login. */
    var onClosed: () -> Unit = {}

    /** False once the page is open elsewhere too: what this one knows is old, and could undo what the other one did. */
    var canChange: () -> Boolean = { true }
}

/**
 * One call to Immich, through the small server that gave the page: a browser lets no page talk to another one. Or straight to
 * it, when whoever installed it allowed the site of the page (docs/web.md).
 */
internal suspend fun fetch(
    origin: String,
    credential: Credential?,
    method: String,
    path: String,
    body: ByteArray?,
): ByteArray {
    if (method in CHANGES || path.startsWith("trash/")) {
        if (!Door.canChange()) throw CancellationException("Open elsewhere")
    }
    val answer =
        try {
            ask("$origin/api/$path", method, credential?.header, credential?.value, body?.toJs())
                .await<Answer>()
        } catch (e: Throwable) {
            // Cancelled is not lost.
            if (e is CancellationException) throw e
            throw IOException("No answer", e)
        }
    // Something in between answered: its refusals say nothing of the key, which stays.
    if (!answer.isImmich) {
        if (answer.isBeside && answer.status in CLOSED) Door.onClosed()
        throw IOException("Not an answer of Immich")
    }
    if (answer.status !in 200..299) throw ImmichException(answer.status)
    return answer.bytes.toBytes()
}

private val CHANGES = setOf("PUT", "DELETE")

/** 0: sent elsewhere, to the page of the login. */
private val CLOSED = setOf(0, 401, 403)

private external interface Answer : JsAny {
    val status: Int
    val isBeside: Boolean
    val isImmich: Boolean
    val bytes: JsAny
}

// A redirect could carry the password or the key to another server: never followed, only told by a status of 0.
private fun ask(
    url: String,
    method: String,
    header: String?,
    value: String?,
    body: JsAny?,
): Promise<Answer> =
    js(
        """{
            const headers = { Accept: "application/json, image/*" };
            if (header) headers[header] = value;
            if (body) headers["Content-Type"] = "application/json";
            const signal = AbortSignal.timeout ? AbortSignal.timeout(30000) : undefined;
            // No photo is written on the phone. The cookies are those of a login in front of the page: Immich never gets them.
            const quiet = { cache: "no-store", credentials: "same-origin", referrerPolicy: "no-referrer" };
            const options = { method, headers, body, signal, redirect: "manual", ...quiet };
            return fetch(url, options).then(async (it) => {
                const isBeside = url.startsWith(self.location.origin + "/");
                const isImmich = isBeside ? it.headers.has("X-Florilege") : it.status > 0;
                return { status: it.status, isBeside, isImmich, bytes: await it.arrayBuffer() };
            });
        }""",
    )
