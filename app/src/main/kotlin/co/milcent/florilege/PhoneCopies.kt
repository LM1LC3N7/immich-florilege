package co.milcent.florilege

import android.content.IntentSender
import co.milcent.florilege.immich.Asset
import java.io.IOException
import java.util.Base64

/** Photos of the phone to move together: [found] gives them for each photo of Immich. */
class PhoneMove(
    val toTrash: Boolean,
    val found: Map<String, List<String>>,
) {
    val photos: List<String> get() = found.values.flatten()
}

/**
 * Finds on the phone the copies of photos sorted in Immich.
 *
 * It always starts from Immich: a photo that is only on the phone is never looked for, so never removed. And a copy only
 * goes while Immich still has the same file in its trash, byte for byte: there is always a way back.
 */
class PhoneCopies(
    private val gallery: Gallery,
    private val userId: String,
    /** Null when Immich does not have it any more. */
    private val asset: (id: String) -> Asset?,
) {
    /** For each of [ids] with a copy on the phone, on the side where it does not belong. */
    @Throws(IOException::class)
    fun find(
        ids: Collection<String>,
        toTrash: Boolean,
    ): PhoneMove {
        val found = LinkedHashMap<String, List<String>>()
        for (id in ids) {
            val asset = asset(id)?.takeIf { it.ownerId == userId && it.isTrashed == toTrash } ?: continue
            val size = asset.exifInfo?.fileSizeInByte ?: continue
            val sha1 = sha1(asset) ?: continue
            val copies = gallery.find(size, inTrash = !toTrash).filter { gallery.sha1(it).contentEquals(sha1) }
            if (copies.isNotEmpty()) found[id] = copies
        }
        return PhoneMove(toTrash, found)
    }

    private fun sha1(asset: Asset): ByteArray? =
        runCatching { Base64.getDecoder().decode(asset.checksum) }.getOrNull()?.takeIf { it.size == SHA1 }

    private companion object {
        const val SHA1 = 20
    }
}

/** Where the removal on the phone stands. */
data class PhoneState(
    /** Null until the person says whether they want it. */
    val on: Boolean? = null,
    val canRead: Boolean = false,
    val canManage: Boolean = false,
    /** Copies found, that wait for the person since Android will ask them. */
    val waiting: Int = 0,
    val waitingToTrash: Boolean = true,
    /** To be started by the activity, once. */
    val request: IntentSender? = null,
)
