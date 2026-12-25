package com.omnidroid.app.shared.game.backend

import java.io.ByteArrayOutputStream
import java.io.InputStream
import com.omnidroid.lib.backend.switch_backend.SwitchKeys
import com.omnidroid.R
import android.content.Context
import android.net.Uri
import com.omnidroid.app.shared.switch_emu.EdenBridge
import com.omnidroid.lib.backend.RequirementAction
import android.provider.OpenableColumns
import timber.log.Timber
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

object RequirementImporter {
    private fun displayName(
        context: Context,
        uri: Uri,
    ): String {
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0)?.takeIf(String::isNotEmpty)?.let { name -> return name }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }

    data class ImportResult(
        val success: Boolean,
        val message: String? = null,
    )

    suspend fun import(
        context: Context,
        uri: Uri,
        action: RequirementAction,
        onProgress: (String) -> Unit = {
        },
    ): ImportResult {
        return when (action) {
            is RequirementAction.BackendImport -> {
                if (action.backendID == com.omnidroid.lib.backend.BackendID.VITA) {
                    return importVita(context, uri, action, onProgress)
                }
                if (action.backendID !=
                    com.omnidroid.lib.backend.BackendID.PS3
                ) {
                    return ImportResult(false, context.getString(R.string.import_unsupported))
                }
                if (action.operation in com.omnidroid.app.shared.ps3.Armsx3Bridge.keyOperations) {
                    return importPs3Keys(context, listOf(uri), action)
                }
                try {
                    val entry =
                        dagger.hilt.android.EntryPointAccessors.fromApplication(
                            context,
                            Ps3InstallerDependencies::class.java,
                        )
                    onProgress(context.getString(R.string.import_preparing_engine, "PS3"))
                    entry.coreUpdater().downloadCores(context, listOf(com.omnidroid.lib.library.CoreID.ARMSX3))
                    val message =
                        com.omnidroid.app.shared.ps3.Armsx3Bridge.install(
                            context,
                            uri,
                            action.operation,
                            onProgress,
                        )
                    com.omnidroid.app.shared.library.LibraryIndexScheduler.scheduleLibrarySync(
                        context,
                        forceDeep = true,
                    )
                    ImportResult(true, message)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Timber.e(failure, "PS3 content installation failed")
                    ImportResult(false, failure.cause?.message ?: failure.message)
                }
            }
            is RequirementAction.FileImport -> importFile(context, uri, action)
            is RequirementAction.ArchiveImport -> importArchive(context, uri, action)
            else -> ImportResult(false, context.getString(R.string.import_unsupported))
        }
    }

    /**
     * Imports several picked files for one action. PS3 licenses and disc keys are checked together
     * so one summary covers them; anything else is imported one file after another.
     */
    suspend fun importAll(
        context: Context,
        uris: List<Uri>,
        action: RequirementAction,
        onProgress: (String) -> Unit = {},
    ): ImportResult {
        if (uris.isEmpty()) return ImportResult(false, null)
        if (action is RequirementAction.BackendImport &&
            action.backendID == com.omnidroid.lib.backend.BackendID.PS3 &&
            action.operation in com.omnidroid.app.shared.ps3.Armsx3Bridge.keyOperations
        ) {
            return importPs3Keys(context, uris, action)
        }
        if (uris.size == 1) return import(context, uris.single(), action, onProgress)
        val results = uris.map { import(context, it, action, onProgress) }
        return ImportResult(
            success = results.any { it.success },
            message =
                results
                    .mapNotNull { it.message }
                    .distinct()
                    .joinToString("\n")
                    .ifEmpty { null },
        )
    }

    private fun importPs3Keys(
        context: Context,
        uris: List<Uri>,
        action: RequirementAction.BackendImport,
    ): ImportResult =
        try {
            val result =
                com.omnidroid.app.shared.ps3.Ps3KeyImporter
                    .import(context, uris, action.operation, action.target)
            ImportResult(result.success, result.message)
        } catch (failure: Exception) {
            Timber.e(failure, "PS3 license or disc key import failed")
            ImportResult(false, failure.message)
        }

    private suspend fun importVita(
        context: Context,
        uri: Uri,
        action: RequirementAction.BackendImport,
        onProgress: (String) -> Unit,
    ): ImportResult =
        try {
            val entry =
                dagger.hilt.android.EntryPointAccessors.fromApplication(
                    context,
                    Ps3InstallerDependencies::class.java,
                )
            onProgress(context.getString(R.string.import_preparing_engine, "PS Vita"))
            entry.coreUpdater().downloadCores(context, listOf(com.omnidroid.lib.library.CoreID.VITA3K))
            val message =
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    com.omnidroid.app.shared.vita.Vita3kBridge.install(context, uri, action.operation, onProgress)
                }
            ImportResult(true, message)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Timber.e(failure, "PS Vita installation failed")
            ImportResult(false, failure.cause?.message ?: failure.message)
        }

    private fun importFile(
        context: Context,
        uri: Uri,
        action: RequirementAction.FileImport,
    ): ImportResult {
        return try {
            val filename = displayName(context, uri)
            val extension = filename.substringAfterLast('.', "").lowercase()

            // If the user picked a zip file for an action that expects firmware/contents, route to archive import
            if (extension == "zip" && action.destinationDir.contains("registered")) {
                return importArchive(
                    context,
                    uri,
                    RequirementAction.ArchiveImport(
                        destinationDir = action.destinationDir,
                        fileFilterPattern = ".*\\.nca$",
                    ),
                )
            }

            if (action.destinationFileName == "prod.keys") return importSwitchKeys(context, uri)

            context.contentResolver.openInputStream(uri)?.use { stream ->
                val destDir = File(context.filesDir, action.destinationDir).apply { mkdirs() }
                val destFile = File(destDir, action.destinationFileName ?: filename)
                FileOutputStream(destFile).use { out ->
                    stream.copyTo(out)
                }
                ImportResult(true, destFile.name)
            } ?: ImportResult(false, context.getString(R.string.import_cannot_open))
        } catch (e: Exception) {
            Timber.e(e, "Error importing requirement file")
            ImportResult(false, e.message)
        }
    }

    /** Keeps the installed keys when the chosen file turns out to be something else. */
    private fun importSwitchKeys(
        context: Context,
        uri: Uri,
    ): ImportResult {
        val bytes =
            context.contentResolver.openInputStream(uri)?.use { it.readAtMost(SwitchKeys.MAX_BYTES + 1) }
                ?: return ImportResult(false, context.getString(R.string.settings_switch_keys_import_failed))
        val check = if (bytes.size > SwitchKeys.MAX_BYTES) SwitchKeys.Check.NOT_KEYS else SwitchKeys.check(String(bytes))
        when (check) {
            SwitchKeys.Check.TITLE_KEYS ->
                return ImportResult(false, context.getString(R.string.settings_switch_keys_title_keys))
            SwitchKeys.Check.NOT_KEYS ->
                return ImportResult(false, context.getString(R.string.settings_switch_keys_invalid))
            SwitchKeys.Check.VALID -> Unit
        }
        val target = SwitchKeys.file(context)
        target.parentFile?.mkdirs()
        val partial = File(target.path + ".part")
        partial.writeBytes(bytes)
        if (!partial.renameTo(target)) {
            partial.delete()
            return ImportResult(false, context.getString(R.string.settings_switch_keys_import_failed))
        }
        EdenBridge.reloadKeys()
        return ImportResult(true, context.getString(R.string.settings_switch_keys_import_success))
    }

    private fun InputStream.readAtMost(limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (output.size() < limit) {
            val read = read(buffer, 0, minOf(buffer.size, limit - output.size()))
            if (read < 0) break
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun importArchive(
        context: Context,
        uri: Uri,
        action: RequirementAction.ArchiveImport,
    ): ImportResult {
        return try {
            val filename = displayName(context, uri)
            val extension = filename.substringAfterLast('.', "").lowercase()

            // If the user selected a single .nca file directly instead of a zip
            if (extension == "nca") {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val destDir = File(context.filesDir, action.destinationDir).apply { mkdirs() }
                    val destFile = File(destDir, filename)
                    FileOutputStream(destFile).use { out ->
                        stream.copyTo(out)
                    }
                    if (action.destinationDir.contains("switch")) {
                        EdenBridge.reloadSystem()
                    }
                    return ImportResult(true, context.getString(R.string.import_file_count, 1))
                }
            }

            // Standard archive (zip) extraction
            context.contentResolver.openInputStream(uri)?.use { stream ->
                if (action.destinationDir.contains("switch") || action.destinationDir.contains("registered")) {
                    val (success, ver) = EdenBridge.importFirmware(context, stream)
                    return ImportResult(success, ver)
                }

                val tempDir = File(context.cacheDir, "import_archive_" + System.currentTimeMillis()).apply { mkdirs() }
                var fileCount = 0
                val pattern = action.fileFilterPattern?.let { Regex(it, RegexOption.IGNORE_CASE) }

                ZipInputStream(BufferedInputStream(stream)).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory) {
                            val entryName = File(entry.name).name
                            if (pattern == null || entryName.matches(pattern)) {
                                val outFile = File(tempDir, entryName)
                                FileOutputStream(outFile).use { fos ->
                                    zis.copyTo(fos)
                                }
                                fileCount++
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }

                if (fileCount == 0) {
                    tempDir.deleteRecursively()
                    return ImportResult(false, context.getString(R.string.import_no_matching_files))
                }

                val targetDir = File(context.filesDir, action.destinationDir).apply { mkdirs() }
                tempDir.copyRecursively(targetDir, overwrite = true)
                tempDir.deleteRecursively()
                ImportResult(true, context.getString(R.string.import_file_count, fileCount))
            } ?: ImportResult(false, context.getString(R.string.import_cannot_open))
        } catch (e: Exception) {
            Timber.e(e, "Error importing requirement archive")
            ImportResult(false, e.message)
        }
    }
}

@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
interface Ps3InstallerDependencies {
    fun coreUpdater(): com.omnidroid.lib.core.CoreUpdater
}
