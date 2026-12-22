package com.omnidroid.app.mobile.feature.gamemenu

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.runtime.Composable
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.omnidroid.R

fun NavGraphBuilder.composable(
    route: GameMenuRoute,
    content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) {
    this.composable(route = route.route, content = content)
}

fun NavController.navigateToRoute(route: GameMenuRoute) {
    this.navigate(route.route)
}

enum class GameMenuRoute(
    val route: String,
    val titleId: Int,
    val parent: GameMenuRoute?,
) {
    HOME(
        route = "home",
        titleId = R.string.game_menu_title,
        parent = null,
    ),
    SAVE(
        route = "save",
        titleId = R.string.game_menu_save,
        parent = HOME,
    ),
    LOAD(
        route = "load",
        titleId = R.string.game_menu_load,
        parent = HOME,
    ),
    OPTIONS(
        route = "options",
        titleId = R.string.game_menu_emulator_settings,
        parent = HOME,
    ),
    ON_SCREEN_SHORTCUTS(
        route = "on-screen-shortcuts",
        titleId = R.string.game_menu_on_screen_shortcuts,
        parent = HOME,
    ),
    PERFORMANCE_OVERLAY(
        route = "performance-overlay",
        titleId = R.string.performance_overlay_title,
        parent = HOME,
    ),
    CHEATS(route = "cheats", titleId = R.string.cheats_title, parent = HOME),
    ACHIEVEMENTS(
        route = "achievements",
        titleId = R.string.ra_menu_achievements,
        parent = HOME,
    ),
    ;

    fun canGoBack(): Boolean = parent != null

    companion object {
        fun findByRoute(route: String): GameMenuRoute = values().first { it.route == route }
    }
}
