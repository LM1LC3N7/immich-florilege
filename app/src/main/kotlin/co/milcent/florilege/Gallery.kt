// The one of Android is enough to read (minSdk 31), without one more library.
@file:SuppressLint("ExifInterface")

package co.milcent.florilege

import android.Manifest.permission.ACCESS_MEDIA_LOCATION
import android.Manifest.permission.READ_EXTERNAL_STORAGE
import android.Manifest.permission.READ_MEDIA_IMAGES
import android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
import android.annotation.SuppressLint
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import androidx.core.net.toUri
import co.milcent.florilege.engine.Photo
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest
import java.util.TimeZone
import kotlin.math.roundToInt

/** A photo of the phone; its identifier is the address that Android gives it. */
class PhonePhoto(
    val photo: Photo,
    /** The folder it is in, which stands for an album. */
    val folder: String = "",
    val folderName: String = "",
    val isTrashed: Boolean = false,
)

/** The photos of the phone itself. */
interface Gallery {
    /** All of them can be read: with only a few chosen ones, most copies would be missed. */
    val canRead: Boolean

    /** Android lets the app move photos to its trash without asking each time. */
    val canManage: Boolean

    /** The photos out of the trash, the latest first. */
    @Throws(IOException::class)
    fun all(): List<PhonePhoto>

    /** Those of [ids] that still exist, in the trash or out of it. */
    @Throws(IOException::class)
    fun get(ids: Collection<String>): Map<String, PhonePhoto>

    /** With what only the file tells: the lens, the place. */
    fun detailed(photo: Photo): Photo

    /** Upright, its short side [side] points long at most; null when it cannot be read. */
    @Throws(IOException::class)
    fun picture(
        id: String,
        side: Int,
    ): Bitmap?

    /** Identifiers of the photos of [size] bytes, in the trash of the phone or out of it. */
    fun find(
        size: Long,
        inTrash: Boolean,
    ): List<String>

    /** SHA-1 of the whole file, as Immich computes it; null when it cannot be read. */
    fun sha1(photo: String): ByteArray?

    /** What Android must be asked to put [photos] in its trash, where they stay 30 days, or to take them out. */
    fun request(
        photos: List<String>,
        toTrash: Boolean,
    ): IntentSender
}

