package com.omnidroid.app.mobile.feature.main

import android.content.Intent

/**
 * Whether this MainActivity start is the user opening the app from a launcher, the only start
 * that may resume the last game. Recreations and Recents restores (which bring back the screen
 * the user left) are excluded.
 */
internal fun isLauncherOpen(
    freshStart: Boolean,
    action: String?,
    categories: Set<String>?,
    flags: Int,
): Boolean =
    freshStart &&
        action == Intent.ACTION_MAIN &&
        (flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0 &&
        categories.orEmpty().any {
            it == Intent.CATEGORY_LAUNCHER || it == Intent.CATEGORY_LEANBACK_LAUNCHER
        }
