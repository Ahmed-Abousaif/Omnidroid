package com.omnidroid.app.shared.game.backend

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.omnidroid.R
import com.omnidroid.lib.android.RetrogradeComponentActivity
import com.omnidroid.lib.backend.RequirementAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Generic Activity for fulfilling RequirementAction via SAF document picker.
 * Replaces console-specific file picker trampolines.
 */
class RequirementPickerLauncherActivity : RetrogradeComponentActivity() {
    private val pickerLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            onPicked(listOfNotNull(uri))
        }

    private val multiplePickerLauncher =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
            onPicked(uris)
        }

    private fun onPicked(uris: List<Uri>) {
        if (uris.isEmpty()) {
            finish()
            return
        }
        val destDirRel = intent.getStringExtra(EXTRA_DESTINATION_DIR) ?: "requirements"
        val destFileName = intent.getStringExtra(EXTRA_DESTINATION_FILE_NAME)
        val isArchive = intent.getBooleanExtra(EXTRA_IS_ARCHIVE, false)
        val backend = intent.getStringExtra(EXTRA_BACKEND)
        val action =
            if (backend != null) {
                RequirementAction.BackendImport(
                    com.omnidroid.lib.backend
                        .BackendID(backend),
                    intent.getStringExtra(EXTRA_OPERATION) ?: "firmware",
                    emptyList(),
                    allowsMultiple = intent.getBooleanExtra(EXTRA_MULTIPLE, false),
                    target = intent.getStringExtra(EXTRA_TARGET),
                )
            } else if (isArchive) {
                RequirementAction.ArchiveImport(
                    destinationDir = destDirRel,
                    fileFilterPattern = intent.getStringExtra(EXTRA_FILTER_PATTERN) ?: ".*\\.nca$",
                )
            } else {
                RequirementAction.FileImport(
                    destinationDir = destDirRel,
                    destinationFileName = destFileName,
                )
            }

        val status =
            android.widget.TextView(this).apply {
                text = getString(R.string.import_installing)
                setPadding(40, 40, 40, 40)
            }
        setContentView(
            android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                addView(android.widget.ProgressBar(this@RequirementPickerLauncherActivity))
                addView(status)
            },
        )
        lifecycleScope.launch {
            val result =
                withContext(Dispatchers.IO) {
                    RequirementImporter.importAll(applicationContext, uris, action) { message ->
                        runOnUiThread { status.text = message }
                    }
                }
            Toast
                .makeText(
                    this@RequirementPickerLauncherActivity,
                    result.message ?: getString(
                        if (result.success) R.string.import_complete else R.string.import_failed,
                    ),
                    Toast.LENGTH_LONG,
                ).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            try {
                if (intent.getBooleanExtra(EXTRA_MULTIPLE, false)) {
                    multiplePickerLauncher.launch(arrayOf("*/*"))
                } else {
                    pickerLauncher.launch(arrayOf("*/*"))
                }
            } catch (e: Exception) {
                Timber.e(e, "Error launching file picker")
                finish()
            }
        }
    }

    companion object {
        private const val EXTRA_DESTINATION_DIR = "extra_destination_dir"
        private const val EXTRA_DESTINATION_FILE_NAME = "extra_destination_file_name"
        private const val EXTRA_IS_ARCHIVE = "extra_is_archive"
        private const val EXTRA_FILTER_PATTERN = "extra_filter_pattern"
        private const val EXTRA_BACKEND = "extra_backend"
        private const val EXTRA_OPERATION = "extra_operation"
        private const val EXTRA_MULTIPLE = "extra_multiple"
        private const val EXTRA_TARGET = "extra_target"

        fun launch(
            context: Context,
            destinationDir: String,
            destinationFileName: String?,
        ) {
            val intent =
                Intent(context, RequirementPickerLauncherActivity::class.java).apply {
                    putExtra(EXTRA_DESTINATION_DIR, destinationDir)
                    putExtra(EXTRA_DESTINATION_FILE_NAME, destinationFileName)
                    putExtra(EXTRA_IS_ARCHIVE, false)
                    if (context !is android.app.Activity) {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
            context.startActivity(intent)
        }

        fun launch(
            context: Context,
            action: RequirementAction,
        ) {
            val intent =
                Intent(context, RequirementPickerLauncherActivity::class.java).apply {
                    when (action) {
                        is RequirementAction.BackendImport -> {
                            putExtra(EXTRA_BACKEND, action.backendID.value)
                            putExtra(EXTRA_OPERATION, action.operation)
                            putExtra(EXTRA_MULTIPLE, action.allowsMultiple)
                            putExtra(EXTRA_TARGET, action.target)
                        }
                        is RequirementAction.FileImport -> {
                            putExtra(EXTRA_DESTINATION_DIR, action.destinationDir)
                            putExtra(EXTRA_DESTINATION_FILE_NAME, action.destinationFileName)
                            putExtra(EXTRA_IS_ARCHIVE, false)
                        }
                        is RequirementAction.ArchiveImport -> {
                            putExtra(EXTRA_DESTINATION_DIR, action.destinationDir)
                            putExtra(EXTRA_IS_ARCHIVE, true)
                            putExtra(EXTRA_FILTER_PATTERN, action.fileFilterPattern)
                        }
                        else -> {}
                    }
                    if (context !is android.app.Activity) {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
            context.startActivity(intent)
        }
    }
}
