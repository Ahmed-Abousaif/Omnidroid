package com.omnidroid.app.shared.game.viewmodel

import android.content.Context
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.omnidroid.R
import com.omnidroid.app.shared.game.view.ComputerKeyboardInput
import com.omnidroid.app.shared.input.InputDeviceManager
import com.omnidroid.app.shared.input.InputKey
import com.omnidroid.app.shared.input.inputclass.getInputClass
import com.omnidroid.app.shared.input.inputclass.pressedGamepadAxisButtons
import com.omnidroid.app.shared.settings.ControllerConfigsManager
import com.omnidroid.app.shared.settings.GameShortcut
import com.omnidroid.app.shared.settings.GameShortcutType
import com.omnidroid.common.coroutines.launchOnState
import com.omnidroid.common.coroutines.safeCollect
import com.omnidroid.common.kotlin.toIndexedMap
import com.omnidroid.lib.controller.ControllerConfig
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.SystemCoreConfig
import com.omnidroid.lib.library.SystemID
import com.omnidroid.libretrodroid.Controller
import com.omnidroid.libretrodroid.GLRetroView
import com.omnidroid.libretrodroid.GLRetroView.Companion.MOTION_SOURCE_ANALOG_LEFT
import com.omnidroid.libretrodroid.GLRetroView.Companion.MOTION_SOURCE_ANALOG_RIGHT
import com.omnidroid.libretrodroid.GLRetroView.Companion.MOTION_SOURCE_DPAD
import com.omnidroid.touchinput.radial.sensors.TiltConfiguration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.launch
import timber.log.Timber
import kotlin.math.abs

