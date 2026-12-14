package com.omnidroid.app.shared.vita

import androidx.annotation.Keep
import com.omnidroid.R
import com.omnidroid.app.shared.nativehost.GuestDialogHost
import com.omnidroid.app.shared.nativehost.GuestDialogs
import com.omnidroid.app.shared.nativehost.NativeHostEvents
import com.omnidroid.lib.backend.vita.VitaBackendDescriptor

/** Static JNI entry points for the Vita engine's host callbacks. */
@Keep
internal object VitaHostCallbacks {
    val dialogs =
        GuestDialogHost(
            GuestDialogs.Labels(R.string.vita_guest_message_title, R.string.vita_guest_savedata_title),
        ) { token, status, text -> Vita3kNative.dialogResult(token, status, text) }

    val events = NativeHostEvents("Vita3K", VitaBackendDescriptor.PREFERENCES, dialogs)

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
    ) = events.property(key, value)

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
