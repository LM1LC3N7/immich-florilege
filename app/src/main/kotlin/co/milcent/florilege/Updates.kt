package co.milcent.florilege

import android.app.Application
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** The next version of the app: found ([Releases]), then installed ([ApkInstaller]) when the person wants it. */
internal class Updates(
    private val application: Application,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<UiState>,
    private val options: SharedPreferences,
    private val access: Access,
    private val asking: Asking,
    private val journal: Journal,
) {
    private val releases = Releases(BuildConfig.UPDATE_URL)
    private var checkedAt = 0L

    /** Android tells later that it could not install. */
    fun follow() {
        scope.launch {
            InstallReceiver.failures.collect {
                state.update { it.copy(update = it.update?.copy(step = Update.Step.FAILED)) }
            }
        }
    }

    /** The app is on screen again: not at each return. */
    fun checkAgain() {
        if (checkedAt == 0L || SystemClock.elapsedRealtime() - checkedAt > REST) check()
    }

    /** [asked]: the person wants an answer now. */
    fun check(asked: Boolean = false) {
        if (state.value.checkUpdates != true || state.value.update != null) return
        checkedAt = SystemClock.elapsedRealtime()
        if (asked) state.update { it.copy(updateSearch = UpdateSearch.RUNNING) }
        scope.launch {
            val result =
                try {
                    val release = withContext(Dispatchers.IO) { releases.newerThan(BuildConfig.VERSION_NAME) }
                    state.update { it.copy(update = release?.let(::Update)) }
                    UpdateSearch.NONE
                } catch (e: IOException) {
                    journal.log("No update found", e)
                    UpdateSearch.FAILED
                }
            if (asked) state.update { it.copy(updateSearch = result) }
        }
    }

    /** Downloads, checks and installs; Android then closes the app. */
    fun install() {
        val update = state.value.update ?: return
        if (update.step == Update.Step.WORKING) return
        if (!access.canInstall) return asking.ask(Ask.INSTALL, ::install)
        state.update { it.copy(update = update.copy(step = Update.Step.WORKING)) }
        scope.launch {
            val done = withContext(Dispatchers.IO) { install(update.release) }
            if (!done) state.update { it.copy(update = update.copy(step = Update.Step.FAILED)) }
        }
    }

    private fun install(release: Release): Boolean {
        // Private to the app: nobody can swap it between the check and the installation.
        val file = File(application.noBackupFilesDir, "update.apk")
        return try {
            releases.download(release, file)
            val installer = ApkInstaller(application)
            val refusal = installer.refusal(file, release.version)
            if (refusal == null) installer.install(file) else journal.log("Update refused: $refusal", null)
            refusal == null
        } catch (e: IOException) {
            journal.log("Update failed", e)
            false
        } finally {
            if (!file.delete()) journal.log("Update file not removed", null)
        }
    }

    fun setCheck(on: Boolean) {
        options.edit { putBoolean(Stored.CHECK_UPDATES, on) }
        state.update { it.copy(checkUpdates = on, update = null) }
        check()
    }

    private companion object {
        const val REST = 12 * 3_600_000L
    }
}
