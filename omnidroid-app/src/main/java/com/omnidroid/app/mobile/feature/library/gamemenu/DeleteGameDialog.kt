package com.omnidroid.app.mobile.feature.library.gamemenu

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.omnidroid.R
import com.omnidroid.app.OmnidroidApplication
import com.omnidroid.app.mobile.shared.compose.dialog.DialogActionRole
import com.omnidroid.app.mobile.shared.compose.dialog.DialogWidth
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialog
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialogButton
import com.omnidroid.app.mobile.shared.compose.ui.isolatedText
import com.omnidroid.app.shared.library.GameDeletion
import com.omnidroid.app.shared.settings.StorageFrameworkPickerLauncher
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.delete.DeletePlan
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

private const val MAX_NAMES = 12

/** Lists exactly what will be deleted, then deletes it. */
@Composable
fun DeleteGameDialog(
    game: Game,
    deletion: GameDeletion,
    onDismiss: () -> Unit,
    onDeleted: (savesLeft: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var plan by remember { mutableStateOf<DeletePlan?>(null) }
    var problem by remember { mutableStateOf<GameDeletion.Outcome?>(null) }
    var withSaves by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    LaunchedEffect(game.id) { plan = deletion.plan(game) }

    fun delete(ready: DeletePlan.Ready) {
        deleting = true
        problem = null
        scope.launch {
            // Leaving the screen must not stop halfway.
            val outcome =
                OmnidroidApplication
                    .scope(context.applicationContext)
                    .async { deletion.delete(game, ready.files.map { it.uri }.toSet(), withSaves) }
                    .await()
            deleting = false
            when (outcome) {
                is GameDeletion.Outcome.Deleted -> onDeleted(outcome.savesLeft)
                is GameDeletion.Outcome.Changed -> plan = outcome.plan
                else -> problem = outcome
            }
        }
    }

    val ready = plan as? DeletePlan.Ready
    val partial = problem as? GameDeletion.Outcome.Partial
    OmnidroidDialog(
        destructive = true,
        width = DialogWidth.Standard,
        dismissOnBackPress = !deleting,
        dismissOnClickOutside = !deleting,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.game_delete_file_title, isolatedText(game.displayName))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    partial != null -> {
                        Text(stringResource(R.string.game_delete_file_partial))
                        FileNames(partial.left)
                    }
                    ready != null -> {
                        Text(stringResource(R.string.game_delete_file_warning))
                        FileNames(ready.files.asReversed().map { it.name })
                        Text(
                            stringResource(
                                R.string.game_delete_file_total,
                                Formatter.formatShortFileSize(context, ready.totalSize),
                            ),
                        )
                        if (ready.kept.isNotEmpty()) {
                            Text(stringResource(R.string.game_delete_file_kept))
                            FileNames(ready.kept)
                        }
                        DeleteSavesChoice(withSaves, enabled = !deleting) { withSaves = it }
                    }
                    else -> Text(stringResource(messageFor(plan)))
                }
                if (deleting || plan == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (problem == GameDeletion.Outcome.GameRunning) Text(stringResource(R.string.game_delete_file_running))
                if (problem == GameDeletion.Outcome.Busy) Text(stringResource(R.string.game_delete_file_busy))
            }
        },
        confirmButton =
            when {
                partial != null -> null
                ready != null -> (
                    {
                        OmnidroidDialogButton(
                            onClick = { delete(ready) },
                            enabled = !deleting,
                            role = DialogActionRole.Destructive,
                        ) {
                            Text(stringResource(R.string.game_delete_file_confirm))
                        }
                    }
                )
                plan == DeletePlan.ReadOnly -> (
                    {
                        OmnidroidDialogButton(
                            onClick = {
                                onDismiss()
                                StorageFrameworkPickerLauncher.pickFolder(context)
                            },
                            role = DialogActionRole.Confirm,
                        ) { Text(stringResource(R.string.save_folder_offer_choose)) }
                    }
                )
                else -> null
            },
        dismissButton = {
            OmnidroidDialogButton(onClick = onDismiss, enabled = !deleting) {
                Text(stringResource(if (partial != null) R.string.ok else R.string.cancel))
            }
        },
    )
}

private fun messageFor(plan: DeletePlan?) =
    when (plan) {
        null, is DeletePlan.Ready -> R.string.game_delete_file_checking
        DeletePlan.ReadOnly -> R.string.game_delete_file_read_only
        DeletePlan.Shared -> R.string.game_delete_file_shared
        DeletePlan.Unreachable, DeletePlan.Unsupported -> R.string.game_delete_file_missing
    }

@Composable
private fun FileNames(names: List<String>) {
    val shown = if (names.size > MAX_NAMES + 1) names.take(MAX_NAMES) else names
    val more = names.size - shown.size
    Text(
        (shown.map { "•\u00A0" + isolatedText(it) } + listOfNotNull("+$more".takeIf { more > 0 })).joinToString("\n"),
    )
}

@Composable
private fun DeleteSavesChoice(
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(stringResource(R.string.game_delete_file_saves), Modifier.weight(1f))
    }
}
