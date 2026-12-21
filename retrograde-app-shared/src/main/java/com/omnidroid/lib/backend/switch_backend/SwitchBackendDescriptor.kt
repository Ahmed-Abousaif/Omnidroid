package com.omnidroid.lib.backend.switch_backend

import android.content.Context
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

/**
 * Descriptor for the embedded Eden Nintendo Switch backend.
 * Base-APK safe: references only file paths and configuration identifiers.
 */
class SwitchBackendDescriptor : ConsoleBackendDescriptor {
    override val id: BackendID = BackendID.SWITCH
    override val displayName: String = "Eden"

    override val ownedCoreIDs: Set<CoreID> = setOf(CoreID.SWITCH)
    override val ownedSystemIDs: Set<SystemID> = setOf(SystemID.SWITCH)

    override fun capabilities(config: SystemCoreConfig): BackendCapabilities {
        return BackendCapabilities(
            supportsSaveStates = false,
            supportsDiscSwap = false,
            supportsFastForward = false,
            supportsRewind = false,
            supportsCustomTouchLayout = true,
            supportsShaders = false,
            supportsRumble = true,
        )
    }

    override fun requirementsFor(config: SystemCoreConfig): RequirementDescriptor {
        return RequirementDescriptor(
            title = R.string.requirement_switch_title,
            items = listOf(
                RequirementItem(
                    id = "prod_keys",
                    title = R.string.requirement_switch_keys_title,
                    description = R.string.requirement_switch_keys_description,
                    severity = RequirementSeverity.REQUIRED,
                    isFulfilled = SwitchKeys::isInstalled,
                    statusSummary = { context ->
                        when {
                            SwitchKeys.isInstalled(context) -> context.getString(R.string.requirement_installed)
                            SwitchKeys.file(context).exists() ->
                                context.getString(R.string.requirement_switch_keys_invalid)
                            else -> context.getString(R.string.requirement_switch_keys_missing)
                        }
                    },
                    action = RequirementAction.FileImport(
                        destinationDir = "switch/keys",
                        destinationFileName = "prod.keys",
                        acceptedExtensions = listOf("keys"),
                        fileTypeLabel = "Switch Keys (*.keys)",
                    ),
                ),
                RequirementItem(
                    id = "switch_firmware",
                    title = R.string.requirement_switch_firmware_title,
                    description = R.string.requirement_switch_firmware_description,
                    severity = RequirementSeverity.RECOMMENDED,
                    isFulfilled = { context ->
                        val fwDir = File(context.filesDir, "switch/nand/system/Contents/registered")
                        fwDir.exists() && (fwDir.listFiles { _, name -> name.endsWith(".nca", ignoreCase = true) }?.isNotEmpty() == true)
                    },
                    statusSummary = { context ->
                        val fwDir = File(context.filesDir, "switch/nand/system/Contents/registered")
                        val ncas = if (fwDir.exists()) fwDir.listFiles { _, name -> name.endsWith(".nca", ignoreCase = true) } else null
                        if (!ncas.isNullOrEmpty()) {
                            context.getString(R.string.requirement_switch_firmware_installed, ncas.size)
                        } else {
                            context.getString(R.string.requirement_switch_firmware_missing)
                        }
                    },
                    action = RequirementAction.ArchiveImport(
                        destinationDir = "switch/nand/system/Contents/registered",
                        acceptedExtensions = listOf("zip", "nca"),
                        fileTypeLabel = "Firmware Archive (*.zip, *.nca)",
                        fileFilterPattern = ".*\\.nca$",
                    ),
                ),
            ),
        )
    }

    override fun isAvailable(context: Context): Boolean = true
}
