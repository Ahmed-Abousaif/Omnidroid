package com.omnidroid.app.mobile.feature.gamemenu

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.omnidroid.R
import com.omnidroid.app.mobile.feature.game.PerformanceCounter
import com.omnidroid.app.mobile.shared.compose.sidemenu.MenuSection
import com.omnidroid.app.mobile.shared.compose.sidemenu.MenuToggle
import com.omnidroid.app.mobile.shared.compose.sidemenu.SideMenuPage
import com.omnidroid.app.shared.performance.CpuTemperatureReader
import com.omnidroid.app.shared.performance.TemperatureSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Which temperature this device can show in the overlay; null until the sensors have been probed. */
private sealed interface TemperatureSupport {
    data class Available(
        val source: TemperatureSource,
    ) : TemperatureSupport

    data object Unavailable : TemperatureSupport
}

@Composable
internal fun GameMenuPerformanceOverlayScreen() {
    val context = LocalContext.current
    val support by produceState<TemperatureSupport?>(null, context) {
        value =
            withContext(Dispatchers.IO) {
                CpuTemperatureReader(context).read()?.let { TemperatureSupport.Available(it.source) }
                    ?: TemperatureSupport.Unavailable
            }
    }
    SideMenuPage("game-performance-overlay") {
        MenuSection("counters") {
            val showFps = PerformanceCounter.FPS.preference()
            MenuToggle(
                id = PerformanceCounter.FPS.name,
                title = {
                    TitleWithSummary(
                        stringResource(PerformanceCounter.FPS.titleRes),
                        stringResource(R.string.performance_overlay_fps_summary),
                    )
                },
                value = showFps.value,
            ) { showFps.value = it }

            val showTemperature = PerformanceCounter.CPU_TEMP.preference()
            val unavailable = support == TemperatureSupport.Unavailable
            val summary =
                when (val current = support) {
                    null -> null
                    TemperatureSupport.Unavailable -> R.string.performance_overlay_temperature_unavailable
                    is TemperatureSupport.Available ->
                        when (current.source) {
                            TemperatureSource.CPU -> R.string.performance_overlay_temperature_cpu
                            TemperatureSource.BATTERY -> R.string.performance_overlay_temperature_battery
                        }
                }
            MenuToggle(
                id = PerformanceCounter.CPU_TEMP.name,
                title = {
                    TitleWithSummary(
                        stringResource(PerformanceCounter.CPU_TEMP.titleRes),
                        summary?.let { stringResource(it) },
                    )
                },
                value = showTemperature.value && !unavailable,
                enabled = !unavailable,
            ) { showTemperature.value = it }
        }
    }
}

@Composable
private fun TitleWithSummary(
    title: String,
    summary: String?,
) {
    Column {
        Text(title)
        if (summary != null) {
            Text(summary, style = MaterialTheme.typography.bodySmall)
        }
    }
}
