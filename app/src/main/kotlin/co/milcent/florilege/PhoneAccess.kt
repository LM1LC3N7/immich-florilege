package co.milcent.florilege

import android.Manifest.permission.ACCESS_LOCAL_NETWORK
import android.Manifest.permission.POST_NOTIFICATIONS
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight

/** The questions of Android, each one after the screen that explains it. To be made before the activity starts. */
internal class PhoneAccess(
    private val activity: ComponentActivity,
    private val model: () -> TriViewModel,
) {
    private val permissions =
        activity.registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { model().asked() }

    private val move =
        activity.registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
            model().phoneAnswered(it.resultCode == Activity.RESULT_OK)
        }

    /** The person has read why, and agrees to be asked. For the network, only Android 17 gets here: see [Access]. */
    @SuppressLint("InlinedApi")
    fun allow(what: Ask) =
        when (what) {
            Ask.PHOTOS -> request(PhoneGallery.PERMISSIONS)

            Ask.NETWORK -> request(arrayOf(ACCESS_LOCAL_NETWORK))

            // Android then stops asking at each removal.
            Ask.MANAGE -> open(Settings.ACTION_REQUEST_MANAGE_MEDIA)

            Ask.NOTIFY -> request(arrayOf(POST_NOTIFICATIONS))

            Ask.CHARGE -> if (model().state.value.canTell) model().asked() else request(arrayOf(POST_NOTIFICATIONS))

            Ask.INSTALL -> open(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
        }

    private fun request(names: Array<String>) {
        // Refused twice, Android does not ask any more: only its settings can change that.
        if (model().state.value.isRefused && !activity.shouldShowRequestPermissionRationale(names[0])) {
            open(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        } else {
            permissions.launch(names)
        }
    }

    fun start(state: PhoneState) {
        val request = state.request ?: return
        model().phoneAsked()
        move.launch(IntentSenderRequest.Builder(request).build())
    }

    private fun open(screen: String) {
        try {
            activity.startActivity(Intent(screen, Uri.fromParts("package", activity.packageName, null)))
        } catch (e: ActivityNotFoundException) {
            Log.w("Florilege", "No such screen in the settings: ${e.javaClass.simpleName}")
            model().tell(Mishap.NO_SETTINGS)
        }
    }
}

/** One thing at a time, and nothing once all is in place. */
@Composable
internal fun PhoneNews(
    state: UiState,
    actions: Actions,
) {
    val phone = state.phone
    when {
        state.isLocal -> {
            if (phone.waiting > 0) Waiting(phone, actions)
        }

        // Once there is something to remove, and not at the first start: it would mean nothing yet.
        !state.trash || (phone.on == null && state.trashed == 0) || phone.on == false -> {}

        phone.on == null -> {
            PhoneBlock(stringResource(R.string.phone_title), stringResource(R.string.phone_text)) {
                // The main button of the home screen is the one that sorts.
                SecondButton(R.string.phone_yes, actions.allowPhone)
                SmallButton(null, R.string.phone_no, Modifier.fillMaxWidth()) { actions.setPhone(false) }
            }
        }

        !phone.canRead -> {
            PhoneBlock(stringResource(R.string.phone_title), stringResource(refusedPhotos())) {
                BigButton(R.string.phone_allow, onClick = actions.allowPhone)
            }
        }

        phone.waiting > 0 -> {
            Waiting(phone, actions)
        }
    }
}

/** Android asks the person, unless told not to: they choose when. */
@Composable
private fun Waiting(
    phone: PhoneState,
    actions: Actions,
) {
    val title = if (phone.waitingToTrash) R.plurals.phone_waiting else R.plurals.phone_waiting_back
    PhoneBlock(pluralStringResource(title, phone.waiting, phone.waiting), stringResource(R.string.phone_waiting_text)) {
        BigButton(R.string.phone_go, onClick = actions.askPhone)
        if (!phone.canManage) {
            SmallButton(null, R.string.phone_manage, Modifier.fillMaxWidth(), actions.managePhone)
        }
    }
}

/** Put aside before the phone was linked to Immich: the same photos may be there too. */
@Composable
internal fun Leftovers(
    state: UiState,
    actions: Actions,
) {
    if (!state.trash || state.leftovers == 0) return
    val count = state.leftovers
    PhoneBlock(pluralStringResource(R.plurals.leftovers, count, count), stringResource(R.string.leftovers_text)) {
        BigButton(R.string.leftovers_trash) { actions.followLeftovers(true) }
        SmallButton(null, R.string.leftovers_keep, Modifier.fillMaxWidth()) { actions.followLeftovers(false) }
    }
}

@Composable
private fun PhoneBlock(
    title: String,
    text: String,
    buttons: @Composable () -> Unit,
) = Block {
    NewPlace(title)
    Text(title, fontWeight = FontWeight.SemiBold)
    Text(text)
    buttons()
}

/** Android offers to choose a few photos since its version 14: before, there is only yes or no. */
internal fun refusedPhotos() =
    if (Build.VERSION.SDK_INT >=
        Build.VERSION_CODES.UPSIDE_DOWN_CAKE
    ) {
        R.string.phone_refused
    } else {
        R.string.phone_refused_all
    }
