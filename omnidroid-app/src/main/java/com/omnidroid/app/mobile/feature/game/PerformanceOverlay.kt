package com.omnidroid.app.mobile.feature.game

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.omnidroid.R
import com.omnidroid.app.shared.game.BaseGameScreenViewModel
import com.omnidroid.app.shared.performance.CpuTemperatureReader
import com.omnidroid.app.shared.performance.GameMetricsSampler
import com.omnidroid.app.shared.performance.TemperatureReading
import com.omnidroid.app.shared.performance.TemperatureSource
import com.omnidroid.app.utils.android.settings.booleanPreferenceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Counters the in-game performance overlay can show. Each has its own switch, off by default. */
internal enum class PerformanceCounter(
    @get:StringRes val titleRes: Int,
    @get:StringRes val preferenceKeyRes: Int,
) {
    FPS(R.string.performance_overlay_fps, R.string.pref_key_show_fps),
    CPU_TEMP(R.string.performance_overlay_cpu_temperature, R.string.pref_key_show_cpu_temp),
    ;

    @Composable
    fun preference() = booleanPreferenceState(preferenceKeyRes, false)
}

/**
 * A small read-only pill with the enabled counters, e.g. "60 FPS · 52 °C". It has no pointer
 * input, so touches pass straight through to the controls and game underneath. A counter with no
 * reading is left out; with none at all nothing is drawn.
 */
@Composable
internal fun PerformanceOverlay(
    viewModel: BaseGameScreenViewModel,
    showFps: Boolean,
    showTemperature: Boolean,
    modifier: Modifier = Modifier,
) {
    val fps by rememberFps(viewModel, showFps)
    val temperature by rememberTemperature(showTemperature)
    val parts =
        listOfNotNull(
            fps?.let { stringResource(R.string.performance_overlay_fps_value, it.roundToInt()) },
            temperature?.let {
                val degrees = it.celsius.roundToInt()
                when (it.source) {
                    TemperatureSource.CPU -> stringResource(R.string.performance_overlay_cpu_value, degrees)
                    TemperatureSource.BATTERY -> stringResource(R.string.performance_overlay_battery_value, degrees)
                }
            },
        )
    if (parts.isEmpty()) {
        // Still lay out, empty, so the caller's measured height drops back instead of going stale.
        Box(modifier)
        return
    }
    // Same height as a shortcut button, so the pill lines up with a pinned shortcut bar.
    Box(modifier.defaultMinSize(minHeight = 48.dp), contentAlignment = Alignment.CenterStart) {
        Text(
            text = parts.joinToString(" · "),
            color = Color.White,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            modifier =
                Modifier
                    .clearAndSetSemantics {}
                    .background(Color(0x701B1B22), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/** Samples once a second while the screen is resumed and the counter is on. */
@Composable
private fun rememberFps(
    viewModel: BaseGameScreenViewModel,
    enabled: Boolean,
): State<Double?> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState<Double?>(null, viewModel, enabled, lifecycle) {
        value = null
        if (!enabled) return@produceState
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var lease: GameMetricsSampler.Lease? = null
            try {
                while (true) {
                    val profiled = GameMetricsSampler.supportsProfiling(viewModel.retroGameView.retroGameView)
                    if (profiled && lease == null) {
                        // The first window after profiling starts is partial: wait for a full one.
                        lease = GameMetricsSampler.shared.acquire()
                        value = null
                    } else {
                        if (!profiled) {
                            lease?.close()
                            lease = null
                        }
                        value = GameMetricsSampler.currentFps(viewModel)
                    }
                    delay(GameMetricsSampler.SAMPLE_INTERVAL_MS)
                }
            } finally {
                lease?.close()
                value = null
            }
        }
    }
}

/** Polls every two seconds on the IO dispatcher while the screen is resumed and the counter is on. */
@Composable
private fun rememberTemperature(enabled: Boolean): State<TemperatureReading?> {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val reader = remember(context) { CpuTemperatureReader(context) }
    return produceState<TemperatureReading?>(null, reader, enabled, lifecycle) {
        value = null
        if (!enabled) return@produceState
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                value = withContext(Dispatchers.IO) { reader.read() }
                delay(CpuTemperatureReader.POLL_INTERVAL_MS)
            }
        }
    }
}
