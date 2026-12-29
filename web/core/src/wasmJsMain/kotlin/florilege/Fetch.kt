package co.milcent.florilege.immich

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.await
import java.io.IOException
import kotlin.js.Promise

/** One call to Immich, through the small server that gave the page: a browser lets no page talk to another one. */
internal suspend fun fetch(
    origin: String,
    credential: Credential?,
    method: String,
    path: String,
    body: ByteArray?,
): ByteArray {
    val answer =
        try {
            ask("$origin/api/$path", method, credential?.header, credential?.value, body?.toJs())
                .await<Answer>()
        } catch (e: Throwable) {
            // Cancelled is not lost.
            if (e is CancellationException) throw e
            throw IOException("No answer", e)
        }
    if (answer.status !in 200..299) throw ImmichException(answer.status)
    return answer.bytes.toBytes()
}

private external interface Answer : JsAny {
    val status: Int
    val bytes: JsAny
}

// A redirect could carry the password or the key to another server: never followed.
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
            // No photo is written on the phone, and no session is left there.
            const quiet = { cache: "no-store", credentials: "omit", referrerPolicy: "no-referrer" };
            const options = { method, headers, body, signal, redirect: "error", ...quiet };
            return fetch(url, options).then(async (it) => ({ status: it.status, bytes: await it.arrayBuffer() }));
        }""",
    )
