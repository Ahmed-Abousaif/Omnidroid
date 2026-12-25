package com.omnidroid.app.shared.displays

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.omnidroid.R
import com.omnidroid.app.OmnidroidApplication
import com.omnidroid.app.mobile.shared.compose.ui.AppTheme

/** Everything an extra display shows except a console's touch screen, which the renderer draws. */
@Composable
internal fun SecondaryDisplayPage(
    state: SecondaryDisplayState,
    actions: SecondaryDisplayActions,
) {
    when (state.mode) {
        SecondaryDisplayMode.DASHBOARD ->
            // Dark whatever the app's theme, like everything else around a running game.
            AppTheme(followUserPreference = false) {
                SecondaryDashboard(
                    state = state,
                    onCommand = actions::command,
                    onShowTouchScreen = actions::toggleDashboard.takeIf { state.consoleAspect > 0f },
                )
            }
        SecondaryDisplayMode.DETAILS -> {
            val application = LocalContext.current.applicationContext as OmnidroidApplication
            val panel by application.displays.libraryPanel.collectAsState()
            panel?.content?.invoke() ?: LookUp()
        }
        else -> LookUp()
    }
}

@Composable
private fun LookUp() {
    AppTheme(followUserPreference = false) {
        Column(
            modifier = Modifier.fillMaxSize().background(colorResource(R.color.secondary_display_background)),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // The launcher icon keeps a wide empty margin around the logo; let it overflow.
            Image(
                painter = painterResource(R.drawable.omnidroid_launcher_foreground),
                contentDescription = stringResource(R.string.omnidroid_name),
                modifier = Modifier.size(150.dp).requiredSize(260.dp),
            )
            Text(
                text = stringResource(R.string.displays_look_up),
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
            )
        }
    }
}
