package co.milcent.florilege

import android.content.SharedPreferences
import co.milcent.florilege.immich.Asset
import co.milcent.florilege.immich.Bin
import co.milcent.florilege.immich.Connection
import co.milcent.florilege.immich.Credential
import co.milcent.florilege.immich.ImmichApi
import co.milcent.florilege.immich.ImmichSource
import co.milcent.florilege.immich.PhotoSource
import co.milcent.florilege.immich.Trash
import java.util.concurrent.ConcurrentHashMap

internal fun Connection.api() = ImmichApi(origin, Credential.ApiKey(apiKey))

/** Where the photos are, and where those that are not kept go: the Immich of [link], or this phone alone. */
internal class Library(
    private val options: SharedPreferences,
    private val gallery: Gallery,
    /** What was sorted on the phone, for the day Immich takes over. */
    private val sums: SortedSums,
) {
    var link: Connection? = null

    /** Put aside on the phone, and still in Immich. */
    val leftovers: MutableSet<String> = ConcurrentHashMap.newKeySet()

    val isLocal get() = options.getBoolean(Stored.LOCAL, false)

    /** Null when nobody is signed in. */
    fun source(): PhotoSource? =
        if (isLocal) {
            PhoneSource(gallery)
        } else {
            link?.let { ImmichSource(it.api(), it.userId, isSorted = ::isSortedOnPhone) }
        }

    /** What is not kept goes there; null when nothing may be removed. */
    fun bin(): Bin? = if (isLocal) phoneBin() else link?.takeIf { it.canTrash }?.let { Trash(it.api(), it.userId) }

    fun phoneBin(): PhoneBin? = if (isLocal) PhoneBin(gallery, sums) else null

    /** What the person and Android allow on the phone. */
    fun phoneState() =
        PhoneState(
            // Nowhere else to put them.
            on =
                if (isLocal) {
                    true
                } else if (options.contains(Stored.PHONE)) {
                    options.getBoolean(Stored.PHONE, false)
                } else {
                    null
                },
            canRead = gallery.canRead,
            canManage = gallery.canManage,
        )

    private fun isSortedOnPhone(asset: Asset): Boolean {
        if (sums.isEmpty) return false
        val isKept = asset.checksum?.let(sums::isKept) ?: return false
        if (!isKept) leftovers += asset.id
        return true
    }
}
