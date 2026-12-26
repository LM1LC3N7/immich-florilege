package co.milcent.immichtri

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.IntentCompat
import kotlinx.coroutines.flow.MutableSharedFlow
import java.io.File
import java.io.IOException

/** Replaces the app by a newer version of itself, and by nothing else. */
class ApkInstaller(
    private val context: Context,
) {
    /**
     * Null when [file] is a newer version of this app signed with the same key. Android checks the signature
     * too; doing it first means that a file of somebody else never reaches the installer.
     */
    fun refusal(
        file: File,
        version: String,
    ): String? {
        val manager = context.packageManager
        val own = manager.getPackageInfo(context.packageName, SIGNERS)
        val new = manager.getPackageArchiveInfo(file.path, SIGNERS) ?: return "unreadable"
        return when {
            new.packageName != own.packageName -> "another app"
            new.longVersionCode <= own.longVersionCode -> "not newer"
            new.versionName?.substringBefore('-') != version -> "another version"
            signers(new).isEmpty() || signers(new) != signers(own) -> "another signature"
            else -> null
        }
    }

    private fun signers(info: PackageInfo): Set<String> =
        info.signingInfo
            ?.apkContentsSigners
            .orEmpty()
            .mapTo(HashSet()) { it.toCharsString() }

    /** Android closes the app when it succeeds, and asks the person the first time. */
    @Throws(IOException::class)
    fun install(file: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        params.setSize(file.length())
        params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("app", 0, file.length()).use { output ->
                    file.inputStream().use { it.copyTo(output) }
                    session.fsync(output)
                }
                val answer = Intent(context, InstallReceiver::class.java)
                // Android fills in the result, hence mutable; it can only reach our own receiver.
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                session.commit(PendingIntent.getBroadcast(context, id, answer, flags).intentSender)
            }
        } catch (e: IOException) {
            installer.abandonSession(id)
            throw e
        }
    }

    private companion object {
        const val SIGNERS = PackageManager.GET_SIGNING_CERTIFICATES
    }
}

/** What Android answers to an installation. Not exported. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val question =
                    IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
                context.startActivity(question.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }

            PackageInstaller.STATUS_SUCCESS -> {
                Log.i("TriPhotos", "Updated")
            }

            else -> {
                Log.w("TriPhotos", "Update refused by Android: $status")
                failures.tryEmit(status)
            }
        }
    }

    companion object {
        val failures = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    }
}
