package co.milcent.florilege.immich

import co.milcent.florilege.engine.FaceBox
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.engine.ThumbHash
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import java.time.Instant
import java.util.Base64

@Serializable
data class ServerVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
)

@Serializable
internal class Credentials(
    val email: String,
    val password: String,
)

@Serializable
internal class SsoRequest(
    val redirectUri: String,
    val state: String,
    val codeChallenge: String,
)

@Serializable
internal class SsoPage(
    val url: String,
)

@Serializable
internal class SsoAnswer(
    val url: String,
    val state: String,
    val codeVerifier: String,
)

@Serializable
class Login(
    val accessToken: String,
    val userId: String,
    val name: String? = null,
)

@Serializable
data class ApiKey(
    val id: String,
    val name: String,
    val permissions: List<String> = emptyList(),
)

@Serializable
internal class ApiKeyRequest(
    val name: String,
    val permissions: List<String>,
)

@Serializable
class NewApiKey(
    val id: String,
    val secret: String,
)

@Serializable
internal class SearchRequest(
    val cursor: String?,
    val size: Int,
    val withExif: Boolean = true,
    /** A stack was made by hand and stays whole. Asked here, as a search never says what is in one. */
    val withStacked: Boolean = false,
    val filter: SearchFilter = SearchFilter(),
    /** The latest first when it is not said. */
    val orderBy: SearchOrder? = null,
)

@Serializable
internal class SearchOrder(
    val direction: String,
    val field: String = "fileCreatedAt",
)

/** What an app wrote about a photo. Its keys are its own. */
@Serializable
internal class Metadata(
    val key: String,
    val value: JsonObject,
    val updatedAt: String = "",
)

@Serializable
internal class MetadataItem(
    val key: String,
    val value: JsonObject,
)

@Serializable
internal class MetadataItems(
    val items: List<MetadataItem>,
)

/** Under an album that several people see. */
@Serializable
internal class Comment(
    val id: String,
    val createdAt: String,
    val user: User,
    val comment: String? = null,
)

@Serializable
internal class NewComment(
    val albumId: String,
    val comment: String,
    val type: String = "comment",
)

@Serializable
internal class AlbumPeople(
    val id: String,
    val albumName: String,
    val shared: Boolean = false,
    val isActivityEnabled: Boolean = false,
    val albumUsers: List<JsonObject> = emptyList(),
)

/** Words, or rather their meaning: Immich answers with the nearest photos first, whether they are near or not. */
@Serializable
internal class SmartRequest(
    val query: String,
    val cursor: String?,
    val size: Int,
    val filter: SearchFilter,
    val withExif: Boolean = true,
    /** Of [query]. Most models only know English well; some need to be told. */
    val language: String = "en",
)

@Serializable
internal data class SearchFilter(
    val type: Equals = Equals("IMAGE"),
    val visibility: Equals = Equals("timeline"),
    val takenAt: Taken? = null,
    val tagIds: Among? = null,
    val personIds: Among? = null,
    val albumIds: Among? = null,
    val trashedAt: IsNull? = null,
    val isFavorite: Is? = null,
    val hasAlbums: Is? = null,
    val hasPeople: Is? = null,
    val make: IsNull? = null,
    val fileSizeInBytes: Within? = null,
    /** At least one of these must hold too. */
    val or: List<SearchBranch>? = null,
)

@Serializable
internal class SearchBranch(
    val originalFileName: Pattern? = null,
    val ocr: Matches? = null,
    val id: Equals? = null,
)

@Serializable
internal class Among(
    val any: List<String>? = null,
    val none: List<String>? = null,
)

@Serializable
internal class Is(
    val eq: Boolean,
)

/** Null is a value here: it must be written, unlike the parts of the filter that are not used. */
@Serializable(with = IsNullSerializer::class)
internal class IsNull(
    val yes: Boolean,
)

internal object IsNullSerializer : KSerializer<IsNull> {
    override val descriptor = JsonObject.serializer().descriptor

    override fun serialize(
        encoder: Encoder,
        value: IsNull,
    ) = encoder.encodeSerializableValue(
        JsonObject.serializer(),
        JsonObject(mapOf((if (value.yes) "eq" else "ne") to JsonNull)),
    )

    override fun deserialize(decoder: Decoder) = throw SerializationException("Only sent")
}

@Serializable
internal class Within(
    val gte: Long? = null,
    val lt: Long,
)

@Serializable
internal class Pattern(
    val like: String? = null,
    val startsWith: String? = null,
    val endsWith: String? = null,
)

@Serializable
internal class Matches(
    val matches: String,
)

@Serializable
internal class StatisticsRequest(
    val filter: SearchFilter,
)

@Serializable
internal class Total(
    val total: Int,
)

@Serializable
internal class User(
    val id: String,
    val name: String = "",
)

@Serializable
internal class Ids(
    val ids: List<String>,
)

/** [force] would delete for good: always said, never true. */
@Serializable
internal class TrashRequest(
    val ids: List<String>,
    val force: Boolean = false,
)

@Serializable
internal class TagRequest(
    val tags: List<String>,
)

@Serializable
class Tag(
    val id: String,
    val value: String,
)

@Serializable
internal class ServerFeatures(
    val trash: Boolean = false,
    val oauth: Boolean = false,
    val passwordLogin: Boolean = true,
    val smartSearch: Boolean = false,
    val ocr: Boolean = false,
)

@Serializable
internal class ServerConfig(
    val trashDays: Int = 0,
)

/** What the user owns, without what others share. */
@Serializable
data class LibraryCount(
    val images: Int,
    val videos: Int,
)

@Serializable
internal class Taken(
    val lte: String? = null,
    val gte: String? = null,
)

