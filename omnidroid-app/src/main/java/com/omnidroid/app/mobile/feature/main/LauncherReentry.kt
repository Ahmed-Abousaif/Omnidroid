package com.omnidroid.app.mobile.feature.main

import android.app.Activity
import android.app.ActivityManager
import android.content.Intent

/**
 * Tapping the app icon when Omnidroid's task was first opened another way, such as a game shortcut, makes
 * Android place a second library on top of a running game. That copy closes at once so the game shows.
 */
internal object LauncherReentry {
    fun isPlainLauncherStart(
        action: String?,
        categories: Set<String>?,
    ): Boolean =
        action == Intent.ACTION_MAIN &&
            categories.orEmpty().any { it == Intent.CATEGORY_LAUNCHER || it == Intent.CATEGORY_LEANBACK_LAUNCHER }

    /** True when [activity] is such a duplicate and was finished. */
    fun finishIfDuplicate(activity: Activity): Boolean {
        if (activity.isTaskRoot || !isPlainLauncherStart(activity.intent.action, activity.intent.categories)) return false
        // Only inside Omnidroid's own task. Another app's task keeps the library it asked for.
        val ownTask =
            activity.getSystemService(ActivityManager::class.java)?.appTasks.orEmpty()
                .any { runCatching { it.taskInfo?.taskId }.getOrNull() == activity.taskId }
        if (ownTask) activity.finish()
        return ownTask
    }
}
