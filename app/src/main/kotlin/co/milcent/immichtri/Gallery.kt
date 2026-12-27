package co.milcent.immichtri

import android.Manifest.permission.ACCESS_MEDIA_LOCATION
import android.Manifest.permission.READ_EXTERNAL_STORAGE
import android.Manifest.permission.READ_MEDIA_IMAGES
import android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import androidx.core.net.toUri
import java.io.IOException
import java.security.MessageDigest

/** The photos of the phone itself. */
interface Gallery {
    /** All of them can be read: with only a few chosen ones, most copies would be missed. */
    val canRead: Boolean

    /** Android lets the app move photos to its trash without asking each time. */
    val canManage: Boolean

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
            // Without this, Android hides the place where the photo was taken: it would be another file.
            val shown = photo.toUri()
            val uri = if (isGranted(ACCESS_MEDIA_LOCATION)) MediaStore.setRequireOriginal(shown) else shown
            resolver.openInputStream(uri)?.use { input ->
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

    private fun unread(e: Exception): ByteArray? {
        Log.w("TriPhotos", "Photo of the phone not read: ${e.javaClass.simpleName}")
        return null
    }

    override fun request(
        photos: List<String>,
        toTrash: Boolean,
    ): IntentSender = MediaStore.createTrashRequest(resolver, photos.map { it.toUri() }, toTrash).intentSender

    private fun isGranted(permission: String) = context.checkSelfPermission(permission) == PERMISSION_GRANTED

    companion object {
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
