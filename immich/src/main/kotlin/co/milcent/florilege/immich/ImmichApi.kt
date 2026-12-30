package co.milcent.florilege.immich

import co.milcent.florilege.engine.Photo
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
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
) : IOException("Immich answered $status") {
    /** Too many requests, or a proxy that waits for Immich: worth another try. */
    val isPassing: Boolean get() = status in setOf(429, 502, 503, 504)
}

/** The few calls of the Immich API that the app needs. Blocking: call it away from the main thread. */
class ImmichApi(
    internal val origin: String,
    internal val credential: Credential? = null,
) {
    fun ping(): Boolean = request("GET", "server/ping").decodeToString().contains("pong")

    fun version(): ServerVersion = get("server/version", ServerVersion.serializer())

    fun login(
        email: String,
        password: String,
    ): Login = send("POST", "auth/login", Credentials.serializer(), Credentials(email, password), Login.serializer())

    internal fun features(): ServerFeatures = get("server/features", ServerFeatures.serializer())

    internal fun ssoPage(request: SsoRequest): String =
        send("POST", "oauth/authorize", SsoRequest.serializer(), request, SsoPage.serializer()).url

    internal fun loginWithSso(answer: SsoAnswer): Login =
        send("POST", "oauth/callback", SsoAnswer.serializer(), answer, Login.serializer())

    fun logout() {
        request("POST", "auth/logout")
    }

    fun apiKeys(): List<ApiKey> = get("api-keys", ListSerializer(ApiKey.serializer()))

    /** Which of [needed] the key in use lacks. */
    fun lacking(needed: List<String>): List<String> {
        val rights = currentApiKey().permissions.toSet()
        return if (Connector.ALL in rights) emptyList() else needed.filter { it !in rights }
    }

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

    /** One page of what [filter] lets through, the latest first unless [order] says otherwise. */
    internal fun search(
        filter: SearchFilter,
        cursor: String?,
        size: Int,
        order: SearchOrder? = null,
    ): AssetPage {
        val request = SearchRequest(cursor, size, filter = filter, orderBy = order)
        return send("POST", "search/metadata", SearchRequest.serializer(), request, SearchResult.serializer()).assets
    }

    /**
     * One page of the photos that [filter] lets through, those nearest to the meaning of [query] first. The answer says
     * nothing of how near they are: see [Reminders].
     */
    internal fun smart(
        query: String,
        filter: SearchFilter,
        cursor: String?,
        size: Int,
    ): AssetPage {
        val request = SmartRequest(query, cursor, size, filter)
        return send("POST", "search/smart", SmartRequest.serializer(), request, SearchResult.serializer()).assets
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

    /** Any photos of the library, those of a partner included. */
    fun randomPhotos(size: Int): List<Asset> = randomPhotos(size, SearchFilter())

    private fun randomPhotos(
        size: Int,
        filter: SearchFilter,
    ): List<Asset> =
        send(
            "POST",
            "search/random",
            RandomRequest.serializer(),
            RandomRequest(size, filter = filter),
            ListSerializer(Asset.serializer()),
        )

    /** The last [size] photos taken until this moment: a dip into the whole library without listing it. */
    fun photosUntil(
        date: Instant,
        size: Int,
        without: List<String> = emptyList(),
    ): List<Asset> = search(filter(without, Taken(date.toString())), cursor = null, size).items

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
        isOut: (String) -> Boolean = { false },
    ): Photo? {
        fun List<Asset>.memories(until: LocalDate) =
            filter { it.ownerId == owner && !it.isTrashed && !it.isOffline && it.hasDate && !isOut(it.id) }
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
        return randomPhotos(50).memories(today.minusYears(1)).firstOrNull()
    }

    /**
     * Some photos of [owner] taken in the month of [today], for [years] of the past years; nothing when there are not as
     * many. One request to know the years, then one for each. Only what comes from a camera, as for [memory].
     */
    fun sameMonth(
        owner: String,
        today: LocalDate,
        years: Int,
        random: Random = Random.Default,
        isOut: (String) -> Boolean = { false },
    ): Map<Int, List<Photo>> {
        val now = YearMonth.from(today)
        val past = months().keys.filter { it.month == now.month && it < now }
        if (past.size < years) return emptyMap()
        val found = LinkedHashMap<Int, List<Photo>>()
        // A few more: a year may hold nothing but videos, or photos that are still to be sorted.
        for (month in past.shuffled(random).take(years + MORE_YEARS)) {
            // Immich compares the real time, the month is the one of the place: a day more on each side.
            val from = month.atDay(1).minusDays(1)
            val to = month.atEndOfMonth().plusDays(2)
            val filter =
                SearchFilter(
                    takenAt = Taken(lte = "${to}T00:00:00Z", gte = "${from}T00:00:00Z"),
                    trashedAt = IsNull(true),
                    make = IsNull(false),
                )
            val photos =
                randomPhotos(MONTH_PHOTOS, filter)
                    .filter { it.ownerId == owner && !it.isTrashed && !it.isOffline && it.hasDate && !isOut(it.id) }
                    .map { it.toPhoto() }
                    .filter { it.camera != null && YearMonth.from(it.day) == month }
            if (photos.isNotEmpty()) found[month.year] = photos
            if (found.size == years) return found
        }
        return emptyMap()
    }

    /** Where a photo was taken, as Immich knows it: the town, then the country. */
    fun place(id: String): String? =
        asset(id)
            .exifInfo
            ?.let { listOfNotNull(it.city, it.country) }
            ?.filter { it.isNotBlank() }
            ?.joinToString(", ")
            ?.ifEmpty { null }

    fun count(): LibraryCount = get("assets/statistics?visibility=timeline&isTrashed=false", LibraryCount.serializer())

    /** What Immich takes for one photo, by its own model: few of the photos taken again by hand, and sometimes wrong. */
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

    /** Photos and videos of the person, by year. */
    fun years(): Map<Int, Int> =
        months().entries.groupBy({ it.key.year }, { it.value }).mapValues { (_, counts) -> counts.sum() }

    fun months(): Map<YearMonth, Int> =
        get("timeline/buckets?visibility=timeline&isTrashed=false", ListSerializer(Month.serializer()))
            .mapNotNull { month ->
                runCatching { YearMonth.parse(month.first.take(7)) }.getOrNull()?.let { it to month.count }
            }.toMap()

    fun albums(): List<Album> = get("albums", ListSerializer(Album.serializer()))

    /** Albums that hold this photo, those shared by others included. */
    fun albums(assetId: String): Set<String> =
        get("albums?assetId=$assetId", ListSerializer(AssetId.serializer())).mapTo(HashSet()) { it.id }

    /** The same, as the person calls them. */
    fun albumNames(assetId: String): List<String> =
        get("albums?assetId=$assetId", ListSerializer(Album.serializer())).map { it.name }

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

    /** The oldest photos that carry the tag of the app, whatever put it there. */
    internal fun oldestSorted(size: Int): List<String> {
        val tags = sortedTags().ifEmpty { return emptyList() }
        val filter = SearchFilter(tagIds = Among(any = tags), trashedAt = IsNull(true))
        val request = SearchRequest(cursor = null, size, filter = filter, orderBy = SearchOrder("asc"))
        return send("POST", "search/metadata", SearchRequest.serializer(), request, SearchResult.serializer())
            .assets.items
            .map { it.id }
    }

    internal fun metadata(id: String): List<Metadata> =
        get("assets/$id/metadata", ListSerializer(Metadata.serializer()))

    internal fun setMetadata(
        id: String,
        values: Map<String, JsonObject>,
    ) = change(
        "PUT",
        "assets/$id/metadata",
        MetadataItems.serializer(),
        MetadataItems(values.map { (key, value) -> MetadataItem(key, value) }),
    )

    internal fun removeMetadata(
        id: String,
        key: String,
    ) {
        request("DELETE", "assets/$id/metadata/$key")
    }

    /** Where a comment can be left for others to see. */
    fun sharedAlbums(): List<SharedAlbum> =
        get("albums", ListSerializer(AlbumPeople.serializer()))
            // Shared by a link alone, there is nobody else in it.
            .filter { it.shared && it.isActivityEnabled && it.albumUsers.size > 1 }
            .map { SharedAlbum(it.id, it.albumName, it.albumUsers.size) }

    internal fun comments(album: String): List<Comment> =
        get("activities?albumId=$album&type=comment&level=album", ListSerializer(Comment.serializer()))

    internal fun comment(
        album: String,
        text: String,
    ) = change("POST", "activities", NewComment.serializer(), NewComment(album, text))

    internal fun removeComment(id: String) {
        request("DELETE", "activities/$id")
    }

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
                if (e is ImmichException && !e.isPassing) throw e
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

        const val MEMORY_YEARS = 12

        /** Of one month, chosen by the server: enough to replace those that are left out. */
        const val MONTH_PHOTOS = 20
        const val MORE_YEARS = 2
        const val DAY = 24 * 3_600_000L

        val JSON =
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
                explicitNulls = false
            }
    }
}