@Serializable
internal class RandomRequest(
    val size: Int,
    /** Without it nothing tells a photo from a received image. */
    val withExif: Boolean = true,
    val withStacked: Boolean = false,
    val filter: SearchFilter = SearchFilter(),
)

@Serializable
internal class Equals(
    val eq: String,
)

@Serializable
internal class SearchResult(
    val assets: AssetPage,
)

@Serializable
class AssetPage(
    val items: List<Asset>,
    val nextCursor: String? = null,
)

@Serializable
class DuplicateGroup(
    val duplicateId: String,
    val assets: List<Asset>,
)

@Serializable
class AssetId(
    val id: String,
)

@Serializable
class Asset(
    val id: String,
    val ownerId: String,
    val originalFileName: String,
    val originalMimeType: String? = null,
    val localDateTime: String,
    val fileCreatedAt: String? = null,
    val checksum: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val thumbhash: String? = null,
    /** In milliseconds; null for a still picture. */
    val duration: Long? = null,
    val isFavorite: Boolean = false,
    val isEdited: Boolean = false,
    val isTrashed: Boolean = false,
    val isOffline: Boolean = false,
    /** Only told by [ImmichApi.asset], never by a search. */
    val stack: JsonElement = JsonNull,
    /** The same for the photos that Immich takes for one. */
    val duplicateId: String? = null,
    /** Only among the [DuplicateGroup]. */
    val tags: List<Tag> = emptyList(),
    val exifInfo: Exif? = null,
) {
    /** One photo with an unreadable date must not stop all the others. */
    val hasDate: Boolean get() = runCatching { Instant.parse(localDateTime) }.isSuccess

    /** The clock on the wall where it was taken, as if it was in UTC. */
    fun takenAt(): Long = Instant.parse(localDateTime).toEpochMilli()

    fun created(): Instant? = runCatching { Instant.parse(fileCreatedAt) }.getOrNull()

    fun toPhoto(): Photo {
        val exif = exifInfo ?: Exif()
        val w = width ?: exif.exifImageWidth ?: 0
        val h = height ?: exif.exifImageHeight ?: 0
        return Photo(
            id = id,
            fileName = originalFileName,
            takenAt = takenAt(),
            width = w,
            height = h,
            // A few values for the whole library: once each in memory, not 100 000 times.
            mimeType = originalMimeType.orEmpty().intern(),
            fileSize = exif.fileSizeInByte ?: 0,
            camera = listOfNotNull(exif.make, exif.model).joinToString(" ").ifBlank { null }?.intern(),
            latitude = exif.latitude,
            longitude = exif.longitude,
            focalLength = exif.focalLength,
            fNumber = exif.fNumber,
            exposureSeconds = exif.exposureTime?.let(::seconds),
            iso = exif.iso,
            isFavorite = isFavorite,
            rating = exif.rating,
            isEdited = isEdited,
            hasCaption = exif.hasCaption,
            isStacked = stack != JsonNull,
            isPanorama = exif.projectionType != null || (h > 0 && w > 0 && maxOf(w, h) > 2.2 * minOf(w, h)),
            thumbHash = thumbhash?.let(::hash),
            serverGroup = duplicateId,
            duration = duration ?: 0,
        )
    }

    private fun hash(text: String) = runCatching { Base64.getDecoder().decode(text) }.getOrNull()?.let(ThumbHash::parse)

    /** "1/120" or "0.5". */
    private fun seconds(text: String): Double? {
        val parts = text.split('/').map { it.trim().toDoubleOrNull() ?: return null }
        return if (parts.size == 2) (parts[0] / parts[1]).takeIf { it.isFinite() } else parts.singleOrNull()
    }
}

/** A missing one only keeps a photo too many. */
private val FACTORY_WORDS =
    setOf(
        "OLYMPUS DIGITAL CAMERA",
        "MINOLTA DIGITAL CAMERA",
        "KONICA MINOLTA DIGITAL CAMERA",
        "SAMSUNG DIGITAL CAMERA",
        "SAMSUNG",
        "SONY DSC",
        "DIGITAL CAMERA",
        "EXIF_JPEG_PICTURE",
        // Modes of the Huawei and Honor phones.
        "COF",
        "DAV",
        "HDR",
        "MDE",
        "NOR",
        "OZNOR",
        "SDR",
    )

@Serializable
class Exif(
    val make: String? = null,
    val model: String? = null,
    val exifImageWidth: Int? = null,
    val exifImageHeight: Int? = null,
    val fileSizeInByte: Long? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val focalLength: Double? = null,
    val fNumber: Double? = null,
    val exposureTime: String? = null,
    val iso: Int? = null,
    val rating: Int? = null,
    val projectionType: String? = null,
    val description: String? = null,
    val city: String? = null,
    val country: String? = null,
) {
    /** Immich also takes for a description what some cameras write in each file. */
    val hasCaption: Boolean
        get() = !description.isNullOrBlank() && description.trim().uppercase() !in FACTORY_WORDS
}

@Serializable
class Face(
    val boundingBoxX1: Int,
    val boundingBoxY1: Int,
    val boundingBoxX2: Int,
    val boundingBoxY2: Int,
    val imageWidth: Int,
    val imageHeight: Int,
    val person: Person? = null,
) {
    fun toBox(): FaceBox? {
        if (imageWidth <= 0 || imageHeight <= 0) return null
        return FaceBox(
            boundingBoxX1.toDouble() / imageWidth,
            boundingBoxY1.toDouble() / imageHeight,
            boundingBoxX2.toDouble() / imageWidth,
            boundingBoxY2.toDouble() / imageHeight,
            person?.id,
        )
    }
}

@Serializable
class Person(
    val id: String,
    val name: String? = null,
)

@Serializable
class TextLine(
    val text: String,
)
