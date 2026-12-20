package com.omnidroid.app.mobile.feature.settings.general

import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import com.omnidroid.app.mobile.shared.compose.dialog.DialogActionRole
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialog
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialogButton
import com.omnidroid.app.mobile.shared.compose.ui.findComponentActivity
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsGroup
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsList
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsMenuLink
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsSwitch
import com.omnidroid.app.utils.android.settings.SettingsHorizontalDivider
import com.omnidroid.app.utils.android.settings.booleanPreferenceState
import com.omnidroid.app.utils.android.settings.indexPreferenceState
import com.omnidroid.lib.android.AppLanguage

@Composable
internal fun AdvancedSettings(
    cacheState: SettingsViewModel.CacheState?,
    viewModel: SettingsViewModel,
) {
    val factoryResetDialogState = remember { mutableStateOf(false) }

    if (cacheState != null) {
        OmnidroidSettingsGroup(
            titleRes = R.string.settings_section_performance,
        ) {
            OmnidroidSettingsSwitch(
                state = booleanPreferenceState(R.string.pref_key_low_latency_audio, true),
                titleRes = R.string.settings_title_low_latency_audio,
                subtitleRes = R.string.settings_description_low_latency_audio,
            )
            OmnidroidSettingsList(
                titleRes = R.string.settings_title_maximum_cache_usage,
                items = cacheState.displayNames,
                state =
                    indexPreferenceState(
                        R.string.pref_key_max_cache_size,
                        cacheState.default,
                        cacheState.values,
                    ),
            )
            OmnidroidSettingsSwitch(
                state = booleanPreferenceState(R.string.pref_key_allow_direct_game_load, true),
                titleRes = R.string.settings_title_direct_game_load,
                subtitleRes = R.string.settings_description_direct_game_load,
            )
        }
        SettingsHorizontalDivider()
    }

    OmnidroidSettingsGroup {
        OmnidroidSettingsMenuLink(
            titleRes = R.string.settings_title_reset_settings,
            subtitleRes = R.string.settings_description_reset_settings,
            onClick = { factoryResetDialogState.value = true },
        )
    }

    if (factoryResetDialogState.value) {
        FactoryResetDialog(factoryResetDialogState, viewModel)
    }
}

@Composable
private fun FactoryResetDialog(
    factoryResetDialogState: MutableState<Boolean>,
    viewModel: SettingsViewModel,
) {
    val onDismiss = { factoryResetDialogState.value = false }
    OmnidroidDialog(
        destructive = true,
        title = { Text(stringResource(id = R.string.reset_settings_warning_message_title)) },
        text = { Text(stringResource(id = R.string.reset_settings_warning_message_description)) },
        onDismissRequest = onDismiss,
        confirmButton = {
            val context = LocalContext.current
            OmnidroidDialogButton(
                onClick = {
                    viewModel.resetAllSettings()
                    factoryResetDialogState.value = false
                    if (AppLanguage.select(context, null)) context.findComponentActivity()?.recreate()
                    Toast.makeText(context, R.string.reset_settings_done, Toast.LENGTH_SHORT).show()
                },
                role = DialogActionRole.Destructive,
            ) {
                Text(text = stringResource(id = R.string.reset_settings_confirm))
            }
        },
        dismissButton = {
            OmnidroidDialogButton(onClick = onDismiss) {
                Text(text = stringResource(id = R.string.cancel))
            }
        },
    )
}
