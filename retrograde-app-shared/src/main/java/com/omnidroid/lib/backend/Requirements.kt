package com.omnidroid.lib.backend

import android.content.Context
import androidx.annotation.StringRes

enum class RequirementSeverity {
    REQUIRED,
    RECOMMENDED,
    OPTIONAL,
}

sealed class RequirementAction {
    data class BackendImport(
        val backendID: BackendID,
        val operation: String,
        val acceptedExtensions: List<String>,
        /** Lets the picker take several files at once. */
        val allowsMultiple: Boolean = false,
        /** What the file is for, when known: e.g. the ISO a disc key must be named after. */
        val target: String? = null,
    ) : RequirementAction()

    data class FileImport(
        val destinationDir: String,
        val destinationFileName: String? = null,
        val acceptedExtensions: List<String> = listOf("*"),
        val fileTypeLabel: String = "File",
    ) : RequirementAction()

    data class ArchiveImport(
        val destinationDir: String,
        val acceptedExtensions: List<String> = listOf("zip"),
        val fileTypeLabel: String = "Archive (*.zip)",
        val fileFilterPattern: String? = null,
    ) : RequirementAction()

    data class OpenUrl(
        val url: String,
    ) : RequirementAction()

    object Custom : RequirementAction()
}

data class RequirementItem(
    val id: String,
    @StringRes val title: Int,
    @StringRes val description: Int,
    val severity: RequirementSeverity = RequirementSeverity.REQUIRED,
    val isFulfilled: (Context) -> Boolean,
    val statusSummary: ((Context) -> String)? = null,
    val action: RequirementAction? = null,
)

data class RequirementDescriptor(
    @StringRes val title: Int,
    val items: List<RequirementItem>,
)
