package com.omnidroid.app.shared.ps3

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.omnidroid.R
import com.omnidroid.lib.backend.ps3.Ps3BackendDescriptor
import com.omnidroid.lib.backend.ps3.Ps3Files
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Copies PS3 licenses (.rap) and disc keys (.dkey/.key) where the engine looks for them. Accepts
 * several files and ZIPs of them. Needs no emulator engine: it only checks and copies small files.
 */
object Ps3KeyImporter {
    /** Bounds a ZIP so a wrong pick can't fill the disk. */
    private const val MAX_ZIP_ENTRIES = 10_000

    data class Result(
        val success: Boolean,
        val message: String,
    )

    /**
     * @param operation [Ps3BackendDescriptor.OPERATION_LICENSE], [Ps3BackendDescriptor.OPERATION_DISC_KEY]
     *   or the older [Ps3BackendDescriptor.OPERATION_KEY], which takes both.
     * @param target the content ID or ISO name a game asked for; the single file picked is saved for it.
     */
    fun import(
        context: Context,
        uris: List<Uri>,
        operation: String,
        target: String? = null,
    ): Result =
        Armsx3Bridge.withDataAccess(context) {
            val summary = Summary(context)
            for (uri in uris) {
                val name = displayName(context, uri)
                val input = context.contentResolver.openInputStream(uri)
                if (input == null) {
                    summary.fail(context.getString(R.string.import_cannot_open))
                    continue
                }
                input.use {
                    if (name.endsWith(".zip", ignoreCase = true)) {
                        importZip(context, it, operation, summary)
                    } else {
                        importOne(context, name, it, operation, target, summary)
                    }
                }
            }
            summary.result()
        }

    private fun importZip(
        context: Context,
        input: InputStream,
        operation: String,
        summary: Summary,
    ) {
        val before = summary.handled()
        ZipInputStream(input.buffered()).use { zip ->
            var entries = 0
            var entry = zip.nextEntry
            while (entry != null && entries++ < MAX_ZIP_ENTRIES) {
                if (!entry.isDirectory) {
                    val name = entry.name.substringAfterLast('/').substringAfterLast('\\')
                    // Files that aren't keys (a readme, a cover) are ignored, not counted as errors.
                    if (accepts(operation, Ps3Files.kindOf(name))) {
                        importOne(context, name, zip, operation, null, summary)
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        if (summary.handled() == before) summary.fail(context.getString(R.string.import_no_matching_files))
    }

    private fun importOne(
        context: Context,
        name: String,
        input: InputStream,
        operation: String,
        target: String?,
        summary: Summary,
    ) {
        val kind = Ps3Files.kindOf(name)
        if (kind == null || !accepts(operation, kind)) {
            summary.skip(context.getString(R.string.ps3_error_not_key_file, name))
            return
        }
        val bytes = input.readAtMost(Ps3Files.MAX_KEY_FILE_SIZE + 1)
        val check =
            when (kind) {
                Ps3Files.Kind.LICENSE ->
                    if (target != null && bytes.size == Ps3Files.RAP_SIZE) {
                        // A game asked for this license: save it under the content ID it needs.
                        Ps3Files.Check.Valid("$target.${Ps3Files.RAP_EXTENSION}")
                    } else {
                        Ps3Files.checkLicense(name, bytes)
                    }
                Ps3Files.Kind.DISC_KEY -> Ps3Files.checkDiscKey(name, bytes, target)
            }
        when (check) {
            is Ps3Files.Check.Invalid ->
                summary.skip(
                    when (check.reason) {
                        Ps3Files.Reason.RAP_SIZE -> context.getString(R.string.ps3_error_rap_size_named, name)
                        Ps3Files.Reason.DISC_KEY_FORMAT -> context.getString(R.string.ps3_error_disc_key_format, name)
                        Ps3Files.Reason.UNSUPPORTED_FILE -> context.getString(R.string.ps3_error_not_key_file, name)
                    },
                )
            is Ps3Files.Check.Valid -> {
                val folder =
                    if (kind == Ps3Files.Kind.LICENSE) {
                        Ps3Files.licenseDir(context.filesDir)
                    } else {
                        Ps3Files.discKeyDir(context.filesDir)
                    }
                val destination = File(folder.apply { mkdirs() }, File(check.fileName).name)
                if (kind == Ps3Files.Kind.DISC_KEY) {
                    // Only one key per ISO name: a new .key replaces an old .dkey and vice versa.
                    Ps3Files.DISC_KEY_EXTENSIONS.forEach {
                        File(folder, destination.nameWithoutExtension + "." + it).delete()
                    }
                }
                val partial = File(folder, destination.name + ".part")
                partial.writeBytes(bytes)
                if (!partial.renameTo(destination)) {
                    partial.delete()
                    summary.fail(context.getString(R.string.import_failed))
                    return
                }
                if (check.warning == Ps3Files.Warning.RAP_NAME_NOT_CONTENT_ID) {
                    summary.warn(context.getString(R.string.ps3_warning_rap_name, destination.name))
                }
                if (kind == Ps3Files.Kind.DISC_KEY) {
                    summary.discKey(destination.name)
                } else {
                    summary.license()
                }
            }
        }
    }

    private fun accepts(
        operation: String,
        kind: Ps3Files.Kind?,
    ) = when (operation) {
        Ps3BackendDescriptor.OPERATION_LICENSE -> kind == Ps3Files.Kind.LICENSE
        Ps3BackendDescriptor.OPERATION_DISC_KEY -> kind == Ps3Files.Kind.DISC_KEY
        Ps3BackendDescriptor.OPERATION_KEY -> kind != null
        else -> false
    }

    private class Summary(
        private val context: Context,
    ) {
        private var licenses = 0
        private val discKeys = mutableListOf<String>()
        private var skipped = 0
        private val notes = mutableListOf<String>()

        fun license() {
            licenses++
        }

        fun discKey(name: String) {
            discKeys += name
        }

        fun warn(note: String) {
            notes += note
        }

        fun skip(note: String) {
            skipped++
            notes += note
        }

        fun fail(note: String) = skip(note)

        fun handled() = licenses + discKeys.size + skipped

        fun result(): Result {
            val lines = mutableListOf<String>()
            if (licenses > 0) lines += context.getString(R.string.ps3_licenses_imported_count, licenses)
            when (discKeys.size) {
                0 -> Unit
                // One key: say the name it was saved under, since the ISO must match it.
                1 -> lines += context.getString(R.string.ps3_disc_key_saved_as, discKeys.single())
                else -> lines += context.getString(R.string.ps3_disc_keys_imported_count, discKeys.size)
            }
            if (skipped > 0 && (licenses > 0 || discKeys.isNotEmpty())) {
                lines += context.getString(R.string.ps3_files_skipped_count, skipped)
            }
            // Keep the toast readable: the first few reasons are enough to act on.
            lines += notes.take(3)
            val imported = licenses + discKeys.size
            return Result(
                success = imported > 0,
                message = lines.joinToString("\n").ifEmpty { context.getString(R.string.import_failed) },
            )
        }
    }

    private fun displayName(
        context: Context,
        uri: Uri,
    ): String =
        runCatching {
            context.contentResolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()

    private fun InputStream.readAtMost(limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(1024)
        while (output.size() < limit) {
            val read = read(buffer, 0, minOf(buffer.size, limit - output.size()))
            if (read < 0) break
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }
}
