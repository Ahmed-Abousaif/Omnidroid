package com.omnidroid.app.mobile.feature.settings.general

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import com.omnidroid.R
import com.omnidroid.app.mobile.feature.library.ConsoleCarouselStyle
import com.omnidroid.app.mobile.feature.library.LibraryStartupStore
import com.omnidroid.app.mobile.feature.library.StartupDestinationPickerDialog
import com.omnidroid.app.mobile.feature.library.startupDestinationLabel
import com.omnidroid.app.mobile.feature.library.startupDestinations
import com.omnidroid.app.mobile.feature.main.MainRoute
import com.omnidroid.app.mobile.feature.main.navigateToRoute
import com.omnidroid.app.mobile.feature.settings.uiscale.UiScaleHelper
import com.omnidroid.app.mobile.shared.compose.ui.AccentPreset
import com.omnidroid.app.mobile.shared.compose.ui.LocalAppDarkTheme
import com.omnidroid.app.shared.settings.HDModeQuality
import com.omnidroid.app.shared.settings.rememberHdModeAllowed
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsColorChoice
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsGroup
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsList
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsMenuLink
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsSegmented
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsSlider
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsSwitch
import com.omnidroid.app.utils.android.settings.SettingsHorizontalDivider
import com.omnidroid.app.utils.android.settings.booleanPreferenceState
import com.omnidroid.app.utils.android.settings.indexPreferenceState
import com.omnidroid.app.utils.android.settings.intPreferenceState
import com.omnidroid.app.utils.android.settings.stringPreferenceState
import com.omnidroid.app.utils.android.stringListResource
import com.omnidroid.lib.library.MetaSystemID

@Composable
internal fun DisplaySettings(navController: NavController, availableConsoles: List<MetaSystemID>) {
    DisplayAppearanceSettings()
    SettingsHorizontalDivider()
    DisplayLayoutSettings(navController)
    SettingsHorizontalDivider()
    StartupScreenSettings(availableConsoles)
    SettingsHorizontalDivider()
    GameVisualSettings()
}

@Composable
private fun DisplayAppearanceSettings() {
    OmnidroidSettingsGroup(titleRes = R.string.settings_section_appearance) {
        OmnidroidSettingsSegmented(
            state =
                indexPreferenceState(
                    R.string.pref_key_app_theme,
                    "dark",
                    stringListResource(R.array.pref_key_app_theme_values).toList(),
                ),
            titleRes = R.string.settings_title_app_theme,
            items = stringListResource(R.array.pref_key_app_theme_display_names),
        )
        val accent = stringPreferenceState(R.string.pref_key_accent_color, AccentPreset.GREEN.key)
        val dark = LocalAppDarkTheme.current
        val presets = AccentPreset.entries
        OmnidroidSettingsColorChoice(
            selectedIndex = presets.indexOf(AccentPreset.fromKey(accent.value)),
            colors = presets.map { it.color(dark) },
            labels = presets.map { stringResource(it.labelRes()) },
            onSelect = { accent.value = presets[it].key },
            titleRes = R.string.settings_title_accent_color,
            subtitleRes = R.string.settings_description_accent_color,
        )
    }
}

@Composable
private fun DisplayLayoutSettings(navController: NavController) {
    val uiScaleStep =
        intPreferenceState(
            key = stringResource(id = R.string.pref_key_button_ui_scale_step),
            default = UiScaleHelper.DEFAULT_STEP,
        )
    val scalePercentage =
        UiScaleHelper.percentageForStep(uiScaleStep.value)

    OmnidroidSettingsGroup(
        titleRes = R.string.settings_section_layout,
    ) {
        OmnidroidSettingsMenuLink(
            titleRes = R.string.settings_title_button_ui_scale,
            subtitle = {
                Text(
                    text =
                        stringResource(
                            id = R.string.settings_description_button_ui_scale,
                            scalePercentage,
                        ),
                )
            },
            onClick = { navController.navigateToRoute(MainRoute.SETTINGS_UI_SCALE) },
        )
        OmnidroidSettingsSwitch(
            state = booleanPreferenceState(R.string.pref_key_console_bar_bottom_landscape, false),
            titleRes = R.string.settings_title_console_bar_bottom_landscape,
            subtitleRes = R.string.settings_description_console_bar_bottom_landscape,
        )
        val carouselStyles = ConsoleCarouselStyle.entries
        OmnidroidSettingsSegmented(
            state =
                indexPreferenceState(
                    R.string.pref_key_console_carousel_style,
                    ConsoleCarouselStyle.default.preferenceValue,
                    carouselStyles.map { it.preferenceValue },
                ),
            titleRes = R.string.settings_title_carousel_style,
            items = carouselStyles.map { stringResource(it.titleRes) },
        )
    }
}

