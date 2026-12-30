package co.milcent.florilege

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon

/** What the app tells out of sight: the work under way, without a sound, and the first photos once they are ready. */
internal object Notices {
    fun ready(context: Context): Notification =
        builder(context, "ready", R.string.notice_ready_channel, NotificationManager.IMPORTANCE_DEFAULT)
            .setContentTitle(context.getString(R.string.notice_ready))
            .setContentText(context.getString(R.string.notice_ready_text))
            .setAutoCancel(true)
            .build()

    /** Nothing goes on without the person knowing, nor without a button to stop it. */
    fun working(
        context: Context,
        title: Int,
        text: String,
    ): Notification.Builder {
        val stop =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, StopReceiver::class.java),
                PendingIntent.FLAG_IMMUTABLE,
            )
        val icon = Icon.createWithResource(context, R.drawable.ic_close)
        return builder(context, "work", R.string.notice_work_channel, NotificationManager.IMPORTANCE_LOW)
            .setContentTitle(context.getString(title))
            .setContentText(text)
            .addAction(Notification.Action.Builder(icon, context.getString(R.string.notice_stop), stop).build())
    }

    private fun builder(
        context: Context,
        channel: String,
        name: Int,
        weight: Int,
    ): Notification.Builder {
        context
            .getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(channel, context.getString(name), weight))
        // As from the launcher: the app comes back as it was left.
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
        return Notification
            .Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notice)
            .setContentIntent(open?.let { PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE) })
    }
}
