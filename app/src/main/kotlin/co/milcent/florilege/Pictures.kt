package co.milcent.florilege

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import co.milcent.florilege.engine.Raster
import co.milcent.florilege.immich.ImmichApi
import co.milcent.florilege.immich.PictureReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * The previews, in memory only: no photo is written on the phone. The files downloaded for the analysis are
 * kept, so that the photos of the next scenes show up at once.
 */
class Pictures(
    private val api: ImmichApi,
) : PictureReader {
    private val files =
        object : LruCache<String, ByteArray>(minOf(48 * MB, (Runtime.getRuntime().maxMemory() / 6).toInt())) {
            override fun sizeOf(
                key: String,
                value: ByteArray,
            ) = value.size
        }

    private val bitmaps =
        object : LruCache<Pair<String, Boolean>, Bitmap>(96 * MB) {
            override fun sizeOf(
                key: Pair<String, Boolean>,
                value: Bitmap,
            ) = value.allocationByteCount
        }

    /** The whole preview when [large], else half of it: enough for a tile. */
    suspend fun load(
        id: String,
        large: Boolean,
    ): Bitmap? =
        bitmaps.get(id to large) ?: withContext(Dispatchers.IO) {
            try {
                decode(file(id), if (large) 1 else 2)?.also { bitmaps.put(id to large, it) }
            } catch (_: IOException) {
                null
            } catch (_: OutOfMemoryError) {
                // Asked again a moment later by the screen.
                null
            }
        }

    /** Out of sight, the app is the first that Android closes if it is large: the files are enough to come back. */
    fun forgetScreen() = bitmaps.evictAll()

    override fun prepare(photoId: String) {
        file(photoId)
    }

    /** Not kept: thousands of them go by. */
    override fun glance(photoId: String): Raster? = pixels(api.thumbnail(photoId))

    override fun read(photoId: String): Raster? = pixels(file(photoId))

    private fun pixels(bytes: ByteArray): Raster? {
        val bitmap = decode(bytes) ?: return null
        try {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            return Raster(bitmap.width, bitmap.height, pixels)
        } finally {
            bitmap.recycle()
        }
    }

    private fun file(id: String): ByteArray = files.get(id) ?: api.preview(id).also { files.put(id, it) }

    private fun decode(
        bytes: ByteArray,
        reduction: Int = 1,
    ): Bitmap? {
        val options = BitmapFactory.Options().apply { inSampleSize = reduction }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private companion object {
        const val MB = 1024 * 1024
    }
}