class PhoneGallery(
    private val context: Context,
) : Gallery {
    private val resolver: ContentResolver get() = context.contentResolver

    override val canRead: Boolean
        get() = isGranted(if (Build.VERSION.SDK_INT >= 33) READ_MEDIA_IMAGES else READ_EXTERNAL_STORAGE)

    override val canManage: Boolean get() = MediaStore.canManageMedia(context)

    override fun find(
        size: Long,
        inTrash: Boolean,
    ): List<String> {
        val query =
            Bundle().apply {
                putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "${MediaStore.MediaColumns.SIZE} = ?")
                putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf(size.toString()))
                val match = if (inTrash) MediaStore.MATCH_ONLY else MediaStore.MATCH_EXCLUDE
                putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, match)
            }
        val id = arrayOf(MediaStore.MediaColumns._ID)
        return resolver.query(IMAGES, id, query, null)?.use { rows ->
            buildList { while (rows.moveToNext()) add(ContentUris.withAppendedId(IMAGES, rows.getLong(0)).toString()) }
        } ?: emptyList()
    }

    override fun sha1(photo: String): ByteArray? =
        try {
            resolver.openInputStream(original(photo))?.use { input ->
                val digest = MessageDigest.getInstance("SHA-1")
                val buffer = ByteArray(1 shl 16)
                generateSequence { input.read(buffer).takeIf { it >= 0 } }.forEach { digest.update(buffer, 0, it) }
                digest.digest()
            }
        } catch (e: IOException) {
            unread(e)
        } catch (e: SecurityException) {
            unread(e)
        } catch (e: UnsupportedOperationException) {
            unread(e)
        }

    /** Without this, Android hides the place where the photo was taken: it would be another file. */
    private fun original(photo: String): Uri =
        photo.toUri().let { if (isGranted(ACCESS_MEDIA_LOCATION)) MediaStore.setRequireOriginal(it) else it }

    override fun all(): List<PhonePhoto> = read(null, MediaStore.MATCH_EXCLUDE).sortedByDescending { it.photo.takenAt }

    override fun get(ids: Collection<String>): Map<String, PhonePhoto> =
        ids
            .mapNotNull { it.substringAfterLast('/').toLongOrNull() }
            // SQLite refuses a sentence that is too long.
            .chunked(500)
            .flatMap { some ->
                read("${MediaStore.MediaColumns._ID} IN (${some.joinToString()})", MediaStore.MATCH_INCLUDE)
            }.associateBy { it.photo.id }

    private fun read(
        selection: String?,
        trash: Int,
    ): List<PhonePhoto> {
        // With only a few photos, the others would look like they are gone.
        if (!canRead) throw IOException("The photos of the phone are not allowed")
        val query =
            Bundle().apply {
                selection?.let { putString(ContentResolver.QUERY_ARG_SQL_SELECTION, it) }
                putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, trash)
            }
        val rows = resolver.query(IMAGES, COLUMNS, query, null) ?: throw IOException("No answer from the phone")
        return rows.use { buildList { while (it.moveToNext()) photo(it)?.let(::add) } }
    }

    private fun photo(row: Cursor): PhonePhoto? {
        fun text(column: String) = row.getString(row.getColumnIndexOrThrow(column))

        fun number(column: String) =
            row.getColumnIndexOrThrow(column).let { if (row.isNull(it)) null else row.getLong(it) }
        val size = number(MediaStore.MediaColumns.SIZE) ?: 0
        // A received picture says nothing of when it was taken: when it came is the nearest.
        val time =
            number(MediaStore.MediaColumns.DATE_TAKEN)?.takeIf { it > 0 }
                ?: number(MediaStore.MediaColumns.DATE_MODIFIED)?.takeIf { it > 0 }?.let { it * 1000 }
        if (time == null || size == 0L) return null
        val isTurned = (number(MediaStore.MediaColumns.ORIENTATION) ?: 0) % 180 != 0L
        val w = number(MediaStore.MediaColumns.WIDTH)?.toInt() ?: 0
        val h = number(MediaStore.MediaColumns.HEIGHT)?.toInt() ?: 0
        val exposure = text(MediaStore.Images.ImageColumns.EXPOSURE_TIME)?.let(::seconds)
        val isTaken = exposure != null || text(MediaStore.MediaColumns.RELATIVE_PATH).orEmpty().startsWith(CAMERA)
        return PhonePhoto(
            Photo(
                id = ContentUris.withAppendedId(IMAGES, row.getLong(0)).toString(),
                fileName = text(MediaStore.MediaColumns.DISPLAY_NAME).orEmpty(),
                // As in Immich: the time that the clocks showed.
                takenAt = time + TimeZone.getDefault().getOffset(time),
                width = if (isTurned) h else w,
                height = if (isTurned) w else h,
                mimeType = text(MediaStore.MediaColumns.MIME_TYPE).orEmpty().intern(),
                fileSize = size,
                // Which one, only the file tells: see detailed().
                camera = if (isTaken) "camera" else null,
                fNumber = text(MediaStore.Images.ImageColumns.F_NUMBER)?.toDoubleOrNull(),
                exposureSeconds = exposure,
                iso = number(MediaStore.Images.ImageColumns.ISO)?.toInt(),
                isFavorite = number(MediaStore.MediaColumns.IS_FAVORITE) == 1L,
                isPanorama = w > 0 && h > 0 && maxOf(w, h) > PANORAMA * minOf(w, h),
            ),
            folder = text(MediaStore.MediaColumns.BUCKET_ID).orEmpty().intern(),
            folderName = text(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME).orEmpty().intern(),
            isTrashed = number(MediaStore.MediaColumns.IS_TRASHED) == 1L,
        )
    }

    /** "1/120" or "0.5". */
    private fun seconds(text: String): Double? {
        val parts = text.split('/').map { it.trim().toDoubleOrNull() ?: return null }
        return if (parts.size == 2) (parts[0] / parts[1]).takeIf { it.isFinite() } else parts.singleOrNull()
    }

    // The flaws of the one of Android were repaired before the oldest version that this app runs on.
    override fun detailed(photo: Photo): Photo =
        try {
            val exif = resolver.openInputStream(original(photo.id))?.use(::ExifInterface)
            val place = FloatArray(2).takeIf { exif?.getLatLong(it) == true }
            photo.copy(
                camera =
                    listOfNotNull(
                        exif?.getAttribute(ExifInterface.TAG_MAKE),
                        exif?.getAttribute(ExifInterface.TAG_MODEL),
                    ).joinToString(" ").ifBlank { photo.camera },
                focalLength = exif?.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0)?.takeIf { it > 0 },
                latitude = place?.get(0)?.toDouble(),
                longitude = place?.get(1)?.toDouble(),
            )
        } catch (e: IOException) {
            unread(e)
            photo
        } catch (e: SecurityException) {
            unread(e)
            photo
        } catch (e: UnsupportedOperationException) {
            unread(e)
            photo
        }

    override fun picture(
        id: String,
        side: Int,
    ): Bitmap? =
        try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, id.toUri())) { decoder, info, _ ->
                val short = minOf(info.size.width, info.size.height)
                if (short > side) {
                    val scale = side.toDouble() / short
                    decoder.setTargetSize(
                        (info.size.width * scale).roundToInt().coerceAtLeast(1),
                        (info.size.height * scale).roundToInt().coerceAtLeast(1),
                    )
                }
                // The pixels are read one by one, all in the same colors.
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            }
        } catch (e: ImageDecoder.DecodeException) {
            unread(e)
            null
        } catch (e: FileNotFoundException) {
            unread(e)
            null
        } catch (e: SecurityException) {
            unread(e)
            null
        }

    private fun unread(e: Exception): ByteArray? {
        Log.w("Florilege", "Photo of the phone not read: ${e.javaClass.simpleName}")
        return null
    }

    override fun request(
        photos: List<String>,
        toTrash: Boolean,
    ): IntentSender = MediaStore.createTrashRequest(resolver, photos.map { it.toUri() }, toTrash).intentSender

    private fun isGranted(permission: String) = context.checkSelfPermission(permission) == PERMISSION_GRANTED

    companion object {
        private const val CAMERA = "DCIM/Camera"
        private const val PANORAMA = 2.2
        private val COLUMNS =
            arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.DATE_TAKEN,
                MediaStore.MediaColumns.DATE_MODIFIED,
                MediaStore.MediaColumns.WIDTH,
                MediaStore.MediaColumns.HEIGHT,
                MediaStore.MediaColumns.ORIENTATION,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.RELATIVE_PATH,
                MediaStore.MediaColumns.BUCKET_ID,
                MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
                MediaStore.MediaColumns.IS_FAVORITE,
                MediaStore.MediaColumns.IS_TRASHED,
                MediaStore.Images.ImageColumns.F_NUMBER,
                MediaStore.Images.ImageColumns.EXPOSURE_TIME,
                MediaStore.Images.ImageColumns.ISO,
            )
        private val IMAGES = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)

        /** Asked together: one question of Android. */
        val PERMISSIONS: Array<String> =
            when {
                Build.VERSION.SDK_INT >= 34 -> {
                    arrayOf(READ_MEDIA_IMAGES, READ_MEDIA_VISUAL_USER_SELECTED, ACCESS_MEDIA_LOCATION)
                }

                Build.VERSION.SDK_INT >= 33 -> {
                    arrayOf(READ_MEDIA_IMAGES, ACCESS_MEDIA_LOCATION)
                }

                else -> {
                    arrayOf(READ_EXTERNAL_STORAGE, ACCESS_MEDIA_LOCATION)
                }
            }
    }
}
