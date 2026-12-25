package com.omnidroid.app.mobile.feature.main

import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import com.omnidroid.app.mobile.feature.settings.general.SettingsScreen
import com.omnidroid.app.mobile.feature.settings.general.SettingsSubscreen
import com.omnidroid.app.mobile.feature.settings.general.SettingsSubscreenContent
import com.omnidroid.app.mobile.feature.settings.general.SettingsViewModel
import com.omnidroid.app.mobile.feature.settings.uiscale.UiScalePreviewScreen
import com.omnidroid.lib.library.MetaSystemID

private val SUBSCREENS =
    listOf(
        MainRoute.SETTINGS_UNRECOGNIZED to SettingsSubscreen.UNRECOGNIZED_FILES,
        MainRoute.SETTINGS_BIOS to SettingsSubscreen.BIOS,
        MainRoute.SETTINGS_CORES_SELECTION to SettingsSubscreen.CORES_SELECTION,
        MainRoute.SETTINGS_GRAPHICS_API to SettingsSubscreen.GRAPHICS_API,
        MainRoute.SETTINGS_INPUT_DEVICES to SettingsSubscreen.INPUT_DEVICES,
        MainRoute.SETTINGS_SAVE_SYNC to SettingsSubscreen.SAVE_SYNC,
        MainRoute.SETTINGS_DEVICE_PROFILE to SettingsSubscreen.DEVICE_PROFILE,
    )

/** Every settings screen, for the main display's navigation and the extra display's own. */
internal fun NavGraphBuilder.settingsDestinations(
    navController: NavHostController,
    modifier: Modifier,
    viewModelFactory: SettingsViewModel.Factory,
    availableConsoles: List<MetaSystemID>,
) {
    composable(MainRoute.SETTINGS) {
        SettingsScreen(
            modifier = modifier,
            viewModel = viewModel(factory = viewModelFactory),
            navController = navController,
            availableConsoles = availableConsoles,
        )
    }
    SUBSCREENS.forEach { (route, subscreen) ->
        composable(route) { SettingsSubscreenContent(subscreen = subscreen, key = null, modifier = modifier) }
    }
    composable(MainRoute.SETTINGS_UI_SCALE) {
        UiScalePreviewScreen(
            availableConsoles = availableConsoles,
            onDismiss = { navController.popBackStack() },
        )
    }
}
