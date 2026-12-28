package co.milcent.florilege

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What goes on once the app is out of sight: the search of the first series, and nothing else. */
interface Away {
    /** Android lets the work go on. */
    val isOn: StateFlow<Boolean>

    fun start()

    /** [tell]: the person is elsewhere, and there is something to sort. */
    fun stop(tell: Boolean)

    /** The app is on screen: there is nothing left to tell. */
    fun seen()
}

class PhoneAway(
    private val context: Context,
) : Away {
    private val notices = context.getSystemService(NotificationManager::class.java)
    override val isOn: StateFlow<Boolean> get() = FirstSearch.running

    override fun start() {
        if (FirstSearch.isWanted) return
        FirstSearch.isWanted = true
        try {
            context.startForegroundService(Intent(context, FirstSearch::class.java))
        } catch (e: IllegalStateException) {
            // Android finds that this was enough for today: the search goes on while the app is on screen.
            FirstSearch.isWanted = false
            Log.w("Florilege", "No search out of sight: ${e.javaClass.simpleName}")
        }
    }

    override fun stop(tell: Boolean) {
        FirstSearch.isWanted = false
        // One that has just been asked for stops by itself: stopped before it has begun, Android would close the app.
        if (FirstSearch.running.value) context.stopService(Intent(context, FirstSearch::class.java))
        if (tell) notices.notify(READY, notice(context, isReady = true))
    }

    override fun seen() = notices.cancel(READY)

    companion object {
        const val WORKING = 1
        const val READY = 2

        fun notice(
            context: Context,
            isReady: Boolean,
        ): Notification {
            val name = context.getString(if (isReady) R.string.notice_ready_channel else R.string.notice_work_channel)
            val weight = if (isReady) NotificationManager.IMPORTANCE_DEFAULT else NotificationManager.IMPORTANCE_LOW
            val channel = NotificationChannel(if (isReady) "ready" else "work", name, weight)
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
            // As from the launcher: the app comes back as it was left.
            val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
            return Notification
                .Builder(context, channel.id)
                .setSmallIcon(R.drawable.ic_notice)
                .setContentTitle(context.getString(if (isReady) R.string.notice_ready else R.string.notice_work))
                .setContentText(
                    context.getString(if (isReady) R.string.notice_ready_text else R.string.notice_work_text),
                ).setContentIntent(
                    open?.let {
                        PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE)
                    },
                ).setAutoCancel(isReady)
                .apply { if (!isReady) setProgress(0, 0, true) }
                .build()
        }
    }
}

/** Keeps the phone awake and the app alive, no more: the work itself is in [TriViewModel]. */
class FirstSearch : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var lock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        try {
            val notice = PhoneAway.notice(this, isReady = false)
            startForeground(PhoneAway.WORKING, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } catch (e: IllegalStateException) {
            Log.w("Florilege", "No search out of sight: ${e.javaClass.simpleName}")
            isWanted = false
        }
        if (!isWanted) {
            stopSelf()
        } else if (lock == null) {
            lock =
                getSystemService(PowerManager::class.java)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "florilege:first")
                    .apply { acquire(LONGEST) }
            // A server that does not answer must not empty the battery.
            handler.postDelayed(::stopSelf, LONGEST)
            running.value = true
        }
        // Started again by Android, there would be nobody to do the work.
        return START_NOT_STICKY
    }

    /** Since Android 15, for the whole day. */
    override fun onTimeout(
        startId: Int,
        fgsType: Int,
    ) = stopSelf()

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        lock?.takeIf { it.isHeld }?.release()
        lock = null
        isWanted = false
        running.value = false
    }

    companion object {
        private const val LONGEST = 3_600_000L

        /** Both only change on the main thread. */
        internal var isWanted = false
        internal val running = MutableStateFlow(false)
    }
}
