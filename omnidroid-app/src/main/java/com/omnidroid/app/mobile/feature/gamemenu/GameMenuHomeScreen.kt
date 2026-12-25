package com.omnidroid.app.mobile.feature.gamemenu

import com.omnidroid.lib.library.CoreID
import com.omnidroid.app.shared.game.MotionControls
import androidx.compose.material.icons.outlined.PhotoCamera
import android.view.InputDevice
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import com.omnidroid.R
import com.omnidroid.app.mobile.feature.game.OnScreenShortcut
import com.omnidroid.app.mobile.feature.game.RewindButtonPosition
import com.omnidroid.app.mobile.shared.compose.gamemenu.CloudSaveMenuChoice
import com.omnidroid.app.mobile.shared.compose.gamemenu.FrameSpeedMenuChoice
import com.omnidroid.app.mobile.shared.compose.gamemenu.MenuDrawableIcon
import com.omnidroid.app.mobile.shared.compose.sidemenu.MenuAction
import com.omnidroid.app.mobile.shared.compose.sidemenu.MenuChoice
import com.omnidroid.app.mobile.shared.compose.sidemenu.MenuOption
import com.omnidroid.app.mobile.shared.compose.sidemenu.MenuSection
import com.omnidroid.app.mobile.shared.compose.sidemenu.MenuToggle
import com.omnidroid.app.mobile.shared.compose.sidemenu.SideMenuPage
import com.omnidroid.app.shared.game.rewind.RewindUnavailable
import com.omnidroid.app.shared.input.InputDeviceManager
import com.omnidroid.app.utils.android.settings.booleanPreferenceState
import com.omnidroid.app.utils.android.settings.stringPreferenceState
import com.omnidroid.lib.library.SystemCoreConfig
import com.omnidroid.lib.savesync.GameCloudSyncPreferences

