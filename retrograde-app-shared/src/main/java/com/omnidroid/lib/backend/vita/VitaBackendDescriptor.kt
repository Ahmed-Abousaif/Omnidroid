package com.omnidroid.lib.backend.vita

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

/** Vita3K-Plus engine-only backend. Base-APK safe: no native code or split classes. */
class VitaBackendDescriptor : ConsoleBackendDescriptor {
    override val id = BackendID.VITA
    override val displayName = "Vita3K"
    override val ownedCoreIDs = setOf(CoreID.VITA3K)
    override val ownedSystemIDs = setOf(SystemID.PSVITA)

    override fun capabilities(config: SystemCoreConfig) =
        BackendCapabilities(
            supportsSaveStates = false,
            supportsDiscSwap = false,
            supportsFastForward = false,
            supportsRewind = false,
            supportsCustomTouchLayout = true,
            supportsShaders = false,
            supportsRumble = false,
        )

    override fun isAvailable(context: Context) = "arm64-v8a" in Build.SUPPORTED_ABIS

    override fun requirementsFor(config: SystemCoreConfig) =
        RequirementDescriptor(
            title = R.string.requirement_vita_title,
            items =
                listOf(
                    RequirementItem(
                        id = "vita_firmware",
                        title = R.string.requirement_vita_firmware_title,
                        description = R.string.requirement_vita_firmware_description,
                        isFulfilled = { firmwareInstalled(it) },
                        statusSummary = {
                            if (firmwareInstalled(it)) {
                                val version =
                                    it
                                        .getSharedPreferences(
                                            PREFERENCES,
                                            Context.MODE_PRIVATE,
                                        ).getString("firmware_version", null)
                                if (version.isNullOrBlank()) {
                                    it.getString(R.string.requirement_installed)
                                } else {
                                    it.getString(R.string.requirement_installed_version, version)
                                }
                            } else {
                                it.getString(R.string.requirement_vita_firmware_missing)
                            }
                        },
                        action = RequirementAction.BackendImport(BackendID.VITA, OPERATION_FIRMWARE, listOf("pup")),
                    ),
                    RequirementItem(
                        id = "vita_fonts",
                        title = R.string.requirement_vita_fonts_title,
                        description = R.string.requirement_vita_fonts_description,
                        severity = RequirementSeverity.RECOMMENDED,
                        isFulfilled = { fontsInstalled(it) },
                        statusSummary = {
                            if (fontsInstalled(it)) {
                                it.getString(R.string.requirement_installed)
                            } else {
                                it.getString(R.string.requirement_vita_fonts_missing)
                            }
                        },
                        action = RequirementAction.BackendImport(BackendID.VITA, OPERATION_FIRMWARE, listOf("pup")),
                    ),
                    RequirementItem(
                        id = "vita_package",
                        title = R.string.requirement_install_content_title,
                        description = R.string.requirement_vita_package_description,
                        severity = RequirementSeverity.OPTIONAL,
                        isFulfilled = { true },
                        statusSummary = { it.getString(R.string.requirement_vita_package_status) },
                        action =
                            RequirementAction.BackendImport(
                                BackendID.VITA,
                                OPERATION_CONTENT,
                                listOf("vpk", "zip", "7z", "rar", "pkg"),
                            ),
                    ),
                    RequirementItem(
                        id = "vita_license",
                        title = R.string.requirement_vita_license_title,
                        description = R.string.requirement_vita_license_description,
                        severity = RequirementSeverity.OPTIONAL,
                        isFulfilled = { true },
                        statusSummary = { it.getString(R.string.requirement_vita_license_status) },
                        action =
                            RequirementAction.BackendImport(
                                BackendID.VITA,
                                OPERATION_LICENSE,
                                listOf("bin", "rif"),
                            ),
                    ),
                ),
        )

    companion object {
        const val PREFERENCES = "psvita"
        const val OPERATION_FIRMWARE = "firmware"
        const val OPERATION_CONTENT = "content"
        const val OPERATION_LICENSE = "license"

        fun baseDir(context: Context) = File(context.filesDir, "vita")

        /** Vita3K's virtual filesystem root (ux0/, vs0/, sa0/ ...). */
        fun vitaFs(context: Context) = File(baseDir(context), "vita")

        /** Matches Vita3K's own check: the firmware partition has content. */
        private fun hasContent(directory: File) = directory.list()?.isNotEmpty() == true

        fun firmwareInstalled(context: Context) = hasContent(File(vitaFs(context), "vs0"))

        fun fontsInstalled(context: Context) = hasContent(File(vitaFs(context), "sa0"))

        fun saveDataDir(context: Context) = File(vitaFs(context), "ux0/user/00/savedata")
    }
}
