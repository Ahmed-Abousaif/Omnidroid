package com.omnidroid.app.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import timber.log.Timber
import java.io.File

class AppUpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, NO_SESSION)
        val prefs = AppUpdatePreferences(context)
        when (InstallResultAction.from(status, sessionId, prefs.activeInstallSessionId)) {
            InstallResultAction.CONFIRM_WITH_USER -> {
                val confirm =
                    if (android.os.Build.VERSION.SDK_INT >= 33) {
                        intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(Intent.EXTRA_INTENT)
                    }
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(confirm)
                }
            }
            InstallResultAction.DISCARD_STALE -> {
                // A superseded session asking for confirmation: drop it so it never shows a second dialog.
                Timber.i("Abandoning stale update session $sessionId")
                runCatching { context.packageManager.packageInstaller.abandonSession(sessionId) }
            }
            InstallResultAction.IGNORE -> {
                Timber.i("Ignoring update result status=$status for stale session $sessionId")
            }
            InstallResultAction.INSTALLED -> {
                Timber.i("App update installed successfully")
                prefs.activeInstallSessionId = null
                deletePendingApk(prefs)
                AppUpdateBus.notify(InstallOutcome.Installed)
            }
            InstallResultAction.CANCELLED -> {
                Timber.i("App update cancelled by the user")
                prefs.activeInstallSessionId = null
                deletePendingApk(prefs)
                AppUpdateBus.notify(InstallOutcome.Cancelled)
            }
            InstallResultAction.FAILED -> {
                Timber.w("App update install failed: status=$status message=$message")
                prefs.activeInstallSessionId = null
                deletePendingApk(prefs)
                AppUpdateBus.notify(InstallOutcome.Failed(message))
            }
        }
    }

    private fun deletePendingApk(prefs: AppUpdatePreferences) {
        val path = prefs.pendingApkPath
        prefs.pendingApkPath = null
        if (path != null) {
            runCatching { File(path).delete() }
        }
    }

    companion object {
        const val ACTION = "com.omnidroid.app.update.INSTALL_RESULT"
        private const val NO_SESSION = -1
    }
}

/**
 * What the install receiver does with one PackageInstaller status broadcast. Only results for the session
 * the updater started last count; any other session was superseded and must stay silent, so it can neither
 * open another confirmation dialog nor report a failure while the real install goes ahead.
 */
internal enum class InstallResultAction {
    CONFIRM_WITH_USER,
    DISCARD_STALE,
    IGNORE,
    INSTALLED,
    CANCELLED,
    FAILED,
    ;

    companion object {
        fun from(
            status: Int,
            sessionId: Int,
            activeSessionId: Int?,
        ): InstallResultAction {
            val isActive = activeSessionId != null && sessionId == activeSessionId
            return when {
                status == PackageInstaller.STATUS_SUCCESS ->
                    if (isActive || activeSessionId == null) INSTALLED else IGNORE
                !isActive -> if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) DISCARD_STALE else IGNORE
                status == PackageInstaller.STATUS_PENDING_USER_ACTION -> CONFIRM_WITH_USER
                status == PackageInstaller.STATUS_FAILURE_ABORTED -> CANCELLED
                else -> FAILED
            }
        }
    }
}

/** What finished, as the install receiver reports it to the active [GitHubAppUpdater]. */
sealed class InstallOutcome {
    data object Installed : InstallOutcome()

    data object Cancelled : InstallOutcome()

    data class Failed(
        val message: String?,
    ) : InstallOutcome()
}

/**
 * Tiny bridge so the install [BroadcastReceiver] can push results into the active [GitHubAppUpdater].
 */
object AppUpdateBus {
    @Volatile
    private var listener: ((InstallOutcome) -> Unit)? = null

    fun setListener(block: ((InstallOutcome) -> Unit)?) {
        listener = block
    }

    fun notify(outcome: InstallOutcome) {
        listener?.invoke(outcome)
    }
}
