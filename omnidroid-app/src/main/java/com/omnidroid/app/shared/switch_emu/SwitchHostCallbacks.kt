// Retain the established switch_emu package for existing imports.
@file:Suppress("ktlint:standard:package-name")

package com.omnidroid.app.shared.switch_emu

import androidx.annotation.Keep
import com.omnidroid.R
import com.omnidroid.app.shared.nativehost.GuestDialogHost
import com.omnidroid.app.shared.nativehost.GuestDialogs
import com.omnidroid.app.shared.nativehost.NativeHostEvents

/** Static JNI entry points for the Eden engine's host callbacks. */
@Keep
internal object SwitchHostCallbacks {
    val dialogs =
        GuestDialogHost(
            GuestDialogs.Labels(R.string.switch_guest_message_title, R.string.switch_guest_message_title),
        ) { token, status, text -> EdenNative.dialogResult(token, status, text) }

    @Volatile var onFirstFrame: (() -> Unit)? = null

    val events =
        NativeHostEvents(
            "Eden",
            "switch",
            dialogs,
        ) { port, large, small -> EdenRumble.onHostRumble(port, large, small) }

    @JvmStatic fun onLog(
        severity: Int,
        message: String,
    ) = events.log(severity, message)

    @JvmStatic fun onProgress(
        id: Long,
        value: Long,
        maximum: Long,
        message: String,
    ) = events.progress(id, value, maximum, message)

    @JvmStatic fun onInstalled(
        id: Long,
        result: Int,
        message: String,
    ) = events.installed(id, result, message)

    @JvmStatic fun onProperty(
        key: String,
        value: String,
    ) {
        if (key == "first_frame") onFirstFrame?.invoke() else events.property(key, value)
    }

    @JvmStatic fun onDialog(
        token: Long,
        kind: Int,
        json: String,
    ) = events.dialog(token, kind, json)

    @JvmStatic fun onRumble(
        port: Int,
        large: Int,
        small: Int,
    ) = events.rumble(port, large, small)
}
