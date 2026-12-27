package co.milcent.immichtri.immich

import co.milcent.immichtri.engine.FaceBox
import co.milcent.immichtri.engine.Photo
import co.milcent.immichtri.engine.ThumbHash
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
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
    val filter: SearchFilter = SearchFilter(),
)

@Serializable
internal class SearchFilter(
    val type: Equals = Equals("IMAGE"),
    val visibility: Equals = Equals("timeline"),
    val takenAt: Until? = null,
    val tagIds: NoneOf? = null,
)

@Serializable
internal class NoneOf(
    val none: List<String>,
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
internal class Until(
    val lte: String,
)

@Serializable
internal class RandomRequest(
    val size: Int,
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
    val assets: List<AssetId>,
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
    val isFavorite: Boolean = false,
    val isEdited: Boolean = false,
    val isTrashed: Boolean = false,
    val isOffline: Boolean = false,
    val stack: JsonElement = JsonNull,
    val exifInfo: Exif? = null,
) {
    /** One photo with an unreadable date must not stop all the others. */
    val hasDate: Boolean get() = runCatching { Instant.parse(localDateTime) }.isSuccess

    fun created(): Instant? = runCatching { Instant.parse(fileCreatedAt) }.getOrNull()

    fun toPhoto(serverGroup: String? = null): Photo {
        val exif = exifInfo ?: Exif()
        val w = width ?: exif.exifImageWidth ?: 0
        val h = height ?: exif.exifImageHeight ?: 0
        return Photo(
            id = id,
            fileName = originalFileName,
            takenAt = Instant.parse(localDateTime).toEpochMilli(),
            width = w,
            height = h,
            mimeType = originalMimeType ?: "",
            fileSize = exif.fileSizeInByte ?: 0,
            checksum = checksum,
            camera = listOfNotNull(exif.make, exif.model).joinToString(" ").ifBlank { null },
            latitude = exif.latitude,
            longitude = exif.longitude,
            focalLength = exif.focalLength,
            fNumber = exif.fNumber,
            exposureSeconds = exif.exposureTime?.let(::seconds),
            iso = exif.iso,
            isFavorite = isFavorite,
            rating = exif.rating,
            isEdited = isEdited,
            isStacked = stack != JsonNull,
            isPanorama = exif.projectionType != null || (h > 0 && w > 0 && maxOf(w, h) > 2.2 * minOf(w, h)),
            thumbHash = thumbhash?.let(::hash),
            serverGroup = serverGroup,
        )
    }

    private fun hash(text: String) = runCatching { Base64.getDecoder().decode(text) }.getOrNull()?.let(ThumbHash::parse)

    /** "1/120" or "0.5". */
    private fun seconds(text: String): Double? {
        val parts = text.split('/').map { it.trim().toDoubleOrNull() ?: return null }
        return if (parts.size == 2) (parts[0] / parts[1]).takeIf { it.isFinite() } else parts.singleOrNull()
    }
}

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
)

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
)

@Serializable
class TextLine(
    val text: String,
)
