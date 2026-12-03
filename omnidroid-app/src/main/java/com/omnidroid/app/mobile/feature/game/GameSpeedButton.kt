package com.omnidroid.app.mobile.feature.game

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.ui.libraryAccentColor

@Composable
internal fun GameSpeedButton(
    frameSpeed: Int,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.game_speed)
    val multiplier = stringResource(R.string.game_playback_speed, frameSpeed)
    val toggleLabel = stringResource(R.string.game_toggle_double_speed)
    val active = frameSpeed > 1
    val accent = libraryAccentColor
    val foreground = Color(0xFFF5F3FA)
    val borderColor = if (active) accent.copy(alpha = 0.40f) else foreground.copy(alpha = 0.10f)
    val multiplierFill = if (active) accent.copy(alpha = 0.38f) else foreground.copy(alpha = 0.08f)
    val shadowRadius = with(LocalDensity.current) { 1.5.dp.toPx() }
    val labelStyle = MaterialTheme.typography.labelMedium.copy(shadow = Shadow(Color.Black, blurRadius = shadowRadius))

    Box(
        modifier =
            modifier
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .clip(CircleShape)
                .clearAndSetSemantics {
                    role = Role.Button
                    contentDescription = label
                    stateDescription = multiplier
                    onClick(label = toggleLabel) {
                        onToggle()
                        true
                    }
                }.clickable(onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier =
                Modifier
                    .background(Color(0x701B1B22), CircleShape)
                    .border(1.dp, borderColor, CircleShape)
                    .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = foreground,
                style = labelStyle,
            )
            Text(
                text = multiplier,
                modifier =
                    Modifier
                        .background(multiplierFill, CircleShape)
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                color = foreground,
                style = labelStyle,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
