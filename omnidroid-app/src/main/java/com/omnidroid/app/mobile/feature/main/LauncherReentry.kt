package com.omnidroid.app.mobile.feature.main

import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import android.os.Build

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
            categories.orEmpty().any {
                it == Intent.CATEGORY_LAUNCHER || it == Intent.CATEGORY_LEANBACK_LAUNCHER
            }

    /** `RecentTaskInfo.taskId` exists from API 29; earlier versions keep the same id in `persistentId`. */
    @Suppress("DEPRECATION")
    fun taskIdOf(info: ActivityManager.RecentTaskInfo): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) info.taskId else info.persistentId

    private fun ownId(task: ActivityManager.AppTask): Int? = runCatching { task.taskInfo?.let(::taskIdOf) }.getOrNull()

    /** True when [activity] is such a duplicate and was finished. */
    fun finishIfDuplicate(activity: Activity): Boolean {
        val intent = activity.intent
        if (activity.isTaskRoot || !isPlainLauncherStart(intent.action, intent.categories)) return false
        // Only inside Omnidroid's own task. Another app's task keeps the library it asked for.
        val tasks = activity.getSystemService(ActivityManager::class.java)?.appTasks.orEmpty()
        val ownTask = tasks.any { task -> ownId(task) == activity.taskId }
        if (ownTask) activity.finish()
        return ownTask
    }
}
