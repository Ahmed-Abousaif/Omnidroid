package com.omnidroid.app.mobile.shared.compose.gamemenu

import androidx.annotation.DrawableRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.sidemenu.SideMenuPageScope
import com.omnidroid.app.mobile.shared.compose.sidemenu.MenuOption
import com.omnidroid.app.mobile.shared.compose.sidemenu.MenuAction
import com.omnidroid.app.mobile.shared.compose.sidemenu.MenuChoice
import com.omnidroid.lib.savesync.GameCloudSyncOverride

@Composable
fun MenuDrawableIcon(@DrawableRes drawable: Int) = Icon(painterResource(drawable), contentDescription = null)

@Composable
fun SideMenuPageScope.FrameSpeedMenuChoice(value: Float, onSelected: (Float) -> Unit) {
    var showDialog by remember { mutableStateOf(false) }
    MenuAction(
        id = "frame-speed", titleRes = R.string.game_menu_game_speed,
        icon = { MenuDrawableIcon(R.drawable.ic_menu_fast_forward) },
        action = { Text(gameSpeedLabel(value), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
        onClick = { showDialog = true },
    )
    if (showDialog) {
        GameSpeedDialog(
            value = value,
            onDismiss = { showDialog = false },
            onConfirm = { speed ->
                showDialog = false
                if (speed != value) onSelected(speed)
            },
        )
    }
}

@Composable
fun SideMenuPageScope.CloudSaveMenuChoice(value: GameCloudSyncOverride, onSelected: (GameCloudSyncOverride) -> Unit) {
    val labels = listOf(
        stringResource(R.string.game_cloud_save_inherit),
        stringResource(R.string.game_cloud_save_always),
        stringResource(R.string.game_cloud_save_never),
    )
    MenuChoice(
        id = "cloud-override", titleRes = R.string.game_cloud_save,
        options = GameCloudSyncOverride.entries.zip(labels) { raw, label -> MenuOption(raw, label) }, value = value,
        icon = { Icon(Icons.Outlined.CloudSync, contentDescription = null) }, onSelected = onSelected,
    )
}
