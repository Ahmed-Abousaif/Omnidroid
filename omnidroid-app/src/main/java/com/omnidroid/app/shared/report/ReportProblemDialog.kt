package com.omnidroid.app.shared.report

import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.dialog.DialogWidth
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialog
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialogButton
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialogTextField
import com.omnidroid.app.mobile.shared.controller.controllerFocusGlow
import com.omnidroid.app.shared.gamecrash.GameFailure
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import timber.log.Timber

private enum class SendState { EDITING, SENDING, FAILED }

/** Lets the player describe a problem, see exactly what goes with it, and send it. */
@Composable
fun ReportProblemDialog(
    failure: GameFailure? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val report by produceState<ProblemReport?>(null) { value = ProblemReport.create(context, failure) }
    var note by rememberSaveable { mutableStateOf("") }
    var showDetails by rememberSaveable { mutableStateOf(false) }
    var state by remember { mutableStateOf(SendState.EDITING) }
    var receipt by rememberSaveable { mutableStateOf<String?>(null) }

    receipt?.let { code ->
        OmnidroidDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.report_sent_title)) },
            text = { SelectionContainer { Text(stringResource(R.string.report_sent_message, code)) } },
            confirmButton = {
                OmnidroidDialogButton(onClick = onDismiss) { Text(stringResource(R.string.settings_action_close)) }
            },
        )
        return
    }

    fun send(current: ProblemReport) {
        state = SendState.SENDING
        scope.launch {
            try {
                val reporter =
                    EntryPointAccessors
                        .fromApplication(context.applicationContext, ProblemReporterEntryPoint::class.java)
                        .problemReporter()
                receipt = reporter.send(current.copy(note = note.trim().ifEmpty { null }))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Cannot send the report")
                state = SendState.FAILED
            }
        }
    }

    OmnidroidDialog(
        width = DialogWidth.Standard,
        onDismissRequest = onDismiss,
        // A stray tap must not throw away what the player wrote.
        dismissOnClickOutside = note.isBlank(),
        title = { Text(stringResource(R.string.report_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OmnidroidDialogTextField(
                    value = note,
                    onValueChange = { note = it.take(ProblemReport.MAX_NOTE_LENGTH) },
                    label = { Text(stringResource(R.string.report_note_label)) },
                    singleLine = false,
                    enabled = state != SendState.SENDING,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                Text(stringResource(R.string.report_what_is_sent), style = MaterialTheme.typography.bodyMedium)
                if (state == SendState.FAILED) {
                    Text(stringResource(R.string.report_failed), color = MaterialTheme.colorScheme.error)
                }
                report?.let { current ->
                    TextButton(onClick = { showDetails = !showDetails }, modifier = Modifier.controllerFocusGlow()) {
                        Text(stringResource(if (showDetails) R.string.report_hide_details else R.string.report_show_details))
                    }
                    if (showDetails) {
                        SelectionContainer {
                            Text(
                                remember(current) { current.preview() },
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            OmnidroidDialogButton(
                onClick = { report?.let(::send) },
                enabled = report != null && state != SendState.SENDING,
            ) {
                Text(stringResource(if (state == SendState.SENDING) R.string.report_sending else R.string.report_send))
            }
        },
        dismissButton = {
            OmnidroidDialogButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface ProblemReporterEntryPoint {
    fun problemReporter(): ProblemReporter
}
