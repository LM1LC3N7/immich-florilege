package co.milcent.florilege

import android.app.Application
import android.app.NotificationManager
import android.os.Looper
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
import org.robolectric.shadows.ShadowPowerManager
import java.time.Duration

/** The part of the first search that belongs to Android: see [JourneyTest] for the work itself. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 36])
class FirstSearchTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val notices = shadowOf(context.getSystemService(NotificationManager::class.java))
    private val away = PhoneAway(context)
    private val service = Robolectric.buildService(FirstSearch::class.java)

    @After
    fun forget() {
        FirstSearch.isWanted = false
        FirstSearch.running.value = false
    }

    private fun lock() = ShadowPowerManager.getLatestWakeLock()

    @Test
    fun `it keeps the phone awake, then lets it sleep and tells`() {
        away.start()
        away.start()
        assertEquals(FirstSearch::class.java.name, shadowOf(context).nextStartedService.component?.className)
        assertEquals("asked once", null, shadowOf(context).nextStartedService)
        service.create().startCommand(0, 1)
        assertTrue(away.isOn.value && lock().isHeld)
        away.stop(tell = true)
        assertEquals(FirstSearch::class.java.name, shadowOf(context).nextStoppedService.component?.className)
        service.destroy()
        assertFalse(away.isOn.value || lock().isHeld)
        assertNotNull(notices.getNotification(PhoneAway.READY))
        away.seen()
        assertNull(notices.getNotification(PhoneAway.READY))
    }

    @Test
    fun `stopped before Android has started it, it is shown and ends by itself`() {
        away.start()
        away.stop(tell = false)
        assertEquals("Android would close the app", null, shadowOf(context).nextStoppedService)
        service.create().startCommand(0, 1)
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
        assertFalse(away.isOn.value)
    }

    @Test
    fun `a server that never answers does not keep the phone awake for more than an hour`() {
        away.start()
        service.create().startCommand(0, 1)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(61))
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
    }
}
