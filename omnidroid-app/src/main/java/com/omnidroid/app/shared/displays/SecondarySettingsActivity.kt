package com.omnidroid.app.shared.displays

import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.omnidroid.app.OmnidroidApplication
import com.omnidroid.app.mobile.shared.controller.ControllerInputBridge
import com.omnidroid.app.mobile.shared.controller.ControllerNavigationState
import com.omnidroid.app.mobile.shared.controller.LocalControllerNavigation
import com.omnidroid.lib.android.RetrogradeComponentActivity
import dagger.hilt.android.AndroidEntryPoint

/** Settings for an extra display, drawn by the main display's activity. */
class SettingsPanel(
    val content: @Composable (host: SecondarySettingsActivity) -> Unit,
)

/**
 * Shows [DisplayClient.settingsPanel] on an extra display. Settings need text input, dialogs and
 * controller focus, which the windows with details and metrics don't have. Those step aside while
 * this is open, since an extra display with one of the app's activities is no output target.
 */
@AndroidEntryPoint
class SecondarySettingsActivity : RetrogradeComponentActivity() {
    private val controllerBridge = ControllerInputBridge()
    private val displays get() = (application as OmnidroidApplication).displays

    // Built once: dispatchGenericMotionEvent runs for every stick, trigger and mouse event.
    private val stickKeyDispatch: (KeyEvent) -> Boolean by lazy {
        controllerBridge.keyed(this) { super.dispatchKeyEvent(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        hideSystemBars()
        setContent {
            val panel by displays.settingsPanel.collectAsState()
            val controllerNav = remember(panel) { controllerNavigation() }
            SideEffect { controllerBridge.navigation = controllerNav }
            LaunchedEffect(panel) { if (panel == null) finish() }
            panel?.let {
                key(it) {
                    CompositionLocalProvider(LocalControllerNavigation provides controllerNav) { it.content(this) }
                }
            }
        }
    }

    private fun controllerNavigation() =
        ControllerNavigationState().apply {
            onBack = { onBackPressedDispatcher.onBackPressed() }
        }

    override fun finish() {
        displays.closeSettings()
        super.finish()
        displays.returnFocus(this)
    }

    override fun onDestroy() {
        // The system can remove the task without calling finish().
        if (isFinishing) displays.closeSettings()
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        controllerBridge.dispatchKey(event) { super.dispatchKeyEvent(it) }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
        controllerBridge.dispatchMotion(event, stickKeyDispatch) || super.dispatchGenericMotionEvent(event)

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun hideSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}
