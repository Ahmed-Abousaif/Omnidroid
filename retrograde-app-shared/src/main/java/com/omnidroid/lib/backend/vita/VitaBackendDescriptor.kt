package com.omnidroid.lib.backend.vita

import android.content.Context
import android.os.Build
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
            title = "PlayStation Vita System Files",
            items =
                listOf(
                    RequirementItem(
                        id = "vita_firmware",
                        title = "PS Vita System Firmware",
                        description = "Install the PS Vita firmware update (PSVUPDAT.PUP).",
                        isFulfilled = { firmwareInstalled(it) },
                        statusSummary = {
                            if (firmwareInstalled(it)) {
                                val version =
                                    it
                                        .getSharedPreferences(
                                            PREFERENCES,
                                            Context.MODE_PRIVATE,
                                        ).getString("firmware_version", null)
                                if (version.isNullOrBlank()) "Installed" else "Installed ($version)"
                            } else {
                                "Missing - select PSVUPDAT.PUP"
                            }
                        },
                        action = RequirementAction.BackendImport(BackendID.VITA, OPERATION_FIRMWARE, listOf("pup")),
                    ),
                    RequirementItem(
                        id = "vita_fonts",
                        title = "PS Vita Font Package",
                        description = "Recommended: install the font package (PSP2UPDAT.PUP) so games show their text.",
                        severity = RequirementSeverity.RECOMMENDED,
                        isFulfilled = { fontsInstalled(it) },
                        statusSummary = {
                            if (fontsInstalled(
                                    it,
                                )
                            ) {
                                "Installed"
                            } else {
                                "Not installed - select PSP2UPDAT.PUP"
                            }
                        },
                        action = RequirementAction.BackendImport(BackendID.VITA, OPERATION_FIRMWARE, listOf("pup")),
                    ),
                    RequirementItem(
                        id = "vita_package",
                        title = "Install Game, Update or DLC",
                        description =
                            "Install a .VPK, a .ZIP/.7Z dump or a .PKG package. " +
                                "PKG files need their license (work.bin or zRIF) installed first.",
                        severity = RequirementSeverity.OPTIONAL,
                        isFulfilled = { true },
                        statusSummary = { "Select a .VPK, .ZIP, .7Z or .PKG file" },
                        action =
                            RequirementAction.BackendImport(
                                BackendID.VITA,
                                OPERATION_CONTENT,
                                listOf("vpk", "zip", "7z", "rar", "pkg"),
                            ),
                    ),
                    RequirementItem(
                        id = "vita_license",
                        title = "Import Game License",
                        description = "Import a work.bin or .RIF license for a PKG game.",
                        severity = RequirementSeverity.OPTIONAL,
                        isFulfilled = { true },
                        statusSummary = { "Select work.bin or a .RIF file" },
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
