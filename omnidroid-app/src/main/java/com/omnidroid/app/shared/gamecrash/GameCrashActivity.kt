package com.omnidroid.app.shared.gamecrash

import com.omnidroid.app.shared.report.ReportProblemDialog
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.launch
import javax.inject.Inject
import dagger.hilt.android.AndroidEntryPoint
import com.omnidroid.app.shared.bios.BiosImporter
import com.omnidroid.lib.bios.BiosManager
import androidx.lifecycle.lifecycleScope
import androidx.activity.result.contract.ActivityResultContracts
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.omnidroid.R
import com.omnidroid.app.mobile.feature.main.MainActivity
import com.omnidroid.app.mobile.shared.compose.ui.AppTheme
import com.omnidroid.app.mobile.shared.compose.ui.chromeMutedContentColor
import com.omnidroid.app.mobile.shared.controller.ControllerInputBridge
import com.omnidroid.app.mobile.shared.controller.ControllerNavigationState
import com.omnidroid.app.mobile.shared.controller.controllerFocusGlow
import com.omnidroid.lib.android.RetrogradeComponentActivity

/** Says why a game could not start or keep running, and what to do next. */
@AndroidEntryPoint
class GameCrashActivity : RetrogradeComponentActivity() {
    @Inject
    lateinit var biosManager: BiosManager

    @Suppress("DEPRECATION")
    private val failure by lazy { intent.getSerializableExtra(EXTRA_FAILURE) as? GameFailure }

    private val controller =
        ControllerInputBridge().apply {
            navigation = ControllerNavigationState().apply { onBack = ::finish }
        }

    private val stickKeys by lazy { controller.keyed(this) { super.dispatchKeyEvent(it) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val failure = failure
        if (failure == null) {
            finish()
            return
        }
        setContent {
            AppTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    GameFailureScreen(
                        failure = failure,
                        onAddBios = ::pickBios,
                        onRetry = { loadSave -> retry(failure, loadSave) },
                        onClose = ::finish,
                    )
                }
            }
        }
    }

    private val biosPicker =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isEmpty()) return@registerForActivityResult
            lifecycleScope.launch {
                val added = BiosImporter.importAndReport(this@GameCrashActivity, biosManager, uris)
                // Starting the game checks again, and asks for the next file if another is missing.
                if (added) failure?.let { retry(it, it.loadSave) }
            }
        }

    private fun pickBios() = BiosImporter.pick(this, biosPicker)

    private fun retry(
        failure: GameFailure,
        loadSave: Boolean,
    ) {
        startActivity(MainActivity.playIntent(this, failure.game?.id ?: return, loadSave))
        finish()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        controller.dispatchKey(event) { super.dispatchKeyEvent(it) }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
        controller.dispatchMotion(event, stickKeys) || super.dispatchGenericMotionEvent(event)

    companion object {
        private const val EXTRA_FAILURE = "failure"

        fun launch(
            activity: Activity,
            failure: GameFailure,
        ) {
            activity.startActivity(Intent(activity, GameCrashActivity::class.java).putExtra(EXTRA_FAILURE, failure))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameFailureScreen(
    failure: GameFailure,
    onAddBios: () -> Unit,
    onRetry: (loadSave: Boolean) -> Unit,
    onClose: () -> Unit,
) {
    val firstAction = remember { FocusRequester() }
    var reporting by rememberSaveable { mutableStateOf(false) }
    if (reporting) ReportProblemDialog(failure, onDismiss = { reporting = false })
    LaunchedEffect(Unit) { runCatching { firstAction.requestFocus() } }

    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(24.dp).widthIn(max = 480.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.Outlined.WarningAmber,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = chromeMutedContentColor,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                failure.game?.displayName?.let { stringResource(failure.kind.titleRes, it) }
                    ?: stringResource(R.string.game_failure_title_unknown),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                listOfNotNull(
                    failure.message ?: stringResource(failure.kind.messageRes),
                    if (failure.canSkipAutosave) stringResource(R.string.game_failure_autosave_hint) else null,
                ).joinToString(" "),
                style = MaterialTheme.typography.bodyMedium,
                color = chromeMutedContentColor,
                textAlign = TextAlign.Center,
            )
            if (!failure.detail.isNullOrBlank()) {
                Spacer(Modifier.height(16.dp))
                SelectionContainer {
                    Text(
                        failure.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = chromeMutedContentColor,
                        textAlign = TextAlign.Center,
                        maxLines = 6,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val first = Modifier.focusRequester(firstAction)
                val needsBios = failure.missingBios.isNotEmpty()
                if (needsBios) {
                    Button(onClick = onAddBios, modifier = first.controllerFocusGlow()) {
                        Text(stringResource(R.string.bios_import))
                    }
                } else if (failure.canRetry) {
                    Button(onClick = { onRetry(failure.loadSave) }, modifier = first.controllerFocusGlow()) {
                        Text(stringResource(R.string.game_failure_retry))
                    }
                }
                if (failure.canSkipAutosave) {
                    SecondaryAction(R.string.game_failure_retry_without_autosave) { onRetry(false) }
                }
                // A missing BIOS file is for the player to add, not a problem in the app.
                if (!needsBios) SecondaryAction(R.string.report_title) { reporting = true }
                SecondaryAction(
                    R.string.game_failure_back_to_library,
                    modifier = if (!failure.canRetry && !needsBios) first else Modifier,
                    onClick = onClose,
                )
            }
        }
    }
}

@Composable
private fun SecondaryAction(
    textRes: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    TextButton(onClick = onClick, modifier = modifier.controllerFocusGlow()) { Text(stringResource(textRes)) }
}
