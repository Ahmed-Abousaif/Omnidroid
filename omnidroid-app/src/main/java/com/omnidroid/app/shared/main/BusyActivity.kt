package com.omnidroid.app.shared.main

import android.app.Activity

interface BusyActivity {
    fun activity(): Activity

    fun isBusy(): Boolean

    /** Games wait for a save sync, so they don't start from a save that's about to change. */
    fun isSyncingSaves(): Boolean
}
