package com.omnidroid.app.shared.displays

import android.app.Activity
import android.hardware.display.DisplayManager
import com.omnidroid.app.shared.displays.DisplayClient.Companion.currentDisplayId

/** The parts of the dashboard that belong to the game's activity rather than to the emulator. */
internal class SecondaryDisplayHost(
    private val activity: Activity,
    val onQuit: () -> Unit,
) {
    val refreshRate: Float
        get() =
            activity
                .getSystemService(DisplayManager::class.java)
                .getDisplay(activity.currentDisplayId())
                ?.refreshRate ?: 0f
}
