package co.milcent.florilege

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.browser.auth.AuthTabIntent
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsService
import androidx.core.net.toUri
import co.milcent.florilege.immich.Sso

/**
 * The page of the SSO, in a browser of the phone: its passwords, its passkeys, and nothing that the app could read. Only an
 * Auth Tab, which hands the answer to who opened it. An ordinary tab would send it to the app of Immich, where it is of no
 * use. To be made before the activity starts.
 */
internal class SsoTab(
    private val activity: ComponentActivity,
    private val model: () -> TriViewModel,
) {
    private val tab =
        AuthTabIntent.registerActivityResultLauncher(activity) { result ->
            val isDone = result.resultCode == AuthTabIntent.RESULT_OK
            model().ssoAnswered(result.resultUri?.takeIf { isDone }?.toString())
        }

    fun start(page: String?) {
        if (page == null) return
        val browser = browser(activity)
        model().ssoShown(hasBrowser = browser != null)
        if (browser == null) return
        val intent = AuthTabIntent.Builder().build()
        intent.intent.setPackage(browser)
        intent.launch(tab, page.toUri(), Sso.SCHEME)
    }

    companion object {
        /** The one that the person uses, if it can; else any other that can. */
        fun browser(context: Context): String? {
            val services =
                context.packageManager.queryIntentServices(
                    Intent(CustomTabsService.ACTION_CUSTOM_TABS_CONNECTION),
                    PackageManager.GET_RESOLVED_FILTER,
                )
            val able =
                services
                    .filter { it.filter?.hasCategory(CustomTabsService.CATEGORY_AUTH_TAB) == true }
                    .map { it.serviceInfo.packageName }
            return CustomTabsClient.getPackageName(context, null)?.takeIf { it in able } ?: able.firstOrNull()
        }
    }
}
