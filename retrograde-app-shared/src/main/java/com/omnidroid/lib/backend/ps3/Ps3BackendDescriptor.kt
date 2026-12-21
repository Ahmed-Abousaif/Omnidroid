package com.omnidroid.lib.backend.ps3

import android.content.Context
import android.os.Build
import com.omnidroid.lib.R
import com.omnidroid.lib.backend.BackendCapabilities
import com.omnidroid.lib.backend.BackendID
import com.omnidroid.lib.backend.ConsoleBackendDescriptor
import com.omnidroid.lib.backend.RequirementAction
import com.omnidroid.lib.backend.RequirementDescriptor
import com.omnidroid.lib.backend.RequirementItem
import com.omnidroid.lib.backend.RequirementSeverity
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.SystemCoreConfig
import com.omnidroid.lib.library.SystemID
import java.io.File

class Ps3BackendDescriptor : ConsoleBackendDescriptor {
    override val id = BackendID.PS3
    override val displayName = "ARMSX3"
    override val ownedCoreIDs = setOf(CoreID.ARMSX3)
    override val ownedSystemIDs = setOf(SystemID.PS3)

    override fun capabilities(config: SystemCoreConfig) =
        BackendCapabilities(
            supportsSaveStates = true,
            supportsDiscSwap = false,
            supportsFastForward = false,
            supportsRewind = false,
            supportsCustomTouchLayout = true,
            supportsShaders = false,
            supportsRumble = true,
        )

    override fun isAvailable(context: Context) =
        Build.VERSION.SDK_INT >= 33 &&
            "arm64-v8a" in Build.SUPPORTED_ABIS

    override fun requirementsFor(config: SystemCoreConfig) =
        RequirementDescriptor(
            title = R.string.requirement_ps3_title,
            items =
                listOf(
                    RequirementItem(
                        id = "ps3_firmware",
                        title = R.string.requirement_ps3_firmware_title,
                        description = R.string.requirement_ps3_firmware_description,
                        isFulfilled = { firmwareInstalled(it) },
                        statusSummary = { context ->
                            if (firmwareInstalled(context)) {
                                val version = firmwareVersion(context)
                                if (version.isNullOrBlank()) {
                                    context.getString(R.string.requirement_installed)
                                } else {
                                    context.getString(R.string.requirement_installed_version, version)
                                }
                            } else {
                                context.getString(R.string.requirement_ps3_firmware_missing)
                            }
                        },
                        action = RequirementAction.BackendImport(BackendID.PS3, OPERATION_FIRMWARE, listOf("pup")),
                    ),
                    // The optional items say what has been added and never pretend to be done.
                    RequirementItem(
                        id = "ps3_package",
                        title = R.string.requirement_ps3_package_title,
                        description = R.string.requirement_ps3_package_description,
                        severity = RequirementSeverity.OPTIONAL,
                        isFulfilled = { installedTitleCount(it) > 0 },
                        statusSummary = {
                            countSummary(it, installedTitleCount(it), R.string.requirement_ps3_installed_count)
                        },
                        action =
                            RequirementAction.BackendImport(
                                BackendID.PS3,
                                OPERATION_PACKAGE,
                                listOf("pkg"),
                                allowsMultiple = true,
                            ),
                    ),
                    RequirementItem(
                        id = "ps3_license",
                        title = R.string.requirement_ps3_rap_title,
                        description = R.string.requirement_ps3_rap_description,
                        severity = RequirementSeverity.OPTIONAL,
                        isFulfilled = { Ps3Files.licenses(it.filesDir).isNotEmpty() },
                        statusSummary = {
                            countSummary(
                                it,
                                Ps3Files.licenses(it.filesDir).size,
                                R.string.requirement_ps3_imported_count,
                            )
                        },
                        action = licenseAction(),
                    ),
                    RequirementItem(
                        id = "ps3_disc_key",
                        title = R.string.requirement_ps3_disc_key_title,
                        description = R.string.requirement_ps3_disc_key_description,
                        severity = RequirementSeverity.OPTIONAL,
                        isFulfilled = { Ps3Files.discKeys(it.filesDir).isNotEmpty() },
                        statusSummary = {
                            countSummary(
                                it,
                                Ps3Files.discKeys(it.filesDir).size,
                                R.string.requirement_ps3_imported_count,
                            )
                        },
                        action = discKeyAction(),
                    ),
                ),
        )

    companion object {
        const val OPERATION_FIRMWARE = "firmware"
        const val OPERATION_PACKAGE = "package"
        const val OPERATION_LICENSE = "license"
        const val OPERATION_DISC_KEY = "disckey"

        /** Accepted for older picker intents that mixed licenses and disc keys. */
        const val OPERATION_KEY = "key"

        /** [contentId], when known, is the license a game asked for. */
        fun licenseAction(contentId: String? = null) =
            RequirementAction.BackendImport(
                BackendID.PS3,
                OPERATION_LICENSE,
                listOf("rap", "zip"),
                allowsMultiple = contentId == null,
                target = contentId,
            )

        /** [isoBaseName], when known, is the name the key is saved under so the engine finds it. */
        fun discKeyAction(isoBaseName: String? = null) =
            RequirementAction.BackendImport(
                BackendID.PS3,
                OPERATION_DISC_KEY,
                listOf("dkey", "key", "zip"),
                allowsMultiple = isoBaseName == null,
                target = isoBaseName,
            )

        fun firmwareInstalled(context: Context) = Ps3Files.firmwareInstalled(context.filesDir)

        private fun firmwareVersion(context: Context): String? =
            context
                .getSharedPreferences("ps3", Context.MODE_PRIVATE)
                .getString("firmware_version", null)
                ?.takeIf { it.isNotBlank() }
                ?: Ps3Files.firmwareVersion(context.filesDir)

        private fun installedTitleCount(context: Context) =
            Ps3Files
                .installedGamesDir(context.filesDir)
                .listFiles()
                .orEmpty()
                .count { File(it, "PARAM.SFO").isFile }

        private fun countSummary(
            context: Context,
            count: Int,
            countText: Int,
        ) = if (count == 0) {
            context.getString(R.string.requirement_ps3_not_needed)
        } else {
            context.getString(countText, count)
        }
    }
}
