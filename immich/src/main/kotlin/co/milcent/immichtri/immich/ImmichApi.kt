package co.milcent.immichtri.immich

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

/** Proves who is asking: the temporary session of the login, then the stored key. */
sealed class Credential(
    internal val header: String,
    internal val value: String,
) {
    class Session(
        token: String,
    ) : Credential("Authorization", "Bearer $token")

    class ApiKey(
        secret: String,
    ) : Credential("x-api-key", secret)
}

class ImmichException(
    val status: Int,
) : IOException("Immich answered $status")

/** The few calls of the Immich API that the app needs. Blocking: call it away from the main thread. */
class ImmichApi(
    private val origin: String,
    private val credential: Credential? = null,
) {
    fun ping(): Boolean = request("GET", "server/ping").decodeToString().contains("pong")

    fun version(): ServerVersion = get("server/version", ServerVersion.serializer())

    fun login(
        email: String,
        password: String,
    ): Login = send("POST", "auth/login", Credentials.serializer(), Credentials(email, password), Login.serializer())

    fun logout() {
        request("POST", "auth/logout")
    }

    fun apiKeys(): List<ApiKey> = get("api-keys", ListSerializer(ApiKey.serializer()))

    fun currentApiKey(): ApiKey = get("api-keys/me", ApiKey.serializer())

    fun createApiKey(
        name: String,
        permissions: List<String>,
    ): NewApiKey =
        send("POST", "api-keys", ApiKeyRequest.serializer(), ApiKeyRequest(name, permissions), NewApiKey.serializer())

    fun deleteApiKey(id: String) {
        request("DELETE", "api-keys/$id")
    }

    /** One page of the photos of the timeline. */
    fun photos(cursor: String?): AssetPage =
        send("POST", "search/metadata", SearchRequest.serializer(), SearchRequest(cursor), SearchResult.serializer())
            .assets

    fun duplicates(): List<DuplicateGroup> = get("duplicates", ListSerializer(DuplicateGroup.serializer()))

    fun faces(assetId: String): List<Face> = get("faces?id=$assetId", ListSerializer(Face.serializer()))

    fun text(assetId: String): List<TextLine> = get("assets/$assetId/ocr", ListSerializer(TextLine.serializer()))

    fun preview(assetId: String): ByteArray = request("GET", "assets/$assetId/thumbnail?size=preview")

    private fun <T> get(
        path: String,
        type: KSerializer<T>,
    ): T = decode(type, request("GET", path))

    private fun <B, T> send(
        method: String,
        path: String,
        bodyType: KSerializer<B>,
        body: B,
        type: KSerializer<T>,
    ): T = decode(type, request(method, path, JSON.encodeToString(bodyType, body).encodeToByteArray()))

    private fun <T> decode(
        type: KSerializer<T>,
        bytes: ByteArray,
    ): T =
        try {
            JSON.decodeFromString(type, bytes.decodeToString())
        } catch (e: SerializationException) {
            throw IOException("Unexpected answer from the server", e)
        }

    private fun request(
        method: String,
        path: String,
        body: ByteArray? = null,
    ): ByteArray {
        val connection = URI("$origin/api/$path").toURL().openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            // A redirect could carry the password or the key to another server.
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("Accept", "application/json, image/*")
            credential?.let { connection.setRequestProperty(it.header, it.value) }
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body) }
            }
            val status = connection.responseCode
            if (status !in 200..299) throw ImmichException(status)
            // Read to the end, not disconnected: the next picture reuses the connection.
            return connection.inputStream.use { it.readBytes() }
        } catch (e: IOException) {
            connection.disconnect()
            throw e
        }
    }

    private companion object {
        val JSON =
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
                explicitNulls = false
            }
    }
}