@Composable
fun GameMenuHomeScreen(
    navController: NavController,
    gameMenuRequest: GameMenuRequest,
    onCommand: (InGameMenuCommand) -> Unit,
    saveSyncSupported: Boolean = false,
    raVisible: Boolean = false,
    raReady: Boolean = true,
    hardcoreActive: Boolean = false,
    raSummarySubtitle: String? = null,
    gamepads: List<InputDevice> = emptyList(),
) {
    val request = gameMenuRequest
    var audioEnabled by remember(request.audioEnabled) { mutableStateOf(request.audioEnabled) }
    var confirmRestart by remember { mutableStateOf(false) }
    var confirmQuit by remember { mutableStateOf(false) }
    var confirmHardcoreValue by remember { mutableStateOf<Boolean?>(null) }
    val askToConfirm = confirmGameMenuActionsEnabled()
    if (confirmRestart) {
        ConfirmProgressLossDialog(
            title = stringResource(R.string.game_menu_restart_confirm_title),
            confirmLabel = stringResource(R.string.game_menu_restart),
            onDismiss = { confirmRestart = false },
        ) {
            confirmRestart = false
            onCommand(InGameMenuCommand.Restart)
        }
    }
    if (confirmQuit) {
        ConfirmProgressLossDialog(
            title = stringResource(R.string.game_menu_quit_confirm_title),
            confirmLabel = stringResource(R.string.game_menu_quit),
            onDismiss = { confirmQuit = false },
        ) {
            confirmQuit = false
            onCommand(InGameMenuCommand.Quit)
        }
    }
    confirmHardcoreValue?.let { targetHardcore ->
        ConfirmProgressLossDialog(
            title =
                stringResource(
                    if (targetHardcore) {
                        R.string.ra_hardcore_toggle_enable_title
                    } else {
                        R.string.ra_hardcore_toggle_disable_title
                    },
                ),
            confirmLabel =
                stringResource(
                    if (targetHardcore) R.string.game_menu_restart else R.string.ok,
                ),
            message =
                stringResource(
                    if (targetHardcore) {
                        R.string.ra_hardcore_toggle_enable_message
                    } else {
                        R.string.ra_hardcore_toggle_disable_message
                    },
                ),
            onDismiss = { confirmHardcoreValue = null },
        ) {
            confirmHardcoreValue = null
            onCommand(InGameMenuCommand.SetHardcore(targetHardcore))
        }
    }
    val hasSettings =
        request.advancedCoreOptions.isNotEmpty() ||
            request.coreOptions.isNotEmpty() ||
            request.coreConfig.controllerConfigs.values
                .any { it.size >= 2 }
    val hasShortcuts = request.editTouchControlsSupported && request.supportedOnScreenShortcuts().isNotEmpty()
    SideMenuPage("game-home") {
        MenuSection("session", titleRes = R.string.game_menu_section_session) {
            if (request.coreConfig.statesSupported) {
                MenuAction(
                    "save",
                    titleRes = R.string.game_menu_save,
                    icon = { MenuDrawableIcon(R.drawable.ic_menu_save) },
                ) {
                    navController.navigateToRoute(GameMenuRoute.SAVE)
                }
                MenuAction(
                    id = "load",
                    titleRes = R.string.game_menu_load,
                    subtitle =
                        if (hardcoreActive) {
                            { Text(stringResource(R.string.ra_hardcore_blocked_load)) }
                        } else {
                            null
                        },
                    enabled = !hardcoreActive,
                    icon = { MenuDrawableIcon(R.drawable.ic_menu_load) },
                ) {
                    navController.navigateToRoute(GameMenuRoute.LOAD)
                }
            }
            if (saveSyncSupported) {
                val context = LocalContext.current
                val prefs = remember(context) { GameCloudSyncPreferences(context) }
                val changes = remember(prefs, request.game.id) { prefs.observeOverride(request.game.id) }
                val override by changes.collectAsState(prefs.getOverride(request.game.id))
                CloudSaveMenuChoice(override) { prefs.setOverride(request.game.id, it) }
            }
            MenuAction(
                "screenshot",
                titleRes = R.string.game_menu_screenshot,
                icon = { Icon(Icons.Outlined.PhotoCamera, contentDescription = null) },
            ) { onCommand(InGameMenuCommand.Screenshot) }
            MenuAction(
                "restart",
                titleRes = R.string.game_menu_restart,
                icon = { MenuDrawableIcon(R.drawable.ic_menu_restart) },
            ) {
                if (askToConfirm) confirmRestart = true else onCommand(InGameMenuCommand.Restart)
            }
            MenuAction(
                "quit",
                titleRes = R.string.game_menu_quit,
                icon = { MenuDrawableIcon(R.drawable.ic_menu_quit) },
            ) {
                if (askToConfirm && request.quitLosesProgress) confirmQuit = true else onCommand(InGameMenuCommand.Quit)
            }
        }
        MenuSection("achievements", visible = raVisible, titleRes = R.string.settings_category_retroachievements) {
            MenuAction(
                id = "achievements",
                titleRes = R.string.ra_menu_achievements,
                subtitle = raSummarySubtitle?.let { text -> { Text(text) } },
                icon = { Icon(Icons.Outlined.EmojiEvents, contentDescription = null) },
            ) {
                navController.navigateToRoute(GameMenuRoute.ACHIEVEMENTS)
            }
            MenuToggle(
                id = "ra-hardcore",
                titleRes = R.string.ra_hardcore_title,
                value = hardcoreActive,
                enabled = raReady,
                icon = { Icon(Icons.Outlined.EmojiEvents, contentDescription = null) },
            ) { desired ->
                confirmHardcoreValue = desired
            }
        }
        MenuSection("gameplay", titleRes = R.string.game_menu_section_gameplay) {
            if (request.fastForwardSupported) {
                FrameSpeedMenuChoice(request.frameSpeed) { onCommand(InGameMenuCommand.Speed(it)) }
            }
            val rewindEnabled = booleanPreferenceState(R.string.pref_key_rewind_enabled, false)
            val rewindReason =
                rewindMenuReason(
                    request.rewindSupported,
                    hardcoreActive,
                    rewindEnabled.value,
                    request.rewindUnavailable,
                )
            MenuToggle(
                "rewind-enabled",
                titleRes = R.string.rewind_enable,
                value = rewindEnabled.value && request.rewindSupported,
                enabled = request.rewindSupported && !hardcoreActive,
                subtitle = rewindReason?.let { reason -> { Text(stringResource(reason.messageRes)) } },
            ) {
                rewindEnabled.value = it
            }
            MenuAction(
                "cheats",
                titleRes = R.string.cheats_title,
                subtitle = {
                    Text(
                        stringResource(
                            if (hardcoreActive) R.string.ra_hardcore_blocked_cheats else R.string.cheats_menu_hint,
                        ),
                    )
                },
            ) {
                navController.navigateToRoute(GameMenuRoute.CHEATS)
            }
            if (request.numDisks > 1) {
                MenuChoice(
                    id = "disc",
                    titleRes = R.string.game_menu_change_disk_button,
                    options =
                        (0 until request.numDisks).map {
                            MenuOption(
                                it,
                                stringResource(
                                    R.string.game_menu_change_disk_disk,
                                    it + 1,
                                ),
                            )
                        },
                    value = request.currentDisk,
                    icon = { MenuDrawableIcon(R.drawable.ic_menu_disk) },
                ) { onCommand(InGameMenuCommand.Disc(it)) }
            }
        }
        MenuSection("settings", titleRes = R.string.settings) {
            if (request.editTouchControlsSupported || request.tiltSensorSupported) {
                MenuAction(
                    "touch-controls",
                    titleRes = R.string.game_menu_edit_touch_controls,
                    icon = { MenuDrawableIcon(R.drawable.ic_menu_controls) },
                ) { onCommand(InGameMenuCommand.EditTouchControls) }
            }
            if (request.coreConfig.coreID == CoreID.MGBA) {
                MenuAction(
                    id = "recenter-tilt",
                    titleRes = R.string.tilt_recenter,
                    subtitle = { Text(stringResource(R.string.tilt_recenter_description)) },
                    icon = { MenuDrawableIcon(R.drawable.ic_menu_controls) },
                ) { onCommand(InGameMenuCommand.RecenterTilt) }
                val tiltWithStick = booleanPreferenceState(MotionControls.PREF_TILT_WITH_STICK, false)
                MenuToggle(
                    id = "tilt-with-stick",
                    titleRes = R.string.tilt_with_right_stick,
                    value = tiltWithStick.value,
                    icon = { MenuDrawableIcon(R.drawable.ic_menu_controls) },
                ) { tiltWithStick.value = it }
            }
            if (hasShortcuts) {
                MenuAction(
                    id = "on-screen-shortcuts",
                    titleRes = R.string.game_menu_on_screen_shortcuts,
                    icon = { MenuDrawableIcon(R.drawable.ic_menu_controls) },
                ) {
                    navController.navigateToRoute(GameMenuRoute.ON_SCREEN_SHORTCUTS)
                }
            }
            MenuAction(
                id = "performance-overlay",
                titleRes = R.string.performance_overlay_title,
                icon = { Icon(Icons.Outlined.Speed, contentDescription = null) },
            ) {
                navController.navigateToRoute(GameMenuRoute.PERFORMANCE_OVERLAY)
            }
            if (request.coreConfig.usesNintendoFaceButtons()) {
                gamepads.forEach { device ->
                    val matchLabels =
                        booleanPreferenceState(
                            key = InputDeviceManager.computeMatchButtonLabelsPreference(device),
                            default = false,
                        )
                    MenuToggle(
                        id = "match-labels-${device.descriptor}",
                        title = {
                            Text(
                                if (gamepads.size == 1) {
                                    stringResource(R.string.game_menu_match_button_labels)
                                } else {
                                    stringResource(R.string.game_menu_match_button_labels_device, device.name)
                                },
                            )
                        },
                        value = matchLabels.value,
                        icon = { MenuDrawableIcon(R.drawable.ic_menu_controls) },
                    ) { matchLabels.value = it }
                }
            }
            MenuAction("game-screen", titleRes = R.string.game_screen_title) {
                onCommand(InGameMenuCommand.EditGameScreen)
            }
        }
        MenuSection("emulation", titleRes = R.string.settings_category_emulation) {
            MenuToggle(
                "mute",
                titleRes = R.string.game_menu_mute_audio,
                value = !audioEnabled,
                icon = { MenuDrawableIcon(R.drawable.ic_menu_mute) },
            ) {
                audioEnabled = !it
                onCommand(InGameMenuCommand.Audio(!it))
            }
            if (hasSettings) {
                MenuAction("options", titleRes = R.string.game_menu_emulator_settings, icon = {
                    MenuDrawableIcon(R.drawable.ic_menu_settings)
                }) {
                    navController.navigateToRoute(GameMenuRoute.OPTIONS)
                }
            }
        }
    }
}

