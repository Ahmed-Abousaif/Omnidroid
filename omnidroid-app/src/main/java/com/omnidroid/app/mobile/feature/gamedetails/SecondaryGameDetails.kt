package com.omnidroid.app.mobile.feature.gamedetails

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.omnidroid.app.mobile.shared.compose.ui.AppTheme
import com.omnidroid.app.mobile.shared.compose.ui.chromeContentColor
import com.omnidroid.app.mobile.shared.compose.ui.homeChromeBackground
import com.omnidroid.lib.library.db.entity.Game
import kotlinx.coroutines.delay

private const val SELECTION_SETTLE_MS = 200L

/**
 * The details screen for an extra display, following the game selected in the library on the main
 * one. Its window can't take text or open dialogs, so editing goes through [onOpenSettings].
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SecondaryGameDetails(
    selected: Game?,
    viewModelFactory: (Game) -> GameDetailsViewModel.Factory,
    onPlay: (Game) -> Unit,
    onFavoriteToggle: (Game, Boolean) -> Unit,
    onOpenSettings: (Game) -> Unit,
) {
    // Scrolling quickly through the library must not load every game on the way.
    var shown by remember { mutableStateOf(selected) }
    LaunchedEffect(selected) {
        if (shown != null) delay(SELECTION_SETTLE_MS)
        shown = selected ?: shown
    }
    AppTheme(syncSystemBars = false) {
        CompositionLocalProvider(LocalContentColor provides chromeContentColor) {
            // This window never has focus, so it can't hide the display's own bars.
            // The page scrolls, so only its top and sides need to keep clear.
            val bars =
                WindowInsets.systemBars
                    .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
                    .asPaddingValues()
            SharedTransitionLayout(Modifier.fillMaxSize().homeChromeBackground()) {
                AnimatedContent(
                    targetState = shown,
                    contentKey = { it?.id },
                    transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(200)) },
                    label = "secondaryGameDetails",
                ) { game ->
                    if (game == null) return@AnimatedContent
                    // One store per game, cleared as soon as its page is gone.
                    val owner = remember(game.id) { PageViewModels() }
                    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
                    GameDetailsScreen(
                        modifier = Modifier.fillMaxSize().padding(bars),
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this,
                        viewModel = viewModel(viewModelStoreOwner = owner, factory = viewModelFactory(game)),
                        onBack = {},
                        onPlay = onPlay,
                        onFavoriteToggle = onFavoriteToggle,
                        onOpenSettings = onOpenSettings,
                        backdropTopBleed = bars.calculateTopPadding(),
                        editInPlace = false,
                    )
                }
            }
        }
    }
}

private class PageViewModels : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
}
