package com.omnidroid.app.shared.game.viewmodel

import androidx.core.content.edit
import kotlinx.coroutines.flow.first
import android.content.Context
import android.content.SharedPreferences
import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.omnidroid.R
import com.omnidroid.app.mobile.feature.settings.SettingsManager
import com.omnidroid.app.shared.game.view.measureAspectRatio
import com.omnidroid.app.shared.rumble.RumbleManager
import com.omnidroid.app.shared.settings.HapticFeedbackMode
import com.omnidroid.app.tv.shared.TVHelper
import com.omnidroid.common.coroutines.launchOnState
import com.omnidroid.common.coroutines.safeCollect
import com.omnidroid.lib.controller.ControllerConfig
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.SystemCoreConfig
import com.omnidroid.lib.library.SystemID
import com.omnidroid.libretrodroid.GLRetroView
import com.omnidroid.libretrodroid.GLRetroView.Companion.MOTION_SOURCE_ANALOG_LEFT
import com.omnidroid.libretrodroid.GLRetroView.Companion.MOTION_SOURCE_ANALOG_RIGHT
import com.omnidroid.libretrodroid.GLRetroView.Companion.MOTION_SOURCE_DPAD
import com.omnidroid.touchinput.radial.layouts.shared.ComposeTouchLayouts
import com.omnidroid.touchinput.radial.settings.TouchControllerID
import com.omnidroid.touchinput.radial.settings.TouchControllerSettingsManager
import gg.padkit.haptics.HapticEffect
import gg.padkit.haptics.createAndroidHapticFeedback
import gg.padkit.inputevents.InputEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class GameViewModelTouchControls(
    private val appContext: Context,
    private val settingsManager: SettingsManager,
    private val touchControllerSettingsManager: TouchControllerSettingsManager,
    private val retroGameView: GameViewModelRetroGameView,
    private val inputs: GameViewModelInput,
    private val sideEffects: GameViewModelSideEffects,
    private val scope: CoroutineScope,
    private val systemId: SystemID,
    private val systemCoreConfig: SystemCoreConfig,
    private val sharedPreferences: SharedPreferences,
    private val hasTouchScreen: Boolean,
) : DefaultLifecycleObserver {
    private val touchControlId = MutableStateFlow(TouchControllerID.GB)
    private val screenOrientation = MutableStateFlow(TouchControllerSettingsManager.Orientation.PORTRAIT)
    private val menuPressed = MutableStateFlow(false)
    private val hapticFeedbackMode = MutableStateFlow(HapticFeedbackMode.NONE)
    private val vibrationIntensity = MutableStateFlow(RumbleManager.DEFAULT_RUMBLE_STRENGTH)
    private val virtualPadOpacity = MutableStateFlow(DEFAULT_PAD_OPACITY)
    private val hostHapticFeedback by lazy { createAndroidHapticFeedback(appContext) }
    private val forceHideTouchControls = MutableStateFlow(false)

    private val screenLayoutController =
        TouchScreenLayoutController(
            sharedPreferences = sharedPreferences,
            systemId = systemId,
            coreId = systemCoreConfig.coreID,
        )
    private val screenLayoutRevision = MutableStateFlow(0)
    private val reportedAspect = MutableStateFlow<Float?>(null)

    private var loadingMenuJob: Job? = null
    private var menuHintShown = false
    private var touchPreferencesJob: Job? = null
    private val touchPreferenceKeys =
        setOf(
            appContext.getString(R.string.pref_key_haptic_feedback_mode),
            appContext.getString(R.string.pref_key_vibration_intensity),
            appContext.getString(R.string.pref_key_virtual_pad_opacity),
        )

    private val prefListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            screenLayoutRevision.value++
            if (key == null || key in touchPreferenceKeys) refreshTouchPreferences()
        }

    override fun onCreate(owner: LifecycleOwner) {
        sharedPreferences.registerOnSharedPreferenceChangeListener(prefListener)
        owner.launchOnState(Lifecycle.State.CREATED) {
            getTouchControllerConfig().safeCollect {
                touchControlId.value = it.touchControllerID
            }
        }
        if (ReportedAspectRatio.isUsedBy(systemId)) {
            owner.launchOnState(Lifecycle.State.STARTED) { followReportedAspect() }
        }
        refreshTouchPreferences()
    }

    /** A core can change its shape at any time, so this measures again while frames keep coming. */
    private suspend fun followReportedAspect() {
        val view = retroGameView.retroGameViewFlow()
        view
            .getGLRetroEvents()
            .filterIsInstance<GLRetroView.GLRetroEvents.FrameRendered>()
            .conflate()
            .collect {
                view.measureAspectRatio { measured ->
                    reportedAspect.value = ReportedAspectRatio.update(reportedAspect.value, measured)
                }
                delay(ASPECT_CHECK_INTERVAL_MILLIS)
            }
    }

    private fun refreshTouchPreferences() {
        touchPreferencesJob?.cancel()
        touchPreferencesJob =
            scope.launch {
                val mode = HapticFeedbackMode.parse(settingsManager.hapticFeedbackMode())
                val intensity = settingsManager.vibrationIntensity()
                val opacity = settingsManager.virtualPadOpacity()
                hapticFeedbackMode.value = mode
                vibrationIntensity.value = if (intensity.isFinite()) intensity.coerceIn(0f, 1f) else 0f
                virtualPadOpacity.value = if (opacity.isFinite()) opacity.coerceIn(0f, 1f) else DEFAULT_PAD_OPACITY
            }
    }

    override fun onDestroy(owner: LifecycleOwner) {
        sharedPreferences.unregisterOnSharedPreferenceChangeListener(prefListener)
        touchPreferencesJob?.cancel()
        super.onDestroy(owner)
    }

    fun getTouchControlsSettings(): Flow<TouchControllerSettingsManager.Settings?> =
        combine(
            touchControlId,
            screenOrientation,
        ) { touchControlId, orientation -> touchControlId to orientation }
            .flatMapLatest { (touchControlId, orientation) ->
                touchControllerSettingsManager.observeSettings(touchControlId, orientation)
            }

    fun getTouchHapticFeedbackMode(): Flow<HapticFeedbackMode> = hapticFeedbackMode

    fun getTouchVibrationIntensity(): Flow<Float> = vibrationIntensity

    fun getVirtualPadOpacity(): Flow<Float> = virtualPadOpacity

    fun updateTouchControllerSettings(touchControllerSettings: TouchControllerSettingsManager.Settings) {
        scope.launch {
            touchControllerSettingsManager.storeSettings(
                touchControlId.value,
                screenOrientation.value,
                touchControllerSettings,
            )
        }
    }

    private val consoleLayout = MutableStateFlow<ConsoleScreenLayout?>(null)

    /** The touch screen is on a second display and this one shows only [ConsoleScreenLayout.mainRegion]. */
    private val splitConsoleScreens = MutableStateFlow(false)
    private var secondaryConsoleLayout: ConsoleScreenLayout? = null
    private var desktopConsoleMode = false

    internal fun setSecondaryConsoleLayout(layout: ConsoleScreenLayout?) {
        secondaryConsoleLayout = layout
        refreshConsoleLayout()
    }

    internal fun setDesktopConsoleMode(enabled: Boolean) {
        desktopConsoleMode = enabled
        refreshConsoleLayout()
    }

    private fun refreshConsoleLayout() {
        val layout =
            if (desktopConsoleMode) {
                ConsoleScreenLayout.forDesktop(
                    systemCoreConfig.coreID,
                    screenOrientation.value == TouchControllerSettingsManager.Orientation.LANDSCAPE,
                )
            } else {
                secondaryConsoleLayout
            }
        val split = !desktopConsoleMode && layout != null
        if (consoleLayout.value == layout && splitConsoleScreens.value == split) return
        retroGameView.setConsoleScreenLayout(layout)
        consoleLayout.value = layout
        splitConsoleScreens.value = split
        refreshLayout()
    }

    fun getGameAspectRatio(): Flow<Float> =
        combine(
            screenOrientation,
            screenLayoutRevision,
            consoleLayout,
            splitConsoleScreens,
            reportedAspect,
        ) { orientation, _, layout, split, reported ->
            when {
                layout == null ->
                    ReportedAspectRatio.choose(systemId, screenLayoutController.getAspectRatio(orientation), reported)
                split -> layout.mainScreenAspect
                else -> layout.frameAspect
            }
        }.distinctUntilChanged()

    /** DS/3DS single-screen layouts fill the display with pads overlaid, like PSP. */
    fun isSingleScreenLayout(): Flow<Boolean> =
        combine(screenLayoutRevision, consoleLayout, splitConsoleScreens) { _, layout, split ->
            split || (layout == null && screenLayoutController.isSingleScreen())
        }.distinctUntilChanged()

    fun getTouchScreenRegion(): Flow<TouchScreenRegion?> =
        combine(
            screenOrientation,
            screenLayoutRevision,
            consoleLayout,
            splitConsoleScreens,
        ) { orientation, _, layout, split ->
            // Split: the touch screen is on the second display; the main one shows no touch area.
            if (split) null else layout?.touchRegion ?: screenLayoutController.getTouchScreenRegion(orientation)
        }.distinctUntilChanged()

    /** Both screens of the frame on this display, or null when it shows only one. */
    internal fun getScreenSplit(): Flow<DualScreenSplit?> =
        combine(
            screenOrientation,
            screenLayoutRevision,
            consoleLayout,
            splitConsoleScreens,
        ) { orientation, _, layout, split ->
            if (split) null else layout?.split ?: screenLayoutController.getScreenSplit(orientation)
        }.distinctUntilChanged()

    internal fun getScreenLayoutRevision() = screenLayoutRevision

    fun refreshLayout() {
        screenLayoutRevision.value++
    }

    /**
     * On-screen layout button and gamepad shortcut. DS/3DS: both screens <-> top screen only,
     * and in landscape big top screen -> big bottom screen -> top screen only.
     * Wii U: TV <-> dual. Disabled while a second display or desktop mode fixes the layout.
     */
    fun cycleScreenLayout() {
        if (consoleLayout.value != null) return
        if (!screenLayoutController.supportsToggle()) return
        val variables = screenLayoutController.cycle(screenOrientation.value)
        screenLayoutRevision.value++
        if (variables.isNotEmpty()) {
            retroGameView.applyCoreVariables(variables)
        }
    }

    fun updateScreenOrientation(orientation: TouchControllerSettingsManager.Orientation) {
        screenOrientation.value = orientation
        if (desktopConsoleMode) refreshConsoleLayout()
        screenLayoutRevision.value++
        if (hasTouchScreen && screenLayoutController.supportsToggle()) {
            val variables = screenLayoutController.onOrientationChanged(orientation)
            if (variables.isNotEmpty()) {
                retroGameView.applyCoreVariables(variables)
            }
        }
    }

    fun isTouchControllerVisible(): Flow<Boolean> {
        if (TVHelper.isTV(appContext)) {
            return flowOf(false)
        }
        return combine(
            inputs.getEnabledInputDevices(),
            forceHideTouchControls,
        ) { devices, forceHide ->
            devices.isEmpty() && !forceHide
        }
    }

    fun isForceHideTouchControls(): Flow<Boolean> = forceHideTouchControls

    fun toggleForceHideTouchControls() {
        forceHideTouchControls.value = !forceHideTouchControls.value
    }

    fun showTouchControls() {
        forceHideTouchControls.value = false
    }

    fun getTouchControllerConfig(): Flow<ControllerConfig> =
        inputs
            .getControllerConfigState()
            .map { it[0] }
            .filterNotNull()
            .distinctUntilChanged()

    fun handleVirtualInputEvent(events: List<InputEvent>) {
        val menuEvent = events.firstOrNull { it is InputEvent.Button && it.id == KeyEvent.KEYCODE_BUTTON_MODE }
        if (menuEvent != null) {
            onMenuPressed((menuEvent as InputEvent.Button).pressed)
        }

        events.forEach { event ->
            when (event) {
                is InputEvent.Button -> {
                    // The menu button belongs to the host. Forwarding it also opens
                    // an embedded emulator menu on native backends.
                    if (event.id == KeyEvent.KEYCODE_BUTTON_MODE) return@forEach
                    if (handleHostButton(event)) {
                        return@forEach
                    }
                    handleVirtualInputButton(event)
                }

                is InputEvent.DiscreteDirection -> {
                    val dir = if (event.direction.isSpecified) event.direction else Offset.Zero
                    handleVirtualInputDirection(event.id, dir.x, -dir.y)
                }

                is InputEvent.ContinuousDirection -> {
                    val dir = if (event.direction.isSpecified) event.direction else Offset.Zero
                    handleVirtualInputDirection(event.id, dir.x, -dir.y)
                }
            }
        }
    }

    private fun handleHostButton(event: InputEvent.Button): Boolean {
        if (!hasTouchScreen) {
            return event.id == ComposeTouchLayouts.HOST_KEY_SCREEN_LAYOUT ||
                event.id == ComposeTouchLayouts.HOST_KEY_HIDE_PADS ||
                event.id == ComposeTouchLayouts.HOST_KEY_CLOSE_LID
        }

        return when (event.id) {
            ComposeTouchLayouts.HOST_KEY_SCREEN_LAYOUT -> {
                if (event.pressed && screenLayoutController.supportsToggle()) {
                    playTouchHapticForButton(true)
                    cycleScreenLayout()
                }
                true
            }
            ComposeTouchLayouts.HOST_KEY_HIDE_PADS -> {
                if (event.pressed) {
                    playTouchHapticForButton(true)
                    toggleForceHideTouchControls()
                }
                true
            }
            ComposeTouchLayouts.HOST_KEY_CLOSE_LID -> {
                playTouchHapticForButton(event.pressed)
                val action = if (event.pressed) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP
                if (systemCoreConfig.coreID == CoreID.MELONDS_DS) {
                    if (event.pressed) {
                        retroGameView.retroGameView?.sendKeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_L2)
                        retroGameView.retroGameView?.sendKeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_Y)
                    } else {
                        retroGameView.retroGameView?.sendKeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_Y)
                        retroGameView.retroGameView?.sendKeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_L2)
                    }
                } else {
                    retroGameView.retroGameView?.sendKeyEvent(action, KeyEvent.KEYCODE_BUTTON_THUMBL)
                }
                true
            }
            else -> false
        }
    }

    fun playTouchHapticForButton(pressed: Boolean) {
        val mode = hapticFeedbackMode.value
        if (mode == HapticFeedbackMode.NONE) return
        if (!pressed && mode != HapticFeedbackMode.PRESS_RELEASE) return
        hostHapticFeedback.generate(
            if (pressed) HapticEffect.PRESS else HapticEffect.RELEASE,
            vibrationIntensity.value,
        )
    }

    private fun onMenuPressed(pressed: Boolean) {
        menuPressed.value = pressed
        val openingMenu = loadingMenuJob?.isActive == true
        loadingMenuJob?.cancel()
        loadingMenuJob = null

        if (pressed) {
            loadingMenuJob =
                scope.launch {
                    delay(MENU_LOADING_ANIMATION_MILLIS.toLong())
                    if (!sharedPreferences.getBoolean(KEY_MENU_HOLD_LEARNED, false)) {
                        sharedPreferences.edit { putBoolean(KEY_MENU_HOLD_LEARNED, true) }
                    }
                    sideEffects.showMenu()
                }
        } else if (openingMenu) {
            // Let go before the menu opened: a tap does nothing, so say what does.
            sideEffects.showToast(appContext.getString(R.string.game_toast_keep_holding_menu))
        }
    }

    /** Explains the on-screen menu button at the start of a game until it has been used once. */
    suspend fun showMenuHint() {
        if (menuHintShown || sharedPreferences.getBoolean(KEY_MENU_HOLD_LEARNED, false)) return
        if (!isTouchControllerVisible().first()) return
        menuHintShown = true
        sideEffects.showToast(appContext.getString(R.string.game_toast_hold_menu))
    }

    fun isMenuPressed(): Flow<Boolean> = menuPressed

    private fun handleVirtualInputButton(event: InputEvent.Button) {
        if (event.pressed && systemId in MSX_SYSTEMS) {
            retroGameView.retroGameView?.setControllerType(0, 257)
        }
        val action = if (event.pressed) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP
        retroGameView.retroGameView?.sendKeyEvent(action, event.id)
    }

    private fun handleVirtualInputDirection(
        id: Int,
        xAxis: Float,
        yAxis: Float,
    ) {
        when (id) {
            ComposeTouchLayouts.MOTION_SOURCE_DPAD -> {
                retroGameView.retroGameView?.sendMotionEvent(GLRetroView.MOTION_SOURCE_DPAD, xAxis, yAxis)
            }

            ComposeTouchLayouts.MOTION_SOURCE_LEFT_STICK -> {
                retroGameView.retroGameView?.sendMotionEvent(
                    MOTION_SOURCE_ANALOG_LEFT,
                    xAxis,
                    yAxis,
                )
            }

            ComposeTouchLayouts.MOTION_SOURCE_RIGHT_STICK -> {
                retroGameView.retroGameView?.sendMotionEvent(
                    MOTION_SOURCE_ANALOG_RIGHT,
                    xAxis,
                    yAxis,
                )
            }

            ComposeTouchLayouts.MOTION_SOURCE_DPAD_AND_LEFT_STICK -> {
                retroGameView.retroGameView?.sendMotionEvent(
                    MOTION_SOURCE_ANALOG_LEFT,
                    xAxis,
                    yAxis,
                )
                retroGameView.retroGameView?.sendMotionEvent(MOTION_SOURCE_DPAD, xAxis, yAxis)
            }

            ComposeTouchLayouts.MOTION_SOURCE_RIGHT_DPAD -> {
                retroGameView.retroGameView?.sendMotionEvent(
                    MOTION_SOURCE_ANALOG_RIGHT,
                    xAxis,
                    yAxis,
                )
            }
        }
    }

    companion object {
        const val MENU_LOADING_ANIMATION_MILLIS = 500
        private const val ASPECT_CHECK_INTERVAL_MILLIS = 250L
        private const val KEY_MENU_HOLD_LEARNED = "game_menu_hold_learned"
        private val MSX_SYSTEMS = setOf(SystemID.MSX, SystemID.MSX2)
        private const val DEFAULT_PAD_OPACITY = 1f
    }
}
