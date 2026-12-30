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
import android.os.Build
import android.os.PersistableBundle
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

    /** Why Android has not started what was planned, for the log: its own number. Null when nothing waits, or nobody knows. */
    val held: Int? get() = null

    /** Once the phone charges, right away when it is plugged in already. [needsNetwork]: on a Wi-Fi network only. [isLater]: Immich did not answer, not right away. */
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

    enum class What { START, FILMS, SERIES, WARM }
}

class PhoneCharging(
    private val context: Context,
) : Charging {
    private val jobs = context.getSystemService(JobScheduler::class.java)
    private val notices = context.getSystemService(NotificationManager::class.java)
    private var wasWarm = false
    override val isOn: StateFlow<Boolean> get() = running

    override val isWarm: Boolean get() {
        val heat = battery(context)?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val status = context.getSystemService(PowerManager::class.java).currentThermalStatus
        // Once warm, until it is well under: it would start and stop all the time.
        wasWarm = status >= PowerManager.THERMAL_STATUS_LIGHT || heat >= if (wasWarm) COOL else WARM
        return wasWarm
    }

    override val held: Int? get() =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || jobs.getPendingJob(JOB) == null) {
            null
        } else {
            jobs.getPendingJobReason(JOB).takeIf { it != JobScheduler.PENDING_JOB_REASON_EXECUTING }
        }

    override fun plan(
        needsNetwork: Boolean,
        isLater: Boolean,
    ) {
        // Under 90 %, Android only says that a phone charges 15 minutes after it gained 1 %: someone who plugs it in and
        // leaves the app would see nothing. Then it is [Preparation] that looks at the plug.
        val isPlugged = isPlugged(context)
        val network = if (needsNetwork) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_NONE
        jobs.schedule(
            JobInfo
                .Builder(JOB, ComponentName(context, Preparation::class.java))
                .setRequiresCharging(!isPlugged)
                .setRequiresBatteryNotLow(true)
                .setExtras(PersistableBundle().apply { putBoolean(NETWORK, needsNetwork) })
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
        private const val QUIET = 60_000L
        private const val LATER = 30 * 60_000L
        private const val REST = 30_000L

        private const val NETWORK = "network"

        /** Android keeps the last one: nothing is listened to. */
        private fun battery(context: Context) =
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

        internal fun isPlugged(context: Context) =
            (battery(context)?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0

        internal fun needsNetwork(params: JobParameters) = params.extras.getBoolean(NETWORK, true)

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
    private var unplugged: BroadcastReceiver? = null

    override fun onStartJob(params: JobParameters): Boolean {
        Crash.watch(applicationContext)
        val needsNetwork = PhoneCharging.needsNetwork(params)
        // Unplugged since it was planned: for the next charge.
        if (!PhoneCharging.isPlugged(this)) {
            PhoneCharging(this).plan(needsNetwork)
            return false
        }
        listen(needsNetwork)
        PhoneCharging.finish = { jobFinished(params, false) }
        PhoneCharging.running.value = true
        // It sees that it is alone, and starts to work.
        val factory = ViewModelProvider.AndroidViewModelFactory.getInstance(application)
        ViewModelProvider(MainActivity.kept, factory)[TriViewModel::class.java]
        return PhoneCharging.running.value
    }

    /** Android only stops it by itself when it waited for the charge. */
    private fun listen(needsNetwork: Boolean) {
        if (unplugged != null) return
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context,
                    intent: Intent?,
                ) {
                    if (!PhoneCharging.running.value) return
                    val charging = PhoneCharging(context)
                    charging.stop()
                    charging.plan(needsNetwork)
                }
            }
        // Only Android may send that one: open to the others or not makes no difference.
        registerReceiver(receiver, IntentFilter(Intent.ACTION_POWER_DISCONNECTED))
        unplugged = receiver
    }

    override fun onDestroy() {
        unplugged?.let(::unregisterReceiver)
        super.onDestroy()
    }

    /** Off the Wi-Fi, unplugged, or long enough for now: true to go on another time, unless the person stopped it. */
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
