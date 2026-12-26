package co.milcent.immichtri.immich

import co.milcent.immichtri.engine.Photo
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.random.Random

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

    /** One page of the photos of the timeline, those of a partner included, the latest first. The first page is short: it comes fast. */
    fun photos(cursor: String?): AssetPage {
        val request = SearchRequest(cursor, size = if (cursor == null) 250 else 1000)
        return send("POST", "search/metadata", SearchRequest.serializer(), request, SearchResult.serializer()).assets
    }

    /** The photos taken around a few random ones of [owner]: a dip into the whole library without listing it. */
    fun randomPhotos(
        owner: String,
        places: Int,
        size: Int,
    ): List<List<Asset>> {
        val picked =
            send(
                "POST",
                "search/random",
                RandomRequest.serializer(),
                RandomRequest(places * 10),
                ListSerializer(Asset.serializer()),
            )
        return picked.filter { it.ownerId == owner }.take(places).mapNotNull { it.created() }.map { date ->
            // A few hours later than the photo, to have what comes just after it too.
            val filter = SearchFilter(takenAt = Until(date.plus(6, ChronoUnit.HOURS).toString()))
            val request = SearchRequest(cursor = null, size = size, filter = filter)
            send("POST", "search/metadata", SearchRequest.serializer(), request, SearchResult.serializer()).assets.items
        }
    }

    /**
     * A photo of [owner] taken around this day of an earlier year, else any old one, else null. Only what
     * comes from a camera: a received image or a screenshot is no memory.
     */
    fun memory(
        owner: String,
        today: LocalDate,
        random: Random = Random.Default,
    ): Photo? {
        fun List<Asset>.memories(until: LocalDate) =
            filter { it.ownerId == owner && !it.isTrashed && !it.isOffline && it.hasDate }
                .map { it.toPhoto() }
                .filter { it.camera != null && it.takenAt < until.plusDays(1).toEpochDay() * DAY }
        for (years in (1..MEMORY_YEARS).shuffled(random)) {
            val day = today.minusYears(years.toLong())
            val filter = SearchFilter(takenAt = Until("${day.plusDays(1)}T00:00:00Z"))
            val request = SearchRequest(cursor = null, size = 50, filter = filter)
            val found =
                send("POST", "search/metadata", SearchRequest.serializer(), request, SearchResult.serializer())
                    .assets.items
                    .memories(day)
            val near = found.filter { it.takenAt >= day.minusDays(3).toEpochDay() * DAY }
            if (near.isNotEmpty()) return near.filter { it.isFavorite }.ifEmpty { near }.random(random)
        }
        return send(
            "POST",
            "search/random",
            RandomRequest.serializer(),
            RandomRequest(50),
            ListSerializer(Asset.serializer()),
        ).memories(today.minusYears(1)).firstOrNull()
    }

    fun count(): LibraryCount = get("assets/statistics?visibility=timeline&isTrashed=false", LibraryCount.serializer())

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
        } catch (e: IllegalArgumentException) {
            throw IOException("Unexpected answer from the server", e)
        }

    /** Reading again changes nothing: a weak Wi-Fi or a busy server gets two more chances. */
    private fun request(
        method: String,
        path: String,
        body: ByteArray? = null,
    ): ByteArray {
        val tries = if (method == "GET" || path.startsWith("search/")) RESTS.size else 0
        for (n in 0 until tries) {
            try {
                return once(method, path, body)
            } catch (e: IOException) {
                if (e is ImmichException && e.status !in BUSY) throw e
                Thread.sleep(RESTS[n])
            }
        }
        return once(method, path, body)
    }

    private fun once(
        method: String,
        path: String,
        body: ByteArray?,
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
        init {
            // Kept open for reuse; the default of 5 would mean a new handshake for many of the previews.
            System.setProperty("http.maxConnections", "8")
        }

        /** Before each new try, in milliseconds. */
        val RESTS = listOf(500L, 2_000L)

        /** Too many requests, or a proxy that waits for Immich. */
        val BUSY = setOf(429, 502, 503, 504)

        const val MEMORY_YEARS = 12
        const val DAY = 24 * 3_600_000L

        val JSON =
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
                explicitNulls = false
            }
    }
}
