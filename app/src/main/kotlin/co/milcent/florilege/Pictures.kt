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
    private val frames: Frames,
) : PictureReader {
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
                frames.preview(id, isHalf = !large)?.also { bitmaps.put(id to large, it) }
            } catch (_: IOException) {
                null
            } catch (_: OutOfMemoryError) {
                // Asked again a moment later by the screen.
                null
            }
        }

    /** Out of sight, the app is the first that Android closes if it is large: the files are enough to come back. */
    fun forgetScreen() = bitmaps.evictAll()

    override fun prepare(photoId: String) = frames.prepare(photoId)

    /** Not kept: thousands of them go by. */
    override fun glance(photoId: String): Raster? = pixels(frames.thumbnail(photoId))

    override fun read(photoId: String): Raster? = pixels(frames.preview(photoId))

    private companion object {
        const val MB = 1024 * 1024
    }
}

/** The picture itself is thrown away. */
internal fun pixels(bitmap: Bitmap?): Raster? {
    if (bitmap == null) return null
    try {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return Raster(bitmap.width, bitmap.height, pixels)
    } finally {
        bitmap.recycle()
    }
}

/** Where the pixels come from. */
interface Frames {
    /** Gets the picture ready, without its pixels. */
    @Throws(IOException::class)
    fun prepare(id: String) = Unit

    /** 1440 points on the short side, or half of that; null for a format the device does not read. */
    @Throws(IOException::class)
    fun preview(
        id: String,
        isHalf: Boolean = false,
    ): Bitmap?

    /** About 250 points wide. */
    @Throws(IOException::class)
    fun thumbnail(id: String): Bitmap?
}

/** The previews that Immich made. Their files are kept a while: they are asked for more than once. */
class ServerFrames(
    private val api: ImmichApi,
) : Frames {
    private val files =
        object : LruCache<String, ByteArray>(minOf(48 * MB, (Runtime.getRuntime().maxMemory() / 6).toInt())) {
            override fun sizeOf(
                key: String,
                value: ByteArray,
            ) = value.size
        }

    override fun prepare(id: String) {
        file(id)
    }

    override fun preview(
        id: String,
        isHalf: Boolean,
    ) = decode(file(id), if (isHalf) 2 else 1)

    override fun thumbnail(id: String) = decode(api.thumbnail(id))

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

/** The files of the phone, made as large as the previews of Immich: the engine was tuned on those. */
class PhoneFrames(
    private val gallery: Gallery,
) : Frames {
    override fun preview(
        id: String,
        isHalf: Boolean,
    ) = gallery.picture(id, if (isHalf) PREVIEW / 2 else PREVIEW)

    override fun thumbnail(id: String) = gallery.picture(id, THUMBNAIL)

    private companion object {
        const val PREVIEW = 1440
        const val THUMBNAIL = 250
    }
}
