package co.milcent.florilege

import android.Manifest.permission.ACCESS_LOCAL_NETWORK
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Build
import co.milcent.florilege.immich.ServerAddress
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException

/** What Android asks the person. A screen of the app says why first, each time: see [PermissionScreen]. */
enum class Ask {
    /** The photos of the phone. */
    PHOTOS,

    /** To put them in the trash without a question each time. */
    MANAGE,

    /** The devices of the home, since Android 17: Immich is one of them. */
    NETWORK,

    /** To update the app. */
    INSTALL,

    /** To tell that the first series is ready. */
    NOTIFY,

    /** To work while the phone charges: Android only asks for the notifications, but the person agrees to more than that. */
    CHARGE,
}

/** What Android allows already, apart from the photos: see [Gallery]. */
interface Access {
    val canInstall: Boolean

    /** Notifications are shown. */
    val canTell: Boolean

    /** False when the server is at home and Android keeps the app away from there. Blocking. */
    fun canReach(address: String): Boolean
}

class PhoneAccessRights(
    private val context: Context,
) : Access {
    override val canInstall: Boolean get() = context.packageManager.canRequestPackageInstalls()

    override val canTell: Boolean get() =
        context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    override fun canReach(address: String): Boolean {
        if (Build.VERSION.SDK_INT < ANDROID_17) return true
        if (context.checkSelfPermission(ACCESS_LOCAL_NETWORK) == PERMISSION_GRANTED) return true
        val host =
            ServerAddress
                .candidates(address)
                .firstOrNull()
                ?.substringAfter("://")
                ?.replace(Regex(":\\d+$"), "")
        return host == null || !isAtHome(host)
    }

    private fun isAtHome(host: String): Boolean {
        if (ServerAddress.isHome(host)) return true
        // A public name may lead to the box of the home.
        return try {
            InetAddress.getAllByName(host).any { it.isSiteLocalAddress || it.isLinkLocalAddress || isPrivate(it) }
        } catch (_: UnknownHostException) {
            false
        }
    }

    /** fc00::/7 */
    private fun isPrivate(address: InetAddress) = address is Inet6Address && address.address[0].toInt() and 0xfe == 0xfc

    companion object {
        const val ANDROID_17 = 37
    }
}
