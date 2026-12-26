package co.milcent.immichtri

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import co.milcent.immichtri.engine.Raster
import co.milcent.immichtri.immich.ImmichApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** The previews on screen, in memory only: no photo is written on the phone. */
class Pictures(
    private val api: ImmichApi,
) {
    private val cache =
        object : LruCache<String, Bitmap>(96 * 1024 * 1024) {
            override fun sizeOf(
                key: String,
                value: Bitmap,
            ) = value.allocationByteCount
        }

    suspend fun load(id: String): Bitmap? =
        cache.get(id) ?: withContext(Dispatchers.IO) {
            try {
                val bytes = api.preview(id)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also { cache.put(id, it) }
            } catch (_: IOException) {
                null
            }
        }

    companion object {
        fun raster(bytes: ByteArray): Raster? {
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            try {
                val pixels = IntArray(bitmap.width * bitmap.height)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                return Raster(bitmap.width, bitmap.height, pixels)
            } finally {
                bitmap.recycle()
            }
        }
    }
}