@Composable
internal fun GameMenuShortcutsScreen(request: GameMenuRequest) {
    SideMenuPage("game-shortcuts") {
        MenuSection("pins") {
            request.supportedOnScreenShortcuts().forEach { shortcut ->
                val pinned = shortcut.pinPreference()
                MenuToggle(
                    id = shortcut.name,
                    titleRes =
                        if (shortcut == OnScreenShortcut.QUICK_LOAD) {
                            R.string.game_shortcut_quick_load_hold
                        } else {
                            shortcut.titleRes
                        },
                    value = pinned.value,
                ) { pinned.value = it }
                if (shortcut == OnScreenShortcut.REWIND && pinned.value) {
                    val position = stringPreferenceState(R.string.pref_key_rewind_button_position)
                    MenuChoice(
                        id = "rewind-position",
                        titleRes = R.string.rewind_button_position,
                        options = RewindButtonPosition.entries.map { MenuOption(it, stringResource(it.titleRes)) },
                        value = RewindButtonPosition.fromPreference(position.value),
                    ) { position.value = it.preferenceValue }
                }
            }
        }
    }
}

/** What to say under the Rewind switch, or null when there is nothing to explain. */
internal fun rewindMenuReason(
    supported: Boolean,
    hardcore: Boolean,
    switchedOn: Boolean,
    reasonInGame: RewindUnavailable?,
): RewindUnavailable? =
    when {
        !supported -> RewindUnavailable.NOT_SUPPORTED
        hardcore -> RewindUnavailable.HARDCORE
        // Just switched on, so it starts recording when the menu closes.
        !switchedOn || reasonInGame == RewindUnavailable.TURNED_OFF -> null
        else -> reasonInGame
    }

private fun SystemCoreConfig.usesNintendoFaceButtons(): Boolean =
    controllerConfigs.values.any { configs -> configs.any { it.nintendoFaceButtons } }

private fun GameMenuRequest.supportedOnScreenShortcuts(): List<OnScreenShortcut> =
    OnScreenShortcut.entries.filter { shortcut ->
        shortcut.isSupported(coreConfig.statesSupported, rewindSupported, fastForwardSupported)
    }
