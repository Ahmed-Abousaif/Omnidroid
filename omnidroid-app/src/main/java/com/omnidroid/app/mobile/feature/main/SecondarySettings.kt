package com.omnidroid.app.mobile.feature.main

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.omnidroid.R
import com.omnidroid.app.mobile.feature.settings.general.SettingsViewModel
import com.omnidroid.app.mobile.shared.compose.sidemenu.LocalSideMenuFillsScreen
import com.omnidroid.app.mobile.shared.compose.ui.AppTheme
import com.omnidroid.app.mobile.shared.compose.ui.FloatingChromeButton
import com.omnidroid.app.mobile.shared.compose.ui.LocalAdaptiveLayout
import com.omnidroid.app.mobile.shared.compose.ui.calculateAdaptiveLayoutSpec
import com.omnidroid.app.mobile.shared.compose.ui.chromeContentColor
import com.omnidroid.app.mobile.shared.compose.ui.homeChromeBackground
import com.omnidroid.app.mobile.shared.controller.ControllerHintBar
import com.omnidroid.app.mobile.shared.controller.ControllerHints
import com.omnidroid.app.mobile.shared.controller.LocalControllerNavigation
import com.omnidroid.lib.library.MetaSystemID

/** The app's settings on an extra display, with their own navigation. */
@Composable
internal fun SecondarySettings(
    host: ComponentActivity,
    viewModelFactory: SettingsViewModel.Factory,
    availableConsoles: List<MetaSystemID>,
    gamepadConnected: Boolean,
) {
    SecondarySettingsTheme {
        val navController = rememberNavController()
        val route =
            navController
                .currentBackStackEntryAsState()
                .value
                ?.destination
                ?.route
                ?.let(MainRoute::findByRoute) ?: MainRoute.SETTINGS
        val hints =
            ControllerHints.carousel(
                switchConsoles = stringResource(R.string.controller_hint_switch_categories),
                select = stringResource(R.string.controller_hint_select),
                back = stringResource(R.string.controller_hint_back),
            )
        val controllerNav = LocalControllerNavigation.current
        SideEffect {
            controllerNav?.onPrevConsole = { controllerNav.onCycleSettings?.invoke(-1) }
            controllerNav?.onNextConsole = { controllerNav.onCycleSettings?.invoke(1) }
        }
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            // The preview draws the library's own bars.
            if (route != MainRoute.SETTINGS_UI_SCALE) {
                SettingsHeader(
                    title = stringResource(route.titleId),
                    canGoBack = route != MainRoute.SETTINGS,
                    onClick = { if (!navController.popBackStack()) host.finish() },
                )
            }
            NavHost(navController, MainRoute.SETTINGS.route, Modifier.weight(1f).fillMaxWidth()) {
                settingsDestinations(navController, Modifier.fillMaxSize(), viewModelFactory, availableConsoles)
            }
            if (gamepadConnected && controllerNav?.modalNavigation == null) {
                ControllerHintBar(visible = true, hints = hints)
            }
        }
    }
}

/** A library game's menu on an extra display, across the whole screen. */
@Composable
internal fun SecondaryGameSettings(menu: @Composable () -> Unit) {
    SecondarySettingsTheme {
        CompositionLocalProvider(LocalSideMenuFillsScreen provides true, content = menu)
    }
}

@Composable
private fun SecondarySettingsTheme(content: @Composable () -> Unit) {
    AppTheme(syncSystemBars = false) {
        BoxWithConstraints(Modifier.fillMaxSize().homeChromeBackground()) {
            CompositionLocalProvider(
                LocalAdaptiveLayout provides calculateAdaptiveLayoutSpec(maxWidth, maxHeight),
                LocalContentColor provides chromeContentColor,
                content = content,
            )
        }
    }
}

@Composable
private fun SettingsHeader(
    title: String,
    canGoBack: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FloatingChromeButton(onClick = onClick) {
            Icon(
                imageVector = if (canGoBack) Icons.AutoMirrored.Filled.ArrowBack else Icons.Filled.Close,
                contentDescription = stringResource(if (canGoBack) R.string.back else R.string.close),
                modifier = Modifier.size(20.dp),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.padding(start = 8.dp),
            maxLines = 1,
        )
    }
}