@Composable
private fun StartupScreenSettings(availableConsoles: List<MetaSystemID>) {
    val context = LocalContext.current
    val startupStore = remember { LibraryStartupStore(context) }
    val selected by startupStore.observe().collectAsState(initial = startupStore.get())
    var showPicker by remember { mutableStateOf(false) }
    val resumeLastGame = booleanPreferenceState(R.string.pref_key_resume_last_game_on_launch, false)

    val destinations = remember(availableConsoles) { startupDestinations(availableConsoles) }

    OmnidroidSettingsGroup(
        titleRes = R.string.settings_section_startup,
    ) {
        OmnidroidSettingsMenuLink(
            titleRes = R.string.settings_title_startup_destination,
            subtitle = { Text(text = startupDestinationLabel(selected)) },
            onClick = { showPicker = true },
        )
        OmnidroidSettingsSwitch(
            state = resumeLastGame,
            titleRes = R.string.settings_title_resume_last_game_on_launch,
            subtitleRes = R.string.settings_description_resume_last_game_on_launch,
        )
    }

    if (!showPicker) return

    StartupDestinationPickerDialog(
        destinations = destinations,
        selected = selected,
        onSelected = { destination ->
            startupStore.set(destination)
            showPicker = false
        },
        onDismiss = { showPicker = false },
    )
}

@Composable
private fun GameVisualSettings() {
    val hdMode = booleanPreferenceState(R.string.pref_key_hd_mode, false)
    val immersiveMode = booleanPreferenceState(R.string.pref_key_enable_immersive_mode, false)
    val hdModeAllowed = rememberHdModeAllowed()

    LaunchedEffect(hdModeAllowed) {
        if (!hdModeAllowed && hdMode.value) {
            hdMode.value = false
        }
    }

    OmnidroidSettingsGroup(titleRes = R.string.settings_section_game_visuals) {
        OmnidroidSettingsSwitch(
            state = immersiveMode,
            titleRes = R.string.settings_title_immersive_mode,
            subtitleRes = R.string.settings_description_immersive_mode,
        )
        OmnidroidSettingsSwitch(
            enabled = hdModeAllowed,
            state = hdMode,
            titleRes = R.string.settings_title_hd_mode,
            subtitle = {
                Text(
                    text =
                        stringResource(
                            if (hdModeAllowed) {
                                R.string.settings_description_hd_mode
                            } else {
                                R.string.settings_description_hd_mode_battery
                            },
                        ),
                )
            },
            onCheckedChange = { enabled ->
                if (!hdModeAllowed && enabled) {
                    hdMode.value = false
                }
            },
        )
        OmnidroidSettingsSlider(
            enabled = hdMode.value && hdModeAllowed,
            state =
                intPreferenceState(
                    key = stringResource(id = R.string.pref_key_hd_mode_quality),
                    default = 2,
                ),
            steps = 1,
            valueRange = 0f..2f,
            titleRes = R.string.settings_title_hd_quality,
            subtitleRes = R.string.settings_description_hd_quality,
            valueText = { value ->
                Text(
                    text =
                        stringResource(
                            when (HDModeQuality.parse(value)) {
                                HDModeQuality.LOW -> R.string.settings_hd_quality_low
                                HDModeQuality.MEDIUM -> R.string.settings_hd_quality_medium
                                HDModeQuality.HIGH -> R.string.settings_hd_quality_high
                            },
                        ),
                    style = MaterialTheme.typography.titleMedium,
                )
            },
        )
        OmnidroidSettingsList(
            enabled = !hdMode.value,
            state =
                indexPreferenceState(
                    R.string.pref_key_shader_filter,
                    "auto",
                    stringListResource(R.array.pref_key_shader_filter_values).toList(),
                ),
            titleRes = R.string.display_filter,
            items = stringListResource(R.array.pref_key_shader_filter_display_names),
        )
    }
}

private fun AccentPreset.labelRes(): Int =
    when (this) {
        AccentPreset.GREEN -> R.string.accent_color_green
        AccentPreset.BLUE -> R.string.accent_color_blue
        AccentPreset.PURPLE -> R.string.accent_color_purple
        AccentPreset.PINK -> R.string.accent_color_pink
        AccentPreset.RED -> R.string.accent_color_red
        AccentPreset.ORANGE -> R.string.accent_color_orange
        AccentPreset.YELLOW -> R.string.accent_color_yellow
        AccentPreset.TEAL -> R.string.accent_color_teal
        AccentPreset.WHITE -> R.string.accent_color_white
    }
