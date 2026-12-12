package com.omnidroid.app.mobile.feature.settings.unrecognized

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.dialog.DialogWidth
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialog
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialogButton
import com.omnidroid.app.mobile.shared.controller.controllerFocusGlow
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsMenuLink
import com.omnidroid.common.kotlin.ArchiveFormat
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.db.entity.UnrecognizedFile

@Composable
fun UnrecognizedFilesScreen(
    modifier: Modifier = Modifier,
    viewModel: UnrecognizedFilesViewModel,
) {
    val files by viewModel.files.collectAsState()
    var choosing by remember { mutableStateOf<UnrecognizedFile?>(null) }
    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.results.collect { added ->
            val message =
                added?.let { context.getString(R.string.unrecognized_files_added, context.getString(it.titleResId)) }
                    ?: context.getString(R.string.unrecognized_files_add_failed)
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    if (files.isEmpty()) {
        Text(
            text = stringResource(R.string.unrecognized_files_empty),
            style = MaterialTheme.typography.bodyLarge,
            modifier = modifier.padding(24.dp),
        )
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 16.dp),
    ) {
        item {
            Text(
                text = stringResource(R.string.unrecognized_files_help),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            )
        }
        items(files, key = { it.fileUri }) { file ->
            OmnidroidSettingsMenuLink(
                title = { Text(file.fileName) },
                subtitle = { Text(file.reason) },
                enabled = consolesFor(file.fileName).isNotEmpty(),
                onClick = { choosing = file },
            )
        }
    }

    choosing?.let { file ->
        ConsoleDialog(
            file = file,
            onChoose = { system ->
                choosing = null
                viewModel.assign(file, system)
            },
            onDismiss = { choosing = null },
        )
    }
}

@Composable
private fun ConsoleDialog(
    file: UnrecognizedFile,
    onChoose: (GameSystem) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val consoles =
        remember(file) { consolesFor(file.fileName).sortedBy { context.getString(it.titleResId).lowercase() } }
    OmnidroidDialog(
        onDismissRequest = onDismiss,
        width = DialogWidth.Standard,
        title = { Text(stringResource(R.string.unrecognized_files_choose_console)) },
        text = {
            Text(file.fileName, modifier = Modifier.padding(bottom = 8.dp))
            consoles.forEach { system ->
                Text(
                    text = stringResource(system.titleResId),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .controllerFocusGlow()
                            .clickable { onChoose(system) }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 8.dp, vertical = 12.dp),
                )
            }
        },
        confirmButton = {
            OmnidroidDialogButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** The consoles that open this kind of file. An archive can hold a game for any of them. */
internal fun consolesFor(fileName: String): List<GameSystem> {
    val extension = fileName.substringAfterLast('.', "").lowercase()
    if (ArchiveFormat.fromExtension(extension) != null) return GameSystem.all()
    return GameSystem.all().filter { extension in it.supportedExtensions }
}