class GameViewModelInput(
    private val appContext: Context,
    private val system: GameSystem,
    private val systemCoreConfig: SystemCoreConfig,
    private val inputDeviceManager: InputDeviceManager,
    private val controllerConfigsManager: ControllerConfigsManager,
    private val retroGameView: GameViewModelRetroGameView,
    private val sideEffects: GameViewModelSideEffects,
    private val scope: CoroutineScope,
    private val canRewind: () -> Boolean,
    onRewindHold: (Boolean) -> Unit,
) : DefaultLifecycleObserver {
    /** How one enabled controller reaches the core, rebuilt only when its profile or port's controller changes. */
    private class GamepadRoute(
        val deviceId: Int,
        val port: Int,
        val keyMap: GamepadKeyMap,
        val shortcuts: List<GameShortcut>,
    )

    /** What each held physical key was delivered as, so its release matches even if routing changed meanwhile. */
    private class HeldKeys(
        val port: Int,
    ) {
        val sent = IntArray(KEY_TABLE_SIZE) { NOT_HELD }
    }

    // Key and motion events arrive on the main thread and are handled there straight away: no
    // coroutine per event, no reordering, and the MotionEvent is read before Android recycles it.
    private var profiles: List<InputDeviceManager.GamepadProfile> = emptyList()
    private var routes: List<GamepadRoute> = emptyList()
    private val heldByDevice = mutableMapOf<Int, HeldKeys>()

    private val keyboardHeld = mutableSetOf<Int>()
    private val pressedShortcutKeys = mutableSetOf<Int>()
    private val pressedAxesByDevice = mutableMapOf<Int, Set<Int>>()
    private val rewindShortcut =
        GamepadRewindShortcut(onRewindHold) { keyCode ->
            retroGameView.retroGameView?.sendKeyEvent(KeyEvent.ACTION_UP, keyCode, 0)
        }

    private val controllerConfigsState = MutableStateFlow<Map<Int, ControllerConfig>>(mapOf())

    fun getAllTiltConfigurations(): List<TiltConfiguration> =
        controllerConfigsState.value[0]
            ?.tiltConfigurations
            ?: emptyList()

    fun getControllerConfigState(): Flow<Map<Int, ControllerConfig>> = controllerConfigsState

    fun refreshControllers() {
        scope.launch {
            try {
                val controllers = controllerConfigsManager.getControllerConfigs(system.id, systemCoreConfig)
                controllerConfigsState.value = controllers
            } catch (e: Exception) {
                Timber.e(e)
            }
        }
    }

    private fun sendStickMotions(
        event: MotionEvent,
        port: Int,
    ) {
        if (port < 0) return
        when (event.source) {
            InputDevice.SOURCE_JOYSTICK -> {
                if (controllerConfigsState.value[port]?.mergeDPADAndLeftStickEvents == true) {
                    sendMergedMotionEvents(event, port)
                } else {
                    sendSeparateMotionEvents(event, port)
                }
            }
        }
    }

    private fun sendMergedMotionEvents(
        event: MotionEvent,
        port: Int,
    ) {
        val xVal = strongest(event.getAxisValue(MotionEvent.AXIS_HAT_X), event.getAxisValue(MotionEvent.AXIS_X))
        val yVal = strongest(event.getAxisValue(MotionEvent.AXIS_HAT_Y), event.getAxisValue(MotionEvent.AXIS_Y))

        retroGameView.retroGameView?.sendMotionEvent(MOTION_SOURCE_DPAD, xVal, yVal, port)
        retroGameView.retroGameView?.sendMotionEvent(MOTION_SOURCE_ANALOG_LEFT, xVal, yVal, port)

        sendStickMotion(
            event,
            MOTION_SOURCE_ANALOG_RIGHT,
            MotionEvent.AXIS_Z,
            MotionEvent.AXIS_RZ,
            port,
        )
    }

    private fun sendStickMotion(
        event: MotionEvent,
        source: Int,
        xAxis: Int,
        yAxis: Int,
        port: Int,
    ) {
        retroGameView.retroGameView?.sendMotionEvent(source, event.getAxisValue(xAxis), event.getAxisValue(yAxis), port)
    }

    private fun strongest(
        a: Float,
        b: Float,
    ): Float = if (abs(b) > abs(a)) b else a

    private fun sendDPADMotion(
        event: MotionEvent,
        source: Int,
        xAxis: Int,
        yAxis: Int,
        port: Int,
    ) {
        retroGameView.retroGameView?.sendMotionEvent(
            source,
            event.getAxisValue(xAxis),
            event.getAxisValue(yAxis),
            port,
        )
    }

    private fun sendSeparateMotionEvents(
        event: MotionEvent,
        port: Int,
    ) {
        sendDPADMotion(
            event,
            MOTION_SOURCE_DPAD,
            MotionEvent.AXIS_HAT_X,
            MotionEvent.AXIS_HAT_Y,
            port,
        )
        sendStickMotion(
            event,
            MOTION_SOURCE_ANALOG_LEFT,
            MotionEvent.AXIS_X,
            MotionEvent.AXIS_Y,
            port,
        )
        sendStickMotion(
            event,
            MOTION_SOURCE_ANALOG_RIGHT,
            MotionEvent.AXIS_Z,
            MotionEvent.AXIS_RZ,
            port,
        )
    }

    fun sendKeyEvent(
        keyCode: Int,
        event: KeyEvent,
    ): Boolean {
        if (system.id in ComputerKeyboardInput.systems &&
            event.isFromSource(InputDevice.SOURCE_KEYBOARD) &&
            !event.isFromSource(InputDevice.SOURCE_GAMEPAD) &&
            !event.isFromSource(InputDevice.SOURCE_JOYSTICK) &&
            ComputerKeyboardInput.symbol(keyCode) != null
        ) {
            if (system.id in MSX_SYSTEMS) {
                retroGameView.retroGameView?.setControllerType(0, 3)
            }
            if (ComputerKeyboardInput.forward(retroGameView.retroGameView, event)) {
                val symbol = requireNotNull(ComputerKeyboardInput.symbol(keyCode))
                if (event.action == KeyEvent.ACTION_DOWN) keyboardHeld.add(symbol) else keyboardHeld.remove(symbol)
                return true
            }
        }
        if (event.isFromSource(InputDevice.SOURCE_GAMEPAD) && system.id in MSX_SYSTEMS) {
            retroGameView.retroGameView?.setControllerType(0, 257)
        }
        if (InputKey(keyCode) in event.device.getInputClass().getInputKeys()) {
            val action = event.action
            if (event.repeatCount == 0 && (action == KeyEvent.ACTION_DOWN || action == KeyEvent.ACTION_UP)) {
                val route = routeFor(event.deviceId)
                if (route != null) {
                    handleGamepadButton(route, keyCode, pressed = action == KeyEvent.ACTION_DOWN, fromAxis = false)
                }
            }
            return true
        }
        return false
    }

    fun sendMotionEvent(event: MotionEvent): Boolean {
        val route = routeFor(event.deviceId) ?: return true
        if (event.isFromSource(InputDevice.SOURCE_JOYSTICK)) {
            val current = event.pressedGamepadAxisButtons()
            val previous = pressedAxesByDevice[event.deviceId].orEmpty()
            if (current != previous) {
                pressedAxesByDevice[event.deviceId] = current
                for (keyCode in previous) {
                    if (keyCode !in current) handleGamepadButton(route, keyCode, pressed = false, fromAxis = true)
                }
                for (keyCode in current) {
                    if (keyCode !in previous) handleGamepadButton(route, keyCode, pressed = true, fromAxis = true)
                }
            }
        }
        sendStickMotions(event, route.port)
        return true
    }

    private fun routeFor(deviceId: Int): GamepadRoute? {
        val all = routes
        for (i in all.indices) if (all[i].deviceId == deviceId) return all[i]
        return null
    }

    /** Clears shortcut chords and lets go of every game button still held, e.g. when the menu takes focus. */
    fun resetGamepadShortcuts() {
        pressedShortcutKeys.clear()
        rewindShortcut.reset()
        releaseHeldButtons { true }
    }

    private inline fun releaseHeldButtons(shouldRelease: (deviceId: Int) -> Boolean) {
        val iterator = heldByDevice.entries.iterator()
        while (iterator.hasNext()) {
            val (deviceId, held) = iterator.next()
            if (!shouldRelease(deviceId)) continue
            held.sent.forEachIndexed { keyCode, sentKey ->
                if (sentKey != NOT_HELD) {
                    retroGameView.retroGameView?.sendKeyEvent(KeyEvent.ACTION_UP, sentKey, held.port)
                    held.sent[keyCode] = NOT_HELD
                }
            }
            iterator.remove()
        }
    }

    private fun rebuildRoutes() {
        val configs = controllerConfigsState.value
        routes =
            profiles.mapIndexed { port, profile ->
                val nintendoLabels = configs[port]?.nintendoFaceButtons == true
                GamepadRoute(
                    deviceId = profile.device.id,
                    port = port,
                    keyMap =
                        GamepadKeyMap.build(
                            profile.bindings.entries.associate { (input, output) -> input.keyCode to output.keyCode },
                            matchButtonLabels = profile.matchButtonLabels && nintendoLabels,
                        ),
                    shortcuts = profile.shortcuts,
                )
            }
    }

    fun getEnabledInputDevices(): Flow<List<InputDevice>> = inputDeviceManager.getEnabledInputsObservable()

    private fun updateControllers(controllers: Map<Int, ControllerConfig>) {
        val supportedControllers = retroGameView.retroGameView?.getControllers()?.toIndexedMap()
        if (supportedControllers.isNullOrEmpty()) {
            controllers.forEach { (port, config) ->
                val controllerId = config.libretroId ?: 1
                Timber.i("Controls setting fallback $port to $controllerId")
                retroGameView.retroGameView?.setControllerType(port, controllerId)
            }
            for (port in 1..3) {
                if (!controllers.containsKey(port)) {
                    retroGameView.retroGameView?.setControllerType(port, 0)
                }
            }
            return
        }

        supportedControllers.forEach { (port, supported) ->
            val config = controllers[port]
            if (config != null) {
                val controllerId = findControllerId(supported, config) ?: config.libretroId
                if (controllerId != null) {
                    Timber.i("Controls setting $port to $controllerId (${config.libretroDescriptor})")
                    retroGameView.retroGameView?.setControllerType(port, controllerId)
                }
            } else if (port > 0) {
                Timber.i("Controls disconnecting unused port $port")
                retroGameView.retroGameView?.setControllerType(port, 0)
            }
        }
    }

    private fun findControllerId(
        supported: Array<Controller>,
        controllerConfig: ControllerConfig,
    ): Int? =
        supported
            .firstOrNull { controller ->
                controller.id == controllerConfig.libretroId ||
                    controller.description == controllerConfig.libretroDescriptor
            }?.id

    override fun onPause(owner: LifecycleOwner) {
        resetGamepadShortcuts()
        keyboardHeld.forEach { retroGameView.retroGameView?.sendKeyboardEvent(false, it) }
        keyboardHeld.clear()
    }

    override fun onCreate(owner: LifecycleOwner) {
        super.onCreate(owner)

        owner.launchOnState(Lifecycle.State.CREATED) {
            initializeControllerConfigsFlow()
        }

        owner.launchOnState(Lifecycle.State.CREATED) {
            initializeGamePadShortcutsFlow()
        }

        owner.launchOnState(Lifecycle.State.CREATED) {
            initializeGamePadKeysFlow()
        }

        owner.launchOnState(Lifecycle.State.RESUMED) {
            initializeControllersConfigFlow()
        }
    }

    private suspend fun initializeControllerConfigsFlow() {
        retroGameView.waitGLEvent<GLRetroView.GLRetroEvents.FrameRendered>()
        controllerConfigsState.safeCollect {
            updateControllers(it)
        }
    }

    private suspend fun initializeGamePadShortcutsFlow() {
        inputDeviceManager
            .getGameShortcutsObservable()
            .distinctUntilChanged()
            .safeCollect { allShortcuts ->
                allShortcuts.values
                    .firstNotNullOfOrNull { shortcuts ->
                        shortcuts.firstOrNull { it.type == GameShortcutType.MENU && it.isBound }
                    }?.let {
                        // This collector restarts with the screen's lifecycle (rotation, returning
                        // from the menu); this class lives in the ViewModel, so remember what was
                        // already announced and only repeat it if the menu shortcut changes.
                        if (it.name == announcedMenuShortcut) return@let
                        announcedMenuShortcut = it.name
                        val message =
                            appContext.resources.getString(
                                R.string.game_toast_settings_button_using_gamepad,
                                it.name,
                            )
                        sideEffects.showToast(message)
                    }
            }
    }

    private var announcedMenuShortcut: String? = null

    private suspend fun initializeGamePadKeysFlow() {
        val routing =
            combine(
                inputDeviceManager.getGamepadProfilesObservable(),
                controllerConfigsState,
            ) { profiles, _ -> profiles }.onCompletion {
                resetGamepadShortcuts()
                profiles = emptyList()
                routes = emptyList()
            }
        routing.safeCollect { newProfiles ->
            val previousPrimary = profiles.firstOrNull()?.device?.id
            val primary = newProfiles.firstOrNull()
            if (primary?.device?.id != previousPrimary) pressedShortcutKeys.clear()
            val ids = newProfiles.map { it.device.id }.toSet()
            pressedAxesByDevice.keys.retainAll(ids)
            // A controller that went away (or moved port) can't send its key-ups any more.
            releaseHeldButtons { deviceId ->
                val port = newProfiles.indexOfFirst { it.device.id == deviceId }
                port < 0 || port != heldByDevice[deviceId]?.port
            }
            val binding =
                primary?.shortcuts?.firstOrNull { it.type == GameShortcutType.HOLD_TO_REWIND && it.isBound }
            rewindShortcut.updateBinding(
                if (primary != null && binding != null) {
                    GamepadRewindShortcut.Binding(primary.device.id, binding.keys)
                } else {
                    null
                },
            )
            profiles = newProfiles
            rebuildRoutes()
        }
    }

    private fun handleGamepadButton(
        route: GamepadRoute,
        keyCode: Int,
        pressed: Boolean,
        fromAxis: Boolean,
    ) {
        val port = route.port
        val deviceId = route.deviceId
        val mappedKey = if (fromAxis) keyCode else deliveredKey(route, keyCode, pressed)
        val button = GamepadRewindShortcut.Button(keyCode, fromAxis)
        if (port == 0) {
            val consumedKeys = rewindShortcut.consume(deviceId, button, pressed, canRewind)
            if (consumedKeys != null) {
                pressedShortcutKeys.removeAll(consumedKeys)
                if (!fromAxis) forgetHeld(deviceId, keyCode)
                return
            }
            if (!fromAxis && handleGamepadShortcut(keyCode, mappedKey, pressed, route.shortcuts)) {
                forgetHeld(deviceId, keyCode)
                return
            }
        }

        val action = if (pressed) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP
        retroGameView.retroGameView?.sendKeyEvent(action, mappedKey, port)
        if (port == 0) rewindShortcut.recordForwarded(deviceId, button, mappedKey, pressed)
    }

    /**
     * The key a press is delivered as, remembered until its release, so remapping or flipping the
     * label preference while a button is down can't leave the old game button stuck.
     */
    private fun deliveredKey(
        route: GamepadRoute,
        keyCode: Int,
        pressed: Boolean,
    ): Int {
        if (keyCode !in 0 until KEY_TABLE_SIZE) return route.keyMap.map(keyCode)
        if (pressed) {
            val mapped = route.keyMap.map(keyCode)
            heldByDevice.getOrPut(route.deviceId) { HeldKeys(route.port) }.sent[keyCode] = mapped
            return mapped
        }
        val held = heldByDevice[route.deviceId]
        val sent = held?.sent?.get(keyCode) ?: NOT_HELD
        if (sent == NOT_HELD) return route.keyMap.map(keyCode)
        held!!.sent[keyCode] = NOT_HELD
        return sent
    }

    private fun forgetHeld(
        deviceId: Int,
        keyCode: Int,
    ) {
        if (keyCode in 0 until KEY_TABLE_SIZE) heldByDevice[deviceId]?.sent?.set(keyCode, NOT_HELD)
    }

    private fun handleGamepadShortcut(
        keyCode: Int,
        mappedKey: Int,
        pressed: Boolean,
        shortcuts: List<GameShortcut>,
    ): Boolean {
        if (mappedKey == KeyEvent.KEYCODE_BUTTON_MODE && pressed) {
            pressedShortcutKeys.clear()
            sideEffects.showMenu()
            return true
        }
        if (pressed) pressedShortcutKeys.add(keyCode) else pressedShortcutKeys.remove(keyCode)
        val shortcut =
            shortcuts.firstOrNull {
                it.type != GameShortcutType.HOLD_TO_REWIND && it.isBound && pressedShortcutKeys.containsAll(it.keys)
            } ?: return false

        when (shortcut.type) {
            GameShortcutType.MENU -> {
                pressedShortcutKeys.clear()
                sideEffects.showMenu()
            }
            GameShortcutType.QUICK_LOAD -> sideEffects.loadQuickSave()
            GameShortcutType.QUICK_SAVE -> sideEffects.saveQuickSave()
            GameShortcutType.TOGGLE_FAST_FORWARD -> sideEffects.toggleFastForward()
            GameShortcutType.CYCLE_SCREEN_LAYOUT -> {
                pressedShortcutKeys.clear()
                sideEffects.cycleScreenLayout()
            }
            GameShortcutType.HOLD_TO_REWIND -> return false
        }
        return true
    }

    private suspend fun initializeControllersConfigFlow() {
        try {
            retroGameView.waitRetroGameViewInitialized()
            val controllers = controllerConfigsManager.getControllerConfigs(system.id, systemCoreConfig)
            controllerConfigsState.value = controllers
        } catch (e: Exception) {
            Timber.e(e)
        }
    }

    private companion object {
        val MSX_SYSTEMS = setOf(SystemID.MSX, SystemID.MSX2)
        const val KEY_TABLE_SIZE = 512
        const val NOT_HELD = -1
    }
}
