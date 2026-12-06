package com.omnidroid.app.shared.game.viewmodel

import android.content.Context
import android.graphics.PointF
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
import com.omnidroid.app.shared.input.RetroKey
import com.omnidroid.app.shared.input.inputclass.getInputClass
import com.omnidroid.app.shared.input.inputclass.pressedGamepadAxisButtons
import com.omnidroid.app.shared.settings.ControllerConfigsManager
import com.omnidroid.app.shared.settings.GameShortcut
import com.omnidroid.app.shared.settings.GameShortcutType
import com.omnidroid.common.coroutines.launchOnState
import com.omnidroid.common.coroutines.safeCollect
import com.omnidroid.common.kotlin.NTuple2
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
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.merge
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
    private val tilt: GameViewModelTilt,
    private val sideEffects: GameViewModelSideEffects,
    private val scope: CoroutineScope,
    private val canRewind: () -> Boolean,
    onRewindHold: (Boolean) -> Unit,
) : DefaultLifecycleObserver {
    private sealed interface GamepadInput {
        data class Routing(
            val devices: List<InputDevice>,
            val shortcuts: Map<InputDevice, List<GameShortcut>>,
            val bindings: (InputDevice?) -> Map<InputKey, RetroKey>,
        ) : GamepadInput

        data class Buttons(
            val deviceId: Int,
            val generation: Int,
            val changes: List<ButtonChange>,
        ) : GamepadInput
    }

    private data class ButtonChange(
        val keyCode: Int,
        val pressed: Boolean,
        val fromAxis: Boolean = false,
    )

    private val keyboardHeld = mutableSetOf<Int>()
    private val pressedShortcutKeys = mutableSetOf<Int>()
    private val pressedAxesByDevice = mutableMapOf<Int, Set<Int>>()
    private var inputGeneration = 0
    private val rewindShortcut =
        GamepadRewindShortcut(onRewindHold) { keyCode ->
            retroGameView.retroGameView?.sendKeyEvent(KeyEvent.ACTION_UP, keyCode, 0)
        }

    private val controllerConfigsState = MutableStateFlow<Map<Int, ControllerConfig>>(mapOf())
    private val gamepadButtons = MutableSharedFlow<GamepadInput.Buttons>()
    private val motionEventsFlow: MutableSharedFlow<MotionEvent> = MutableSharedFlow()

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
        val events =
            listOf(
                retrieveCoordinates(event, MotionEvent.AXIS_HAT_X, MotionEvent.AXIS_HAT_Y),
                retrieveCoordinates(event, MotionEvent.AXIS_X, MotionEvent.AXIS_Y),
            )

        val xVal = events.maxByOrNull { abs(it.x) }?.x ?: 0f
        val yVal = events.maxByOrNull { abs(it.y) }?.y ?: 0f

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
        val coords = retrieveCoordinates(event, xAxis, yAxis)
        retroGameView.retroGameView?.sendMotionEvent(source, coords.x, coords.y, port)
    }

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

    private fun retrieveCoordinates(
        event: MotionEvent,
        xAxis: Int,
        yAxis: Int,
    ): PointF = PointF(event.getAxisValue(xAxis), event.getAxisValue(yAxis))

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
            if (system.id in
                setOf(SystemID.MSX, SystemID.MSX2)
            ) {
                retroGameView.retroGameView?.setControllerType(0, 3)
            }
            if (ComputerKeyboardInput.forward(retroGameView.retroGameView, event)) {
                val symbol = requireNotNull(ComputerKeyboardInput.symbol(keyCode))
                if (event.action == KeyEvent.ACTION_DOWN) keyboardHeld.add(symbol) else keyboardHeld.remove(symbol)
                return true
            }
        }
        if (event.isFromSource(InputDevice.SOURCE_GAMEPAD) &&
            system.id in setOf(SystemID.MSX, SystemID.MSX2)
        ) {
            retroGameView.retroGameView?.setControllerType(0, 257)
        }
        if (InputKey(keyCode) in event.device.getInputClass().getInputKeys()) {
            val action = event.action
            if (event.repeatCount == 0 && (action == KeyEvent.ACTION_DOWN || action == KeyEvent.ACTION_UP)) {
                sendGamepadButtons(event.deviceId, listOf(ButtonChange(keyCode, action == KeyEvent.ACTION_DOWN)))
            }
            return true
        }
        return false
    }

    fun sendMotionEvent(event: MotionEvent): Boolean {
        if (event.isFromSource(InputDevice.SOURCE_JOYSTICK)) {
            val current = event.pressedGamepadAxisButtons()
            val previous = pressedAxesByDevice[event.deviceId].orEmpty()
            if (current != previous) {
                pressedAxesByDevice[event.deviceId] = current
                val released = (previous - current).map { ButtonChange(it, pressed = false, fromAxis = true) }
                val pressed = (current - previous).map { ButtonChange(it, pressed = true, fromAxis = true) }
                sendGamepadButtons(event.deviceId, released + pressed)
            }
        }
        scope.launch {
            motionEventsFlow.emit(event)
        }
        return true
    }

    private fun sendGamepadButtons(
        deviceId: Int,
        changes: List<ButtonChange>,
    ) {
        val event = GamepadInput.Buttons(deviceId, inputGeneration, changes)
        scope.launch { gamepadButtons.emit(event) }
    }

    fun resetGamepadShortcuts() {
        inputGeneration++
        pressedShortcutKeys.clear()
        rewindShortcut.reset()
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

        owner.launchOnState(Lifecycle.State.CREATED) {
            initializeGamePadMotionsFlow()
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
        var routing: GamepadInput.Routing? = null
        val routingChanges =
            combine(
                getEnabledInputDevices(),
                inputDeviceManager.getGameShortcutsObservable(),
                inputDeviceManager.getInputBindingsObservable(),
            ) { devices, shortcuts, bindings -> GamepadInput.Routing(devices, shortcuts, bindings) }

        merge<GamepadInput>(routingChanges, gamepadButtons)
            .onCompletion { resetGamepadShortcuts() }
            .safeCollect { event ->
                when (event) {
                    is GamepadInput.Routing -> {
                        val primary = event.devices.firstOrNull()
                        if (primary?.id != routing?.devices?.firstOrNull()?.id) pressedShortcutKeys.clear()
                        pressedAxesByDevice.keys.retainAll(event.devices.map { it.id }.toSet())
                        val binding =
                            event.shortcuts[primary].orEmpty().firstOrNull {
                                it.type == GameShortcutType.HOLD_TO_REWIND && it.isBound
                            }
                        rewindShortcut.updateBinding(
                            if (primary != null && binding != null) {
                                GamepadRewindShortcut.Binding(primary.id, binding.keys)
                            } else {
                                null
                            },
                        )
                        routing = event
                    }
                    is GamepadInput.Buttons -> {
                        val current = routing ?: return@safeCollect
                        if (event.generation != inputGeneration) return@safeCollect
                        val port = current.devices.indexOfFirst { it.id == event.deviceId }
                        val device = current.devices.getOrNull(port) ?: return@safeCollect
                        val bindings = current.bindings(device)
                        val shortcuts = current.shortcuts[device].orEmpty()
                        event.changes.forEach { change ->
                            handleGamepadButton(device.id, port, change, bindings, shortcuts)
                        }
                    }
                }
            }
    }

    private fun handleGamepadButton(
        deviceId: Int,
        port: Int,
        change: ButtonChange,
        bindings: Map<InputKey, RetroKey>,
        shortcuts: List<GameShortcut>,
    ) {
        val (keyCode, pressed, fromAxis) = change
        val mappedKey = if (fromAxis) keyCode else bindings[InputKey(keyCode)]?.keyCode ?: keyCode
        val button = GamepadRewindShortcut.Button(keyCode, fromAxis)
        if (port == 0) {
            val consumedKeys = rewindShortcut.consume(deviceId, button, pressed, canRewind)
            if (consumedKeys != null) {
                pressedShortcutKeys.removeAll(consumedKeys)
                return
            }
            if (!fromAxis && handleGamepadShortcut(keyCode, mappedKey, pressed, shortcuts)) return
        }

        val action = if (pressed) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP
        retroGameView.retroGameView?.sendKeyEvent(action, mappedKey, port)
        if (port == 0) rewindShortcut.recordForwarded(deviceId, button, mappedKey, pressed)
    }

    private fun handleGamepadShortcut(
        keyCode: Int,
        mappedKey: Int,
        pressed: Boolean,
        shortcuts: List<GameShortcut>,
    ): Boolean {
        if (mappedKey == KeyEvent.KEYCODE_BUTTON_MODE && pressed) {
            pressedShortcutKeys.clear()
            sideEffects.showMenu(tilt, this)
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
                sideEffects.showMenu(tilt, this)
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

    private suspend fun initializeGamePadMotionsFlow() {
        val events =
            combine(
                inputDeviceManager.getGamePadsPortMapperObservable(),
                motionEventsFlow,
                ::NTuple2,
            )

        events
            .safeCollect { (ports, event) ->
                ports(event.device)?.let {
                    sendStickMotions(event, it)
                }
            }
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
}
