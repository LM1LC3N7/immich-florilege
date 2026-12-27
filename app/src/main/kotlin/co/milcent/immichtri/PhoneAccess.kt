package co.milcent.immichtri

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight

/** What Android asks the person for the photos of the phone. To be made before the activity starts. */
internal class PhoneAccess(
    private val activity: ComponentActivity,
    private val model: () -> TriViewModel,
) {
    private val permissions =
        activity.registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            val phone = PhoneGallery(activity)
            when {
                // Refused twice, Android does not ask any more: only its settings can change that.
                !phone.canRead && !activity.shouldShowRequestPermissionRationale(PhoneGallery.PERMISSIONS[0]) -> {
                    open(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                }

                phone.canRead && !phone.canManage -> {
                    manage()
                }
            }
            model().setPhone(true)
        }

    private val move =
        activity.registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
            model().phoneAnswered(it.resultCode == Activity.RESULT_OK)
        }

    fun allow() = permissions.launch(PhoneGallery.PERMISSIONS)

    /** Android then stops asking at each removal. */
    fun manage() = open(Settings.ACTION_REQUEST_MANAGE_MEDIA)

    fun start(state: PhoneState) {
        val request = state.request ?: return
        model().phoneAsked()
        move.launch(IntentSenderRequest.Builder(request).build())
    }

    private fun open(screen: String) {
        try {
            activity.startActivity(Intent(screen, Uri.fromParts("package", activity.packageName, null)))
        } catch (e: ActivityNotFoundException) {
            Log.w("TriPhotos", "No such screen in the settings: ${e.javaClass.simpleName}")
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
        // Once there is something to remove, and not at the first start: it would mean nothing yet.
        !state.trash || (phone.on == null && state.trashed == 0) || phone.on == false -> {}

        phone.on == null -> {
            PhoneBlock(stringResource(R.string.phone_title), stringResource(R.string.phone_text)) {
                BigButton(R.string.phone_yes, onClick = actions.allowPhone)
                TextButton({ actions.setPhone(false) }, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.phone_no))
                }
            }
        }

        !phone.canRead -> {
            PhoneBlock(stringResource(R.string.phone_title), stringResource(R.string.phone_refused)) {
                BigButton(R.string.phone_allow, onClick = actions.allowPhone)
            }
        }

        phone.waiting > 0 -> {
            val title = if (phone.waitingToTrash) R.plurals.phone_waiting else R.plurals.phone_waiting_back
            PhoneBlock(
                pluralStringResource(title, phone.waiting, phone.waiting),
                stringResource(R.string.phone_waiting_text),
            ) {
                BigButton(R.string.phone_go, onClick = actions.askPhone)
                TextButton(actions.managePhone, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.phone_manage))
                }
            }
        }
    }
}

@Composable
private fun PhoneBlock(
    title: String,
    text: String,
    buttons: @Composable () -> Unit,
) = Block {
    Text(title, fontWeight = FontWeight.SemiBold)
    Text(text)
    buttons()
}
