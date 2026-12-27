package co.milcent.florilege.immich

import co.milcent.florilege.engine.Photo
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

    /**
     * One page of the photos of the timeline, those of a partner included, the latest first. The first page is short: it
     * comes fast. Those that carry the tag [without] are left out.
     */
    fun photos(
        cursor: String?,
        without: List<String> = emptyList(),
        selection: Selection? = null,
    ): AssetPage {
        val filter = filter(without, selection?.taken(), selection?.album?.id)
        val request = SearchRequest(cursor, size = if (cursor == null) 250 else 1000, filter = filter)
        return send("POST", "search/metadata", SearchRequest.serializer(), request, SearchResult.serializer()).assets
    }

    /** One page of what [filter] lets through, the latest first. */
    internal fun search(
        filter: SearchFilter,
        cursor: String?,
        size: Int,
    ): AssetPage {
        val request = SearchRequest(cursor, size, filter = filter)
        return send("POST", "search/metadata", SearchRequest.serializer(), request, SearchResult.serializer()).assets
    }

    /** Photos of the timeline that carry one of these tags, whatever put it there. */
    fun countTagged(tags: List<String>): Int =
        if (tags.isEmpty()) 0 else count(SearchFilter(tagIds = Among(any = tags), trashedAt = IsNull(true)))

    /** Photos of the timeline that show this person. */
    fun countPerson(id: String): Int =
        count(SearchFilter(personIds = Among(any = listOf(id)), trashedAt = IsNull(true)))

    internal fun count(filter: SearchFilter): Int =
        send(
            "POST",
            "search/statistics",
            StatisticsRequest.serializer(),
            StatisticsRequest(filter),
            Total.serializer(),
        ).total

    /** Who the key belongs to. */
    internal fun me(): User = get("users/me", User.serializer())

    /** The photos taken around a few random ones of [owner]: a dip into the whole library without listing it. */
    fun randomPhotos(
        owner: String,
        places: Int,
        size: Int,
        without: List<String> = emptyList(),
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
            val filter = filter(without, Taken(date.plus(6, ChronoUnit.HOURS).toString()))
            val request = SearchRequest(cursor = null, size = size, filter = filter)
            send("POST", "search/metadata", SearchRequest.serializer(), request, SearchResult.serializer()).assets.items
        }
    }

    private fun filter(
        without: List<String>,
        takenAt: Taken? = null,
        album: String? = null,
    ) = SearchFilter(
        takenAt = takenAt,
        tagIds = without.ifEmpty { null }?.let { Among(none = it) },
        albumIds = album?.let { Among(any = listOf(it)) },
    )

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
            val filter = SearchFilter(takenAt = Taken("${day.plusDays(1)}T00:00:00Z"))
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

    /** About 250 points wide. */
    fun thumbnail(assetId: String): ByteArray = request("GET", "assets/$assetId/thumbnail?size=thumbnail")

    fun asset(id: String): Asset = get("assets/$id", Asset.serializer())

    /** Immich gives the same answer for a photo that is gone and for one of somebody else. */
    fun assetOrNull(id: String): Asset? =
        try {
            asset(id)
        } catch (e: ImmichException) {
            if (e.status != 400 && e.status != 404) throw e
            null
        }

    fun albums(): List<Album> = get("albums", ListSerializer(Album.serializer()))

    /** Albums that hold this photo, those shared by others included. */
    fun albums(assetId: String): Set<String> =
        get("albums?assetId=$assetId", ListSerializer(AssetId.serializer())).mapTo(HashSet()) { it.id }

    /** Days during which a photo can be taken out of the trash; null when there is no trash. */
    fun trashDays(): Int? {
        if (!get("server/features", ServerFeatures.serializer()).trash) return null
        return get("server/config", ServerConfig.serializer()).trashDays.takeIf { it > 0 }
    }

    /** To the trash. This app never asks for more than that. */
    fun trash(ids: List<String>) = change("DELETE", "assets", TrashRequest.serializer(), TrashRequest(ids))

    fun restore(ids: List<String>) = change("POST", "trash/restore/assets", Ids.serializer(), Ids(ids))

    /** The tags that say "sorted", under the name of today or an older one: see [Trash.TAG]. */
    fun sortedTags(): List<String> =
        get("tags", ListSerializer(Tag.serializer())).filter { it.value in Trash.TAGS }.map { it.id }

    /** The tag of this name, made if it does not exist. */
    fun createTag(name: String): String =
        send("PUT", "tags", TagRequest.serializer(), TagRequest(listOf(name)), ListSerializer(Tag.serializer()))
            .first()
            .id

    fun tag(
        tag: String,
        ids: List<String>,
    ) = change("PUT", "tags/$tag/assets", Ids.serializer(), Ids(ids))

    fun untag(
        tag: String,
        ids: List<String>,
    ) = change("DELETE", "tags/$tag/assets", Ids.serializer(), Ids(ids))

    fun addToAlbum(
        album: String,
        ids: List<String>,
    ) = change("PUT", "albums/$album/assets", Ids.serializer(), Ids(ids))

    private fun <B> change(
        method: String,
        path: String,
        type: KSerializer<B>,
        body: B,
    ) {
        request(method, path, JSON.encodeToString(type, body).encodeToByteArray())
    }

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
