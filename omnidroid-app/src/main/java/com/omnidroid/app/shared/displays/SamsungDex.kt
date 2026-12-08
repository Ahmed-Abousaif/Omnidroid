package com.omnidroid.app.shared.displays

import android.content.Context
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Build

internal object SamsungDex {
    private const val DESKTOP_DISPLAY_CATEGORY = "com.samsung.android.hardware.display.category.DESKTOP"

    fun isActive(
        context: Context,
        configuration: Configuration,
    ): Boolean {
        if (!Build.MANUFACTURER.equals("samsung", ignoreCase = true)) return false
        if ((configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_DESK) return true

        // Samsung's configuration fields also cover standalone DeX on the device's own display.
        val desktopConfiguration =
            runCatching {
                val type = Configuration::class.java
                type.getField("semDesktopModeEnabled").getInt(configuration) ==
                    type.getField("SEM_DESKTOP_MODE_ENABLED").getInt(null)
            }.getOrDefault(false)
        if (desktopConfiguration) return true

        // Samsung exposes independently connected DeX sessions through this display category.
        val manager = context.getSystemService(DisplayManager::class.java)
        return runCatching { manager.getDisplays(DESKTOP_DISPLAY_CATEGORY).any { it.isValid } }.getOrDefault(false)
    }
}
