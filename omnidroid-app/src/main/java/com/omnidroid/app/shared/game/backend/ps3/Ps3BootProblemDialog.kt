package com.omnidroid.app.shared.game.backend.ps3

import android.app.Activity
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.dialog.DialogActionRole
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialogAction
import com.omnidroid.app.mobile.shared.compose.dialog.showOmnidroidDialog
import com.omnidroid.app.shared.game.backend.RequirementPickerLauncherActivity
import com.omnidroid.lib.backend.ps3.Ps3BackendDescriptor
import com.omnidroid.lib.backend.ps3.Ps3Files

/** A PS3 boot failure with the file that would most likely fix it. */
class Ps3BootFailure(
    message: String,
    val problem: Ps3Files.BootProblem?,
) : IllegalStateException(message)

/** Says which file a game is missing and opens the picker for it. [onClose] leaves the game. */
internal fun showPs3BootProblemDialog(
    activity: Activity,
    problem: Ps3Files.BootProblem,
    onClose: () -> Unit,
) {
    if (activity.isFinishing || activity.isDestroyed) {
        onClose()
        return
    }
    val title: Int
    val message: String
    val actionLabel: Int
    val action =
        when (problem) {
            is Ps3Files.BootProblem.MissingDiscKey -> {
                title = R.string.ps3_boot_disc_key_title
                message = activity.getString(R.string.ps3_boot_missing_disc_key)
                actionLabel = R.string.ps3_add_disc_key
                Ps3BackendDescriptor.discKeyAction(problem.isoBaseName)
            }
            is Ps3Files.BootProblem.WrongDiscKey -> {
                title = R.string.ps3_boot_disc_key_title
                message = activity.getString(R.string.ps3_boot_wrong_disc_key, problem.keyFileName)
                actionLabel = R.string.ps3_add_disc_key
                Ps3BackendDescriptor.discKeyAction(problem.isoBaseName)
            }
            is Ps3Files.BootProblem.MissingLicense -> {
                title = R.string.ps3_boot_license_title
                message = activity.getString(R.string.ps3_boot_missing_license, problem.contentId)
                actionLabel = R.string.ps3_add_license
                Ps3BackendDescriptor.licenseAction(problem.contentId)
            }
        }
    var closed = false
    val close = {
        if (!closed) {
            closed = true
            onClose()
        }
    }
    val shown =
        showOmnidroidDialog(
            activity = activity,
            title = activity.getString(title),
            message = message,
            actions =
                listOf(
                    OmnidroidDialogAction(activity.getString(android.R.string.cancel), DialogActionRole.Cancel) {
                        close()
                    },
                    OmnidroidDialogAction(activity.getString(actionLabel)) {
                        RequirementPickerLauncherActivity.launch(activity, action)
                        close()
                    },
                ),
            onCancel = close,
            onDismiss = close,
        )
    if (shown == null) close()
}
