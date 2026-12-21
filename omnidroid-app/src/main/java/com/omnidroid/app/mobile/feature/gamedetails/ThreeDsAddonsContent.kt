package com.omnidroid.app.mobile.feature.gamedetails

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.ui.chromeColors
import com.omnidroid.app.mobile.shared.compose.ui.chromeMutedContentColor
import com.omnidroid.app.mobile.shared.compose.ui.libraryAccentColor
import com.omnidroid.app.mobile.shared.compose.ui.onLibraryAccentColor
import com.omnidroid.app.mobile.shared.controller.controllerFocusGlow
import com.omnidroid.lib.library.scan.CiaContent

private val AddonRowShape = RoundedCornerShape(8.dp)

/** The DLC & Updates tab of a 3DS game: each update or DLC CIA, turned on to install it. */
@Composable
internal fun ThreeDsAddonsContent(
    modifier: Modifier,
    state: ThreeDsAddons.State,
    onToggle: (ThreeDsAddons.Addon, Boolean) -> Unit,
) {
    val message =
        when {
            !state.titleKnown -> R.string.threeds_addons_title_unknown
            state.addons.isEmpty() -> R.string.threeds_addons_empty
            else -> null
        }
    if (message != null) {
        Box(modifier = modifier.padding(16.dp), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(message),
                style = MaterialTheme.typography.bodyMedium,
                color = chromeMutedContentColor,
                textAlign = TextAlign.Center,
            )
        }
        return
    }
    Column(
        modifier = modifier.padding(top = 2.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.threeds_addons_hint),
            style = MaterialTheme.typography.labelSmall,
            color = chromeMutedContentColor.copy(alpha = 0.8f),
        )
        state.failedFileName?.let {
            Text(
                text = stringResource(R.string.threeds_addon_failed, it),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        state.addons.forEach { addon ->
            ThreeDsAddonRow(
                addon = addon,
                busy = state.busyUri == addon.fileUri,
                enabled = state.busyUri == null,
                onToggle = { onToggle(addon, it) },
            )
        }
    }
}

@Composable
private fun ThreeDsAddonRow(
    addon: ThreeDsAddons.Addon,
    busy: Boolean,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    val baseName = addon.fileName.substringBeforeLast('.')
    val name = remember(addon.fileName) { baseName.replace(ADDON_FILE_TAG, "").trim().ifBlank { baseName } }
    val kind =
        stringResource(
            if (addon.kind == CiaContent.Kind.UPDATE) R.string.threeds_addon_update else R.string.threeds_addon_dlc,
        )
    val installed =
        when {
            addon.installedVersion == null -> null
            addon.installedVersion == addon.version -> stringResource(R.string.threeds_addon_installed)
            else -> stringResource(R.string.threeds_addon_installed_version, "v${addon.installedVersion}")
        }
    val subtitle = listOfNotNull(kind, addon.version?.let { "v$it" }, installed).joinToString(" · ")
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .controllerFocusGlow(AddonRowShape)
                .clip(AddonRowShape)
                .background(chromeColors.panel.copy(alpha = 0.16f))
                .border(1.dp, chromeColors.content.copy(alpha = 0.08f), AddonRowShape)
                .toggleable(value = addon.isInstalled, enabled = enabled, role = Role.Switch, onValueChange = onToggle)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
                color = chromeColors.content,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = chromeMutedContentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (busy) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp, color = libraryAccentColor)
        } else {
            Switch(
                checked = addon.isInstalled,
                onCheckedChange = null,
                enabled = enabled,
                colors =
                    SwitchDefaults.colors(
                        checkedTrackColor = libraryAccentColor,
                        checkedThumbColor = onLibraryAccentColor,
                    ),
            )
        }
    }
}
