package com.omnidroid.app.shared.game

import android.app.Activity
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.dialog.DialogActionRole
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialogAction
import com.omnidroid.app.mobile.shared.compose.dialog.showOmnidroidDialog
import com.omnidroid.app.shared.game.backend.RequirementPickerLauncherActivity
import com.omnidroid.lib.backend.RequirementDescriptor
import com.omnidroid.lib.backend.RequirementItem

/** Asks for the first system file a console still needs, and opens the file picker for it. */
internal fun showMissingRequirementsDialog(
    activity: Activity,
    descriptor: RequirementDescriptor,
    unfulfilled: List<RequirementItem>,
) {
    if (activity.isFinishing || activity.isDestroyed) return
    val item = unfulfilled.firstOrNull() ?: return
    showOmnidroidDialog(
        activity = activity,
        title = activity.getString(descriptor.title),
        message = activity.getString(item.description),
        actions =
            listOf(
                OmnidroidDialogAction(activity.getString(android.R.string.cancel), DialogActionRole.Cancel),
                OmnidroidDialogAction(activity.getString(requirementActionLabel(item.id))) {
                    item.action?.let { RequirementPickerLauncherActivity.launch(activity, it) }
                },
            ),
    )
}

internal fun requirementActionLabel(requirementId: String): Int =
    when (requirementId) {
        "prod_keys" -> R.string.switch_keys_import_action
        "ps3_firmware" -> R.string.ps3_firmware_import_action
        else -> R.string.requirement_import_action
    }
