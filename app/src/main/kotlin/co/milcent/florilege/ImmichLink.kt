package co.milcent.florilege

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.net.toUri

/**
 * From a photo to Immich: its app when it is there, else the web page of the server of the person. Never by
 * my.immich.app, the usual link: without the app, the name of the photo would leave the home.
 */
internal object ImmichLink {
    /** The one of the shops and of the releases of Immich. Named: another app could answer to the same scheme. */
    const val APP = "app.alextran.immich"

    /** False when nothing on the phone can show it. */
    fun open(
        context: Context,
        origin: String?,
        id: String,
    ): Boolean = listOfNotNull(inApp(id), onWeb(origin, id)).any { tryOpen(context, it) }

    /** The app opens the photo; its menu then leads to the timeline, which has no link of its own. */
    fun inApp(id: String): Intent =
        Intent(Intent.ACTION_VIEW, "immich://asset?id=${Uri.encode(id)}".toUri())
            .setPackage(APP)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** The timeline, at this photo. */
    fun onWeb(
        origin: String?,
        id: String,
    ): Intent? {
        val page = origin?.toUri()?.takeIf { it.scheme == "https" || it.scheme == "http" } ?: return null
        val address =
            page
                .buildUpon()
                .appendPath("photos")
                .appendQueryParameter("at", id)
                .build()
        return Intent(Intent.ACTION_VIEW, address).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** Tried rather than looked for: Android does not tell which apps are there without being asked for it in advance. */
    private fun tryOpen(
        context: Context,
        intent: Intent,
    ) = try {
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        Log.w("Florilege", "Not opened: ${e.javaClass.simpleName}")
        false
    }
}
