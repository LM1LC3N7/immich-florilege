package co.milcent.florilege

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.browser.customtabs.CustomTabsService
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Only a browser that gives the answer back to the app: with another one, the app of Immich would get it. */
@RunWith(RobolectricTestRunner::class)
class SsoTabTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val packages = shadowOf(context.packageManager)

    private fun install(
        name: String,
        isAble: Boolean,
        isDefault: Boolean = false,
    ) {
        val service = ComponentName(name, "$name.Tabs")
        packages.addServiceIfNotPresent(service)
        val filter = IntentFilter(CustomTabsService.ACTION_CUSTOM_TABS_CONNECTION)
        if (isAble) filter.addCategory(CustomTabsService.CATEGORY_AUTH_TAB)
        packages.addIntentFilterForService(service, filter)
        if (!isDefault) return
        val activity = ComponentName(name, "$name.Main")
        packages.addActivityIfNotPresent(activity)
        val pages =
            IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addCategory(Intent.CATEGORY_BROWSABLE)
                addDataScheme("http")
                addDataScheme("https")
            }
        packages.addIntentFilterForActivity(activity, pages)
    }

    @Test
    fun `the browser of the person when it can, else one that can, else none`() {
        assertEquals(null, SsoTab.browser(context))
        install("org.old", isAble = false, isDefault = true)
        assertEquals(null, SsoTab.browser(context))
        install("org.able", isAble = true)
        assertEquals("org.able", SsoTab.browser(context))
    }

    @Test
    fun `the one of the person comes first`() {
        install("org.able", isAble = true)
        install("org.mine", isAble = true, isDefault = true)
        assertEquals("org.mine", SsoTab.browser(context))
        assertEquals(
            "org.mine",
            context.packageManager
                .resolveActivity(view(), 0)
                ?.activityInfo
                ?.packageName,
        )
    }

    private fun view() =
        Intent(Intent.ACTION_VIEW, "http://www.example.com".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
}
