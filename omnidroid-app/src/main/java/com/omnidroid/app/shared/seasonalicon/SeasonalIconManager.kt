package com.omnidroid.app.shared.seasonalicon

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.omnidroid.R
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import timber.log.Timber
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * Swaps the launcher icon by enabling exactly one `<activity-alias>`.
 *
 * Switching a launcher component can make some launchers restart the app or close its task, so the
 * switch only happens while none of the app's processes (UI or `:game`) are visible: shortly after
 * the main UI goes to the background, and from a daily background job.
 */
object SeasonalIconManager {
    private const val DAILY_WORK_NAME = "seasonal_icon_daily"
    private const val BACKGROUND_SETTLE_DELAY_MS = 2_000L

    /** Call once from the main process' Application.onCreate. */
    fun install(application: Application) {
        application.registerActivityLifecycleCallbacks(BackgroundWatcher(application))
        WorkManager
            .getInstance(application)
            .enqueueUniquePeriodicWork(
                DAILY_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<SeasonalIconWork>(1, TimeUnit.DAYS).build(),
            )
    }

    fun isEnabled(context: Context): Boolean =
        SharedPreferencesHelper
            .getSharedPreferences(context)
            .getBoolean(context.getString(R.string.pref_key_seasonal_app_icon), false)

    fun desiredIcon(
        context: Context,
        now: Calendar = Calendar.getInstance(),
    ): SeasonalIcon = if (isEnabled(context)) SeasonalIconRules.iconFor(now) else SeasonalIcon.DEFAULT

    /** Applies the desired icon unless the app is on screen. Safe to call from any thread. */
    fun applyIfIdle(context: Context) {
        if (isAnyAppProcessVisible(context)) return
        apply(context, desiredIcon(context))
    }

    private fun apply(
        context: Context,
        target: SeasonalIcon,
    ) {
        val pm = context.packageManager

        fun component(icon: SeasonalIcon) = ComponentName(context.packageName, icon.aliasName)

        fun isEnabled(icon: SeasonalIcon): Boolean =
            when (pm.getComponentEnabledSetting(component(icon))) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == SeasonalIcon.DEFAULT
                else -> false
            }

        val others = SeasonalIcon.entries.filter { it != target && isEnabled(it) }
        if (isEnabled(target) && others.isEmpty()) return

        try {
            // Enable the target first so there is never a moment with no launcher entry.
            pm.setComponentEnabledSetting(
                component(target),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
            others.forEach {
                pm.setComponentEnabledSetting(
                    component(it),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
            Timber.i("Launcher icon switched to $target")
        } catch (e: Exception) {
            Timber.w(e, "Unable to switch launcher icon to $target")
        }
    }

    private fun isAnyAppProcessVisible(context: Context): Boolean {
        val am = context.getSystemService(ActivityManager::class.java) ?: return true
        val uid = Process.myUid()
        return am.runningAppProcesses.orEmpty().any {
            it.uid == uid && it.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
        }
    }

    private class BackgroundWatcher(
        private val context: Context,
    ) : Application.ActivityLifecycleCallbacks {
        private val handler = Handler(Looper.getMainLooper())
        private var started = 0
        private val check = Runnable { Thread { applyIfIdle(context) }.start() }

        override fun onActivityStarted(activity: Activity) {
            started++
            handler.removeCallbacks(check)
        }

        override fun onActivityStopped(activity: Activity) {
            started = (started - 1).coerceAtLeast(0)
            // Wait for the process importance to settle before checking visibility.
            if (started == 0) handler.postDelayed(check, BACKGROUND_SETTLE_DELAY_MS)
        }

        override fun onActivityCreated(
            activity: Activity,
            savedInstanceState: Bundle?,
        ) = Unit

        override fun onActivityResumed(activity: Activity) = Unit

        override fun onActivityPaused(activity: Activity) = Unit

        override fun onActivitySaveInstanceState(
            activity: Activity,
            outState: Bundle,
        ) = Unit

        override fun onActivityDestroyed(activity: Activity) = Unit
    }
}

class SeasonalIconWork(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        SeasonalIconManager.applyIfIdle(applicationContext)
        return Result.success()
    }
}
