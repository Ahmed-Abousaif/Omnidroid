package com.omnidroid.app.shared.game

import android.content.Context
import android.widget.Toast
import androidx.preference.PreferenceManager
import com.omnidroid.R
import com.omnidroid.app.shared.game.view.LibretroDroidBridge

/**
 * Tilt options for cores that read motion sensors (mGBA): recentering, and taking tilt from a
 * controller's right stick. The runtime already falls back to the stick when the device has no
 * accelerometer; [PREF_TILT_WITH_STICK] makes it use the stick even when there is one.
 */
object MotionControls {
    const val PREF_TILT_WITH_STICK = "pref_key_tilt_with_right_stick"

    // LibretroDroid.MOTION_STICK_*; duplicated because older bundled runtimes lack the constants.
    internal const val MOTION_STICK_AUTO = 0
    internal const val MOTION_STICK_ALWAYS = 1

    fun stickMode(tiltWithStick: Boolean): Int = if (tiltWithStick) MOTION_STICK_ALWAYS else MOTION_STICK_AUTO

    fun applyStickMode(context: Context) {
        val tiltWithStick =
            PreferenceManager.getDefaultSharedPreferences(context).getBoolean(PREF_TILT_WITH_STICK, false)
        LibretroDroidBridge.setMotionStickMode(stickMode(tiltWithStick))
    }

    fun recenter(context: Context) {
        val message =
            when {
                LibretroDroidBridge.isMotionStickActive() -> R.string.tilt_recenter_stick
                LibretroDroidBridge.recenterMotionSensors() -> R.string.tilt_recentered
                else -> R.string.tilt_recenter_unavailable
            }
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
}
