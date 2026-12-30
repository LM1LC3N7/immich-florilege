package co.milcent.florilege

import android.app.Notification
import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What Android starts by itself while the phone charges and the app is out of sight: see [Ahead] for the work. */
interface Charging {
    /** Android lets the work go on, for now. */
    val isOn: StateFlow<Boolean>

    /** The phone is too warm to work: the battery suffers from the heat, and it charges at the same time. */
    val isWarm: Boolean

    /** Once the phone charges. [needsNetwork]: on a Wi-Fi network only. [isLater]: Immich did not answer, not right away. */
    fun plan(
        needsNetwork: Boolean,
        isLater: Boolean = false,
    )

    /** On screen again, or nothing left to do. */
    fun stop()

    fun tell(news: News)

    /** What the notification says. */
    data class News(
        val what: What,
        val done: Int = 0,
        val total: Int = 0,
    )

    enum class What { START, PHOTOS, FILMS, SERIES, WARM }
}

class PhoneCharging(
    private val context: Context,
) : Charging {
    private val jobs = context.getSystemService(JobScheduler::class.java)
    private val notices = context.getSystemService(NotificationManager::class.java)
    private var wasWarm = false
    override val isOn: StateFlow<Boolean> get() = running

    override val isWarm: Boolean get() {
        // Android keeps the last one: nothing is listened to.
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val heat = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val status = context.getSystemService(PowerManager::class.java).currentThermalStatus
        // Once warm, until it is well under: it would start and stop all the time.
        wasWarm = status >= PowerManager.THERMAL_STATUS_LIGHT || heat >= if (wasWarm) COOL else WARM
        return wasWarm
    }

    override fun plan(
        needsNetwork: Boolean,
        isLater: Boolean,
    ) {
        val network = if (needsNetwork) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_NONE
        jobs.schedule(
            JobInfo
                .Builder(JOB, ComponentName(context, Preparation::class.java))
                .setRequiresCharging(true)
                .setRequiredNetworkType(network)
                // The person may only be answering a message.
                .setMinimumLatency(if (isLater) LATER else QUIET)
                // Android stops any work after some minutes: on with it a little later.
                .setBackoffCriteria(REST, JobInfo.BACKOFF_POLICY_LINEAR)
                .build(),
        )
    }

    override fun stop() {
        finish?.invoke()
        jobs.cancel(JOB)
        ended(context)
    }

    override fun tell(news: Charging.News) {
        if (running.value) notices.notify(NOTICE, notice(context, news))
    }

    companion object {
        const val JOB = 1
        const val NOTICE = 3
        private const val QUIET = 5 * 60_000L
        private const val LATER = 30 * 60_000L
        private const val REST = 30_000L

        /** Tenths of a degree, for the battery. */
        const val WARM = 380
        const val COOL = 360

        /** If Android closes the app without a word, the notification does not stay for ever. */
        private const val FORGOTTEN = 20 * 60_000L

        /** All of it only changes on the main thread. */
        internal val running = MutableStateFlow(false)

        /** Tells Android that the work is over. */
        internal var finish: (() -> Unit)? = null

        internal fun ended(context: Context) {
            finish = null
            running.value = false
            context.getSystemService(NotificationManager::class.java).cancel(NOTICE)
        }

        internal fun notice(
            context: Context,
            news: Charging.News,
        ): Notification {
            val text =
                when (news.what) {
                    Charging.What.START -> context.getString(R.string.notice_charge_start)
                    Charging.What.PHOTOS -> context.getString(R.string.notice_charge_photos, news.done, news.total)
                    Charging.What.FILMS -> context.getString(R.string.notice_charge_films, news.done, news.total)
                    Charging.What.SERIES -> context.getString(R.string.notice_charge_series, news.done, news.total)
                    Charging.What.WARM -> context.getString(R.string.notice_charge_warm)
                }
            return Notices
                .working(context, R.string.notice_charge, text)
                .setOnlyAlertOnce(true)
                .setTimeoutAfter(FORGOTTEN)
                .setProgress(news.total, news.done, news.total == 0)
                .build()
        }
    }
}

/** Keeps the app alive while it works, no more: the model does the work, the one of the screens when there is one. */
class Preparation : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Crash.watch(applicationContext)
        PhoneCharging.finish = { jobFinished(params, false) }
        PhoneCharging.running.value = true
        // It sees that it is alone, and starts to work.
        val factory = ViewModelProvider.AndroidViewModelFactory.getInstance(application)
        ViewModelProvider(MainActivity.kept, factory)[TriViewModel::class.java]
        return PhoneCharging.running.value
    }

    /** Unplugged, off the Wi-Fi, or long enough for now: true to go on another time, unless the person stopped it. */
    override fun onStopJob(params: JobParameters): Boolean {
        PhoneCharging.ended(this)
        return params.stopReason != JobParameters.STOP_REASON_USER
    }
}

/** The button of the notifications: what goes on out of sight can always be stopped, until the app is opened again. */
class StopReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent?,
    ) {
        PhoneCharging(context).stop()
        PhoneAway(context).stop(tell = false)
    }
}
