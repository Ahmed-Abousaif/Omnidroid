package com.omnidroid.app.shared.rumble

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.InputDevice
import com.omnidroid.app.mobile.feature.settings.SettingsManager
import com.omnidroid.app.shared.input.InputDeviceManager
import com.omnidroid.common.coroutines.safeCollect
import com.omnidroid.lib.library.SystemCoreConfig
import com.omnidroid.libretrodroid.RumbleEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart

@OptIn(ExperimentalCoroutinesApi::class)
class RumbleManager(
    applicationContext: Context,
    private val settingsManager: SettingsManager,
    private val inputDeviceManager: InputDeviceManager,
) {
    private val deviceVibrator = applicationContext.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator

    // Serial rumble work without owning a permanent Thread (unlike newSingleThreadContext).
    private val rumbleDispatcher = Dispatchers.Default.limitedParallelism(1)

    suspend fun collectAndProcessRumbleEvents(
        systemCoreConfig: SystemCoreConfig,
        rumbleEventsObservable: Flow<RumbleEvent>,
    ) {
        val enableRumble = settingsManager.enableRumble()
        val rumbleSupported = systemCoreConfig.rumbleSupported
        val vibrationIntensity = settingsManager.vibrationIntensity()

        if (!enableRumble || !rumbleSupported) {
            return
        }

        inputDeviceManager
            .getEnabledInputsObservable()
            .map { getVibrators(it) }
            .flatMapLatest { vibrators ->
                val motors = vibrators.map { RumbleMotor(VibratorOutput(it)) }
                flow<Unit> {
                    driveRumble(rumbleEventsObservable, motors, vibrationIntensity)
                }.onStart { stopAllVibrators(vibrators) }
                    .onCompletion { stopAllVibrators(vibrators) }
                    .flowOn(rumbleDispatcher)
            }.safeCollect { }
    }

    private fun stopAllVibrators(vibrators: List<Vibrator>) {
        vibrators.forEach {
            kotlin.runCatching { it.cancel() }
        }
    }

    private suspend fun getVibrators(gamePads: List<InputDevice>): List<Vibrator> {
        val enableDeviceRumble = settingsManager.enableDeviceRumble()

        return if (gamePads.isEmpty() && enableDeviceRumble) {
            listOf(deviceVibrator)
        } else {
            gamePads.map { it.vibrator }
        }
    }

    private class VibratorOutput(
        private val vibrator: Vibrator,
    ) : RumbleMotor.Output {
        private val hasAmplitudeControl by lazy {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && vibrator.hasAmplitudeControl()
        }

        override fun supportedAmplitude(amplitude: Int): Int =
            when {
                hasAmplitudeControl -> amplitude.coerceIn(0, MAX_AMPLITUDE)
                amplitude > LEGACY_MIN_RUMBLE_STRENGTH -> MAX_AMPLITUDE
                else -> 0
            }

        @Suppress("DEPRECATION")
        override fun start(amplitude: Int) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && hasAmplitudeControl) {
                vibrator.vibrate(VibrationEffect.createOneShot(MAX_RUMBLE_DURATION_MS, amplitude))
            } else {
                vibrator.vibrate(MAX_RUMBLE_DURATION_MS)
            }
        }

        override fun stop() = vibrator.cancel()
    }

    companion object {
        const val MAX_RUMBLE_DURATION_MS = 1000L
        const val DEFAULT_RUMBLE_STRENGTH = 0.5f
        const val LEGACY_MIN_RUMBLE_STRENGTH = 100
        internal const val MAX_AMPLITUDE = 255
    }
}
