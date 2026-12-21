package com.omnidroid.app.shared.ps3

import android.app.Activity
import com.omnidroid.R
import com.omnidroid.app.shared.nativehost.GuestDialogHost
import com.omnidroid.app.shared.nativehost.GuestDialogs

/** PS3 guest-system requests rendered by Omnidroid, with no emulator frontend. */
internal object Ps3GuestDialogs {
    private val host =
        GuestDialogHost(
            GuestDialogs.Labels(R.string.ps3_guest_message_title, R.string.ps3_guest_savedata_title),
        ) { token, status, text -> Armsx3Native.dialogResult(token, status, text) }

    fun attach(
        activity: Activity,
        respond: (Long, Int, String) -> Boolean = Armsx3Native::dialogResult,
    ): GuestDialogs = host.attach(activity, respond)

    fun deliver(
        token: Long,
        kind: Int,
        json: String,
    ) = host.deliver(token, kind, json)
}
