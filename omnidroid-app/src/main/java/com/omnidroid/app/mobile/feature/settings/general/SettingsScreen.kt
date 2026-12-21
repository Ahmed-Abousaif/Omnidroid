package com.omnidroid.app.mobile.feature.settings.general

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.navigation.NavController
import com.omnidroid.app.mobile.shared.compose.ui.homeChromeBackground
import com.omnidroid.app.mobile.shared.compose.ui.hugDisplayCutout
import com.omnidroid.app.mobile.shared.controller.LocalControllerNavigation
import com.omnidroid.lib.library.MetaSystemID
import kotlinx.coroutines.yield

@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel,
    navController: NavController,
    availableConsoles: List<MetaSystemID> = emptyList(),
) {
    val state =
        viewModel.uiState
            .collectAsState(SettingsViewModel.State())
            .value

    val scanInProgress =
        viewModel.directoryScanInProgress
            .collectAsState(false)
            .value

    val indexingInProgress =
        viewModel.indexingInProgress
            .collectAsState(false)
            .value

    val cacheState by viewModel.cacheState.collectAsState()

    var section by rememberSaveable { mutableStateOf(SettingsSection.LIBRARY) }
    var path by remember { mutableStateOf(SettingsBackStack<SettingsSubscreen>()) }
    val activeSubscreen = path.current
    var pendingContentFocus by remember { mutableStateOf(true) }
    val contentFocusRequester = remember { FocusRequester() }
    val sidebarFocusRequesters =
        remember {
            SettingsSection.values().associateWith { FocusRequester() }
        }
    val controllerNav = LocalControllerNavigation.current
    val focusManager = LocalFocusManager.current

    val cycleSection by rememberUpdatedState { delta: Int ->
        val values = SettingsSection.values()
        val next = values[(values.indexOf(section) + delta).mod(values.size)]
        section = next
        path = SettingsBackStack()
        pendingContentFocus = true
    }

    BackHandler(enabled = activeSubscreen != null) {
        path = path.pop()
        pendingContentFocus = true
    }

    DisposableEffect(controllerNav, activeSubscreen) {
        val prevBack = controllerNav?.onBack
        controllerNav?.onCycleSettings = { cycleSection(it) }
        if (activeSubscreen != null) {
            controllerNav?.onBack = {
                path = path.pop()
                pendingContentFocus = true
            }
        }
        onDispose {
            controllerNav?.onCycleSettings = null
            if (activeSubscreen != null) {
                controllerNav?.onBack = prevBack ?: {}
            }
        }
    }

    LaunchedEffect(section, activeSubscreen, pendingContentFocus) {
        if (!pendingContentFocus) return@LaunchedEffect
        if (activeSubscreen == SettingsSubscreen.COVER_MANAGER) {
            focusManager.clearFocus(force = true)
            pendingContentFocus = false
            return@LaunchedEffect
        }
        pendingContentFocus = false
        yield()
        runCatching { contentFocusRequester.requestFocus() }
    }

    val content: @Composable (Modifier) -> Unit = { paneModifier ->
        SettingsContentPane(
            section = section,
            activeSubscreen = activeSubscreen,
            parentTitleId = path.parent?.titleId ?: section.titleId,
            onNavigateSubscreen = {
                path = path.push(it)
                pendingContentFocus = true
            },
            onBackToSection = {
                path = path.pop()
                pendingContentFocus = true
            },
            state = state,
            cacheState = cacheState,
            scanInProgress = scanInProgress,
            indexingInProgress = indexingInProgress,
            viewModel = viewModel,
            navController = navController,
            availableConsoles = availableConsoles,
            modifier = paneModifier,
        )
    }

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .homeChromeBackground(),
    ) {
        val isLandscape = maxWidth > maxHeight

        if (isLandscape) {
            Row(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .hugDisplayCutout(WindowInsetsSides.Horizontal),
            ) {
                SettingsSidebar(
                    modifier =
                        Modifier
                            .focusProperties {
                                right = contentFocusRequester
                                // Land on the open section, not the nearest one (focusing a section opens it).
                                onEnter = { sidebarFocusRequesters.getValue(section).requestFocus() }
                            }.focusGroup(),
                    selected = section,
                    focusRequesters = sidebarFocusRequesters,
                    onFocused = {
                        if (section != it) {
                            section = it
                            path = SettingsBackStack()
                        }
                    },
                    onActivate = {
                        section = it
                        path = SettingsBackStack()
                        pendingContentFocus = true
                    },
                )
                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .focusProperties {
                                // Only Left leaves the page for the rail; Up and Down stay in the page.
                                onExit = {
                                    if (requestedFocusDirection == FocusDirection.Up ||
                                        requestedFocusDirection == FocusDirection.Down
                                    ) {
                                        cancelFocusChange()
                                    }
                                }
                            }.focusGroup(),
                ) {
                    val paneModifier = Modifier.fillMaxSize().focusRequester(contentFocusRequester)
                    content(paneModifier)
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                SettingsTopMenu(
                    modifier =
                        Modifier
                            .focusProperties {
                                down = contentFocusRequester
                                // Land on the open section, not the nearest one (focusing a section opens it).
                                onEnter = { sidebarFocusRequesters.getValue(section).requestFocus() }
                            }.focusGroup(),
                    selected = section,
                    focusRequesters = sidebarFocusRequesters,
                    onFocused = {
                        if (section != it) {
                            section = it
                            path = SettingsBackStack()
                        }
                    },
                    onActivate = {
                        section = it
                        path = SettingsBackStack()
                        pendingContentFocus = true
                    },
                )
                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .focusGroup(),
                ) {
                    val paneModifier = Modifier.fillMaxSize().focusRequester(contentFocusRequester)
                    content(paneModifier)
                }
            }
        }
    }
}
