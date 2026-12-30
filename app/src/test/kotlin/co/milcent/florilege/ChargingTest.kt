package co.milcent.florilege

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.content.Intent
import android.os.BatteryManager
import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.util.ReflectionHelpers

/** The part of the work under charge that belongs to Android: see [JourneyTest] for the work itself. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 36])
class ChargingTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val jobs = context.getSystemService(JobScheduler::class.java)
    private val charging = PhoneCharging(context)

    @After
    fun forget() {
        MainActivity.kept.clear()
        PhoneCharging.ended(context)
        FirstSearch.isWanted = false
        FirstSearch.running.value = false
    }

    @Suppress("DEPRECATION")
    private fun battery(
        heat: Int = 250,
        isPlugged: Boolean = false,
    ) = context.sendStickyBroadcast(
        Intent(Intent.ACTION_BATTERY_CHANGED)
            .putExtra(BatteryManager.EXTRA_TEMPERATURE, heat)
            .putExtra(BatteryManager.EXTRA_PLUGGED, if (isPlugged) BatteryManager.BATTERY_PLUGGED_USB else 0),
    )

    private fun planned() = jobs.getPendingJob(PhoneCharging.JOB)

    private fun shown() = shadowOf(manager).getNotification(PhoneCharging.NOTICE)

    @Test
    fun `Android is asked for a phone that charges, on a Wi-Fi network when Immich is needed`() {
        charging.plan(needsNetwork = true)
        val job = jobs.getPendingJob(PhoneCharging.JOB)!!
        assertTrue(job.isRequireCharging)
        @Suppress("DEPRECATION")
        assertEquals(JobInfo.NETWORK_TYPE_UNMETERED, job.networkType)
        assertTrue("not while a message is being answered", job.minLatencyMillis >= 60_000)
        charging.plan(needsNetwork = false, isLater = true)
        assertEquals("only one", 1, jobs.allPendingJobs.size)
        @Suppress("DEPRECATION")
        assertEquals(JobInfo.NETWORK_TYPE_NONE, jobs.getPendingJob(PhoneCharging.JOB)!!.networkType)
        charging.stop()
        assertNull(jobs.getPendingJob(PhoneCharging.JOB))
    }

    /** Android takes up to half an hour to say that a phone charges: whoever plugs it in and leaves the app sees it start. */
    @Test
    fun `plugged in already, it starts right after the app is left`() {
        battery(isPlugged = true)
        charging.plan(needsNetwork = true)
        val job = planned()!!
        assertFalse(job.isRequireCharging)
        assertTrue(job.isRequireBatteryNotLow)
        assertTrue("${job.minLatencyMillis}", job.minLatencyMillis in 30_000..90_000)
    }

    private fun params(needsNetwork: Boolean): JobParameters {
        charging.plan(needsNetwork)
        val params = Shadow.newInstanceOf(JobParameters::class.java)
        ReflectionHelpers.setField(params, "extras", planned()!!.extras)
        return params
    }

    @Test
    fun `unplugged meanwhile, it waits for the next charge`() {
        battery(isPlugged = true)
        val params = params(needsNetwork = false)
        battery(isPlugged = false)
        val service = Robolectric.buildService(Preparation::class.java).create().get()
        assertFalse(service.onStartJob(params))
        assertFalse(charging.isOn.value)
        assertTrue(planned()!!.isRequireCharging)
        @Suppress("DEPRECATION")
        assertEquals("no more than what was asked", JobInfo.NETWORK_TYPE_NONE, planned()!!.networkType)
    }

    @Test
    fun `unplugged while it works, it stops and waits for the next charge`() {
        battery(isPlugged = true)
        val params = params(needsNetwork = true)
        val controller = Robolectric.buildService(Preparation::class.java).create()
        controller.get().onBind(Intent())
        controller.get().onStartJob(params)
        // Nobody is signed in here: the work ended by itself.
        PhoneCharging.running.value = true
        battery(isPlugged = false)
        context.sendBroadcast(Intent(Intent.ACTION_POWER_DISCONNECTED))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertFalse(charging.isOn.value)
        assertTrue(planned()!!.isRequireCharging)
        controller.destroy()
        jobs.cancelAll()
        PhoneCharging.running.value = true
        context.sendBroadcast(Intent(Intent.ACTION_POWER_DISCONNECTED))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertNull("nothing listens any more", planned())
    }

    @Test
    fun `it rests from 38 degrees, until 36`() {
        battery(379)
        assertFalse(charging.isWarm)
        battery(380)
        assertTrue(charging.isWarm)
        battery(365)
        assertTrue("it would start and stop all the time", charging.isWarm)
        battery(359)
        assertFalse(charging.isWarm)
        shadowOf(context.getSystemService(PowerManager::class.java))
            .setCurrentThermalStatus(PowerManager.THERMAL_STATUS_LIGHT)
        assertTrue("the phone itself, whatever the battery", charging.isWarm)
    }

    @Test
    fun `the work is told without a sound, and the button of the notification stops it`() {
        charging.tell(Charging.News(Charging.What.FILMS, 3, 12))
        assertNull("nothing is under way", shown())
        PhoneCharging.running.value = true
        charging.tell(Charging.News(Charging.What.FILMS, 3, 12))
        val notice = shown()
        assertEquals(NotificationManager.IMPORTANCE_LOW, manager.getNotificationChannel(notice.channelId).importance)
        assertTrue("3" in notice.extras.getString(Notification.EXTRA_TEXT)!!)
        val stop = shadowOf(notice.actions.single().actionIntent).savedIntent
        assertEquals(StopReceiver::class.java.name, stop.component?.className)
        var isFinished = false
        PhoneCharging.finish = { isFinished = true }
        StopReceiver().onReceive(context, stop)
        assertTrue(isFinished)
        assertFalse(charging.isOn.value)
        assertNull(shown())
    }

    @Test
    fun `the first search can be stopped too`() {
        val away = PhoneAway(context)
        away.start()
        val service = Robolectric.buildService(FirstSearch::class.java).create().startCommand(0, 1)
        val notice = PhoneAway.notice(context, isReady = false)
        assertEquals(1, notice.actions.size)
        assertNull("nothing to stop any more", PhoneAway.notice(context, isReady = true).actions)
        StopReceiver().onReceive(context, null)
        assertNotNull(shadowOf(context).nextStoppedService)
        service.destroy()
        assertFalse(away.isOn.value)
    }

    @Test
    fun `without anybody signed in there is nothing to do, and Android is told`() {
        battery(isPlugged = true)
        val service = Robolectric.buildService(Preparation::class.java).create().get()
        service.onBind(Intent())
        val params = params(needsNetwork = true)
        service.onStartJob(params)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertFalse(charging.isOn.value)
        assertNull(shown())
        PhoneCharging.running.value = true
        assertTrue("cut short, it goes on another time", service.onStopJob(params))
        assertFalse(charging.isOn.value)
    }
}
