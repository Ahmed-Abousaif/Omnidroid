package com.omnidroid.app.shared.input

import android.content.Context
import android.content.SharedPreferences
import android.hardware.input.InputManager
import android.view.InputDevice
import android.view.KeyEvent
import androidx.core.content.edit
import com.fredporciuncula.flow.preferences.FlowSharedPreferences
import com.omnidroid.app.shared.input.omnidroiddevice.getOmnidroidInputDevice
import com.omnidroid.app.shared.settings.GameShortcut
import com.omnidroid.app.shared.settings.GameShortcutType
import dagger.Lazy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.PairSerializer
import kotlinx.serialization.json.Json
import timber.log.Timber

@OptIn(ExperimentalCoroutinesApi::class)
class InputDeviceManager(
    private val context: Context,
    sharedPreferencesFactory: Lazy<SharedPreferences>,
) {
    private val inputManager = context.getSystemService(Context.INPUT_SERVICE) as InputManager

    private val sharedPreferences by lazy { sharedPreferencesFactory.get() }

    private val flowSharedPreferences by lazy { FlowSharedPreferences(sharedPreferences) }

    fun getInputBindingsObservable(): Flow<(InputDevice?) -> Map<InputKey, RetroKey>> {
        return getEnabledInputsObservable()
            .flatMapLatest { devices ->
                val allDeviceBindingsFlows = devices.map { device -> getBindingsFlow(device).map { device to it } }
                combine(allDeviceBindingsFlows) { it.toMap() }
            }
            .map { bindings -> { bindings[it] ?: mapOf() } }
    }

    /**
     * Everything a running game needs to route one enabled controller, in port order. One
     * subscription instead of separate bindings, shortcuts and port flows, each of which registered
     * its own InputDeviceListener and re-read the same preferences.
     */
    data class GamepadProfile(
        val device: InputDevice,
        val bindings: Map<InputKey, RetroKey>,
        val shortcuts: List<GameShortcut>,
        val matchButtonLabels: Boolean,
    )

    fun getGamepadProfilesObservable(): Flow<List<GamepadProfile>> =
        getEnabledInputsObservable()
            .flatMapLatest { devices ->
                if (devices.isEmpty()) return@flatMapLatest flowOf(emptyList())
                val profiles =
                    devices.map { device ->
                        combine(
                            getBindingsFlow(device),
                            getShortcutBindingsFlow(device),
                            getMatchButtonLabelsFlow(device),
                        ) { bindings, shortcuts, matchLabels ->
                            GamepadProfile(device, bindings, shortcuts, matchLabels)
                        }
                    }
                combine(profiles) { it.toList() }
            }.distinctUntilChanged()

    /** Whether this controller's face buttons follow their printed labels on Nintendo systems. */
    fun getMatchButtonLabelsFlow(inputDevice: InputDevice): Flow<Boolean> =
        flowSharedPreferences
            .getBoolean(computeMatchButtonLabelsPreference(inputDevice), false)
            .asFlow()
            .flowOn(Dispatchers.IO)

    fun getGameShortcutsObservable(): Flow<Map<InputDevice, List<GameShortcut>>> {
        return getEnabledInputsObservable()
            .flatMapLatest { devices ->
                val allShortcutFlows = devices.map { device -> getShortcutBindingsFlow(device).map { device to it } }
                combine(allShortcutFlows) { it.toMap() }
            }
    }

    fun getGamePadsPortMapperObservable(): Flow<(InputDevice?) -> Int?> {
        return getEnabledInputsObservable().map { gamePads ->
            val portMappings =
                gamePads
                    .mapIndexed { index, inputDevice -> inputDevice.id to index }
                    .toMap()
            return@map { inputDevice -> portMappings[inputDevice?.id] }
        }
    }

    private fun getBindingsFlow(inputDevice: InputDevice): Flow<Map<InputKey, RetroKey>> {
        return flowSharedPreferences.getString(computeKeyBindingGamePadPreference(inputDevice))
            .asFlow()
            .map { parseBindingsPreference(it, inputDevice) }
            .flowOn(Dispatchers.IO)
    }

    private fun getShortcutBindingsFlow(device: InputDevice): Flow<List<GameShortcut>> {
        val flows =
            GameShortcutType.entries.map { type ->
                flowSharedPreferences.getString(computeGameShortcutPreference(device, type))
                    .asFlow()
                    .map { parseShortcutPreference(it, device, type) }
            }
        return if (flows.isEmpty()) {
            flowOf(emptyList())
        } else {
            combine(flows) { shortcuts -> shortcuts.mapNotNull { it } }
        }.flowOn(Dispatchers.IO)
    }

    private fun parseShortcutPreference(
        preference: String?,
        device: InputDevice,
        type: GameShortcutType,
    ): GameShortcut? {
        return if (preference.isNullOrEmpty()) {
            GameShortcut.getDefault(device, type)
        } else if (preference == SHORTCUT_CLEARED) {
            // Explicitly cleared: unbound, and don't fall back to the default combo.
            GameShortcut(type = type, keys = emptySet())
        } else {
            val decoded = runCatching { Json.decodeFromString(bindingsComboSerializer, preference) }
            val combo = decoded.getOrNull() ?: return GameShortcut.getDefault(device, type)
            GameShortcut(type = type, keys = setOf(combo.first.keyCode, combo.second.keyCode))
        }
    }

    suspend fun getCurrentBindings(inputDevice: InputDevice): Map<InputKey, RetroKey> {
        return withContext(Dispatchers.IO) {
            val preference =
                sharedPreferences.getString(
                    computeKeyBindingGamePadPreference(inputDevice),
                    "",
                )
            parseBindingsPreference(preference, inputDevice)
        }
    }

    private fun parseBindingsPreference(
        preference: String?,
        inputDevice: InputDevice,
    ): Map<InputKey, RetroKey> {
        val defaultBindings = getDefaultBinding(inputDevice)
        if (preference.isNullOrEmpty()) {
            return defaultBindings
        }

        val decoded = runCatching { Json.decodeFromString(bindingsMapSerializer, preference) }
        return decoded.getOrDefault(defaultBindings)
    }

    suspend fun updateBinding(
        inputDevice: InputDevice,
        retroKey: RetroKey,
        inputKey: InputKey,
        resolution: BindingEdits.ConflictResolution = BindingEdits.ConflictResolution.REPLACE,
    ) = setBindings(inputDevice, BindingEdits.assign(getCurrentBindings(inputDevice), retroKey, inputKey, resolution))

    suspend fun clearBinding(
        inputDevice: InputDevice,
        retroKey: RetroKey,
    ) = setBindings(inputDevice, BindingEdits.clear(getCurrentBindings(inputDevice), retroKey))

    private suspend fun setBindings(
        inputDevice: InputDevice,
        bindings: Map<InputKey, RetroKey>,
    ) = withContext(Dispatchers.IO) {
        val sharedPreferencesContent = Json.encodeToString(bindingsMapSerializer, bindings)
        sharedPreferences.edit(commit = true) {
            putString(computeKeyBindingGamePadPreference(inputDevice), sharedPreferencesContent)
        }
    }

    /** Stores a one- or two-key shortcut (a single key is saved as the same key twice). */
    suspend fun updateShortcutBinding(
        inputDevice: InputDevice,
        shortcutType: GameShortcutType,
        inputKeys: List<InputKey>,
    ) = withContext(Dispatchers.IO) {
        require(inputKeys.size in 1..2) { "Shortcuts take one or two keys" }
        val combo = inputKeys.first() to inputKeys.last()
        sharedPreferences.edit(commit = true) {
            val key = computeGameShortcutPreference(inputDevice, shortcutType)
            putString(key, Json.encodeToString(bindingsComboSerializer, combo))
        }
    }

    suspend fun clearShortcutBinding(
        inputDevice: InputDevice,
        shortcutType: GameShortcutType,
    ) = withContext(Dispatchers.IO) {
        sharedPreferences.edit(commit = true) {
            putString(computeGameShortcutPreference(inputDevice, shortcutType), SHORTCUT_CLEARED)
        }
    }

    suspend fun getCurrentShortcuts(inputDevice: InputDevice): List<GameShortcut> =
        withContext(Dispatchers.IO) {
            GameShortcutType.entries.mapNotNull { type ->
                parseShortcutPreference(
                    sharedPreferences.getString(computeGameShortcutPreference(inputDevice, type), null),
                    inputDevice,
                    type,
                )
            }
        }

    /** Restores default buttons and shortcuts for one controller. */
    suspend fun resetBindings(inputDevice: InputDevice) =
        withContext(Dispatchers.IO) {
            val bindingsKey = computeKeyBindingGamePadPreference(inputDevice)
            val shortcutsPrefix = "${bindingsKey}_shortcut_"
            val labelsKey = computeMatchButtonLabelsPreference(inputDevice)
            sharedPreferences.edit(commit = true) {
                sharedPreferences.all.keys
                    .filter { it == bindingsKey || it == labelsKey || it.startsWith(shortcutsPrefix) }
                    .forEach { remove(it) }
            }
        }

    suspend fun resetAllBindings() =
        withContext(Dispatchers.IO) {
            sharedPreferences.edit(commit = true) {
                sharedPreferences.all.keys
                    .filter {
                        it.startsWith(GAME_PAD_BINDING_PREFERENCE_BASE_KEY) ||
                            it.startsWith(MATCH_BUTTON_LABELS_PREFERENCE_BASE_KEY)
                    }
                    .forEach { remove(it) }
            }
        }

    fun getGamePadsObservable(): Flow<List<InputDevice>> {
        val result = MutableStateFlow(getAllGamePads())

        val listener =
            object : InputManager.InputDeviceListener {
                override fun onInputDeviceAdded(deviceId: Int) {
                    result.value = getAllGamePads()
                }

                override fun onInputDeviceChanged(deviceId: Int) {
                    result.value = getAllGamePads()
                }

                override fun onInputDeviceRemoved(deviceId: Int) {
                    result.value = getAllGamePads()
                }
            }

        return result
            .onSubscription { inputManager.registerInputDeviceListener(listener, null) }
            .onCompletion { inputManager.unregisterInputDeviceListener(listener) }
            // Some controllers report "changed" for battery or LED updates, and each report hands out
            // new InputDevice objects. Re-emitting those restarted every downstream flow, dropping
            // held buttons mid-game, so only a different set of controllers counts as a change.
            .distinctUntilChanged { old, new -> old.identities() == new.identities() }
    }

    private fun List<InputDevice>.identities() = map { Triple(it.id, it.descriptor, it.sources) }

    fun getDistinctGamePadsObservable(): Flow<List<InputDevice>> {
        return getGamePadsObservable()
            .map { device -> device.distinctBy { it.descriptor } }
    }

    fun hasEnabledGamePad(): Boolean {
        val hasEnabled =
            getAllGamePads().any { device ->
                val defaultValue = device.getOmnidroidInputDevice().isEnabledByDefault(context)
                sharedPreferences.getBoolean(computeEnabledGamePadPreference(device), defaultValue)
            }
        if (!hasEnabled) logInputDevices()
        return hasEnabled
    }

    /** Shows in a bug report's logcat why a connected controller wasn't accepted. */
    private fun logInputDevices() {
        InputDevice.getDeviceIds().forEach { id ->
            val device = InputDevice.getDevice(id) ?: return@forEach
            val faceButtons =
                device.hasKeys(
                    KeyEvent.KEYCODE_BUTTON_A,
                    KeyEvent.KEYCODE_BUTTON_B,
                    KeyEvent.KEYCODE_BUTTON_X,
                    KeyEvent.KEYCODE_BUTTON_Y,
                )
            Timber.w(
                "No enabled gamepad; found ${device.name}: sources=0x${device.sources.toString(16)} " +
                    "number=${device.controllerNumber} virtual=${device.isVirtual} " +
                    "supported=${device.getOmnidroidInputDevice().isSupported()} ABXY=${faceButtons.toList()}",
            )
        }
    }

    fun getEnabledInputsObservable(): Flow<List<InputDevice>> {
        return getGamePadsObservable()
            .flatMapLatest { devices ->
                if (devices.isEmpty()) {
                    return@flatMapLatest flowOf(emptyList())
                }

                val deviceStatuesFlows = devices.map { getDeviceStatus(it) }
                val enabledDevices =
                    combine(deviceStatuesFlows) { deviceStatues ->
                        deviceStatues
                            .filter { it.enabled }
                            .map { it.device }
                    }
                combine(enabledDevices, getPlayerOneFlow()) { enabled, playerOne ->
                    withPlayerOneFirst(enabled, playerOne) { getSharedPreferencesId(it) }
                }
            }
    }

    /** Games give ports to controllers in order, so the first one is player 1. */
    suspend fun setPlayerOne(inputDevice: InputDevice) =
        withContext(Dispatchers.IO) {
            sharedPreferences.edit(commit = true) {
                putString(PLAYER_ONE_PREFERENCE_KEY, getSharedPreferencesId(inputDevice))
            }
        }

    private fun getPlayerOneFlow(): Flow<String> =
        flowSharedPreferences.getString(PLAYER_ONE_PREFERENCE_KEY).asFlow().flowOn(Dispatchers.IO)

    private fun getDeviceStatus(inputDevice: InputDevice): Flow<DeviceStatus> {
        val defaultValue = inputDevice.getOmnidroidInputDevice().isEnabledByDefault(context)
        return flowSharedPreferences.getBoolean(computeEnabledGamePadPreference(inputDevice), defaultValue)
            .asFlow()
            .map { isEnabled -> DeviceStatus(inputDevice, isEnabled) }
    }

    private fun getDefaultBinding(inputDevice: InputDevice): Map<InputKey, RetroKey> {
        return inputDevice
            .getOmnidroidInputDevice()
            .getDefaultBindings()
    }

    private fun getAllGamePads(): List<InputDevice> {
        return runCatching {
            InputDevice.getDeviceIds()
                .map { InputDevice.getDevice(it) }
                .filterNotNull()
                .filter { it.getOmnidroidInputDevice().isSupported() }
                .filter { it.name !in BLACKLISTED_DEVICES }
                // Unnumbered controllers go last, in the order Android lists them.
                .sortedBy { if (it.controllerNumber > 0) it.controllerNumber else Int.MAX_VALUE }
        }.getOrNull() ?: listOf()
    }

    private data class DeviceStatus(val device: InputDevice, val enabled: Boolean)

    companion object {
        private const val GAME_PAD_BINDING_PREFERENCE_BASE_KEY = "pref_key_gamepad_binding_key"

        /** Stored instead of a combo when the user clears a shortcut. */
        private const val SHORTCUT_CLEARED = "cleared"
        private const val PLAYER_ONE_PREFERENCE_KEY = "pref_key_gamepad_player_one"
        private const val GAME_PAD_ENABLED_PREFERENCE_BASE_KEY = "pref_key_gamepad_enabled"
        private const val MATCH_BUTTON_LABELS_PREFERENCE_BASE_KEY = "pref_key_gamepad_match_labels"

        private val bindingsMapSerializer = MapSerializer(InputKey.serializer(), RetroKey.serializer())
        private val bindingsComboSerializer = PairSerializer(InputKey.serializer(), InputKey.serializer())

        /** Keeps Android's order for the others, and for everyone while player 1's controller is away. */
        internal fun <T> withPlayerOneFirst(
            controllers: List<T>,
            playerOne: String,
            id: (T) -> String,
        ): List<T> = controllers.sortedBy { if (id(it) == playerOne) 0 else 1 }

        private fun getSharedPreferencesId(inputDevice: InputDevice) = inputDevice.descriptor

        // This is a last resort, but sadly there are some devices which present keys and the
        // SOURCE_GAMEPAD, so we basically black list them.
        private val BLACKLISTED_DEVICES =
            setOf(
                "virtual-search",
            )

        fun computeEnabledGamePadPreference(inputDevice: InputDevice) =
            "${GAME_PAD_ENABLED_PREFERENCE_BASE_KEY}_${getSharedPreferencesId(inputDevice)}"

        fun computeGameShortcutPreference(
            inputDevice: InputDevice,
            type: GameShortcutType,
        ) = "${GAME_PAD_BINDING_PREFERENCE_BASE_KEY}_${getSharedPreferencesId(inputDevice)}_shortcut_$type."

        fun computeMatchButtonLabelsPreference(inputDevice: InputDevice) =
            "${MATCH_BUTTON_LABELS_PREFERENCE_BASE_KEY}_${getSharedPreferencesId(inputDevice)}"

        fun computeKeyBindingGamePadPreference(inputDevice: InputDevice) =
            "${GAME_PAD_BINDING_PREFERENCE_BASE_KEY}_${getSharedPreferencesId(inputDevice)}"

        val OUTPUT_KEYS: List<RetroKey> =
            retroKeysOf(
                KeyEvent.KEYCODE_BUTTON_A,
                KeyEvent.KEYCODE_BUTTON_B,
                KeyEvent.KEYCODE_BUTTON_X,
                KeyEvent.KEYCODE_BUTTON_Y,
                KeyEvent.KEYCODE_BUTTON_START,
                KeyEvent.KEYCODE_BUTTON_SELECT,
                KeyEvent.KEYCODE_BUTTON_L1,
                KeyEvent.KEYCODE_BUTTON_L2,
                KeyEvent.KEYCODE_BUTTON_R1,
                KeyEvent.KEYCODE_BUTTON_R2,
                KeyEvent.KEYCODE_BUTTON_THUMBL,
                KeyEvent.KEYCODE_BUTTON_THUMBR,
                KeyEvent.KEYCODE_BUTTON_MODE,
                KeyEvent.KEYCODE_UNKNOWN,
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_RIGHT,
            )
    }
}
