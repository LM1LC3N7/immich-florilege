package co.milcent.florilege

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Where "See in Immich" leads, with and without the app of Immich. */
@RunWith(RobolectricTestRunner::class)
class ImmichLinkTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun strict() = shadowOf(app).checkActivities(true)

    /** As the manifest of [name] says it. */
    private fun install(
        name: String,
        scheme: String,
    ) {
        val activity = ComponentName(name, "$name.Main")
        val filter = IntentFilter(Intent.ACTION_VIEW)
        filter.addCategory(Intent.CATEGORY_DEFAULT)
        filter.addDataScheme(scheme)
        shadowOf(app.packageManager).run {
            addActivityIfNotPresent(activity)
            addIntentFilterForActivity(activity, filter)
        }
    }

    private fun opened() = shadowOf(app).nextStartedActivity

    @Test
    fun `the app of Immich when it is there`() {
        install(ImmichLink.APP, "immich")
        install("some.browser", "https")
        assertTrue(ImmichLink.open(app, "https://photos.exemple.fr", "a-1"))
        assertEquals("immich://asset?id=a-1", opened().dataString)
        assertNull("only once", opened())
    }

    @Test
    fun `else the timeline of their own server`() {
        install("some.browser", "https")
        assertTrue(ImmichLink.open(app, "https://photos.exemple.fr", "a-1"))
        assertEquals("https://photos.exemple.fr/photos?at=a-1", opened().dataString)
    }

    @Test
    fun `another app that answers to the name of Immich gets nothing`() {
        install("some.other", "immich")
        assertFalse(ImmichLink.open(app, "https://photos.exemple.fr", "a-1"))
        assertNull(opened())
    }

    @Test
    fun `only a web address is opened`() {
        assertNull(ImmichLink.onWeb(null, "a"))
        assertNull(ImmichLink.onWeb("file:///data", "a"))
        assertEquals(
            "http://192.168.1.20:2283/photos?at=a",
            ImmichLink.onWeb("http://192.168.1.20:2283", "a")?.dataString,
        )
    }
}
