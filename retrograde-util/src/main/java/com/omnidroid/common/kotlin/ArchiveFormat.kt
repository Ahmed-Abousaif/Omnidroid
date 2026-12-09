package com.omnidroid.common.kotlin

import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.util.Locale

/**
 * Archive containers a game file can arrive in.
 *
 * ZIP is read with java.util.zip streams; every other format is decoded by a native backend
 * ([isNative]), looked up in retrograde-app-shared's ArchiveBackends.
 */
enum class ArchiveFormat(
    val extension: String,
    val mimeTypes: Set<String>,
    val isNative: Boolean,
) {
    ZIP(
        extension = "zip",
        mimeTypes = setOf("application/zip", "application/x-zip", "application/x-zip-compressed"),
        isNative = false,
    ),
    SEVEN_ZIP(
        extension = "7z",
        mimeTypes = setOf("application/x-7z-compressed", "application/7z"),
        isNative = true,
    ),
    RAR(
        extension = "rar",
        mimeTypes = setOf("application/vnd.rar", "application/x-rar-compressed", "application/x-rar"),
        isNative = true,
    ),
    ;

    companion object {
        val extensions: Set<String> = entries.map { it.extension }.toSet()

        val nativeExtensions: Set<String> = entries.filter { it.isNative }.map { it.extension }.toSet()

        fun fromExtension(extension: String?): ArchiveFormat? {
            val ext = extension?.lowercase(Locale.US) ?: return null
            return entries.firstOrNull { it.extension == ext }
        }

        fun fromFileName(name: String?): ArchiveFormat? = name?.let { fromExtension(it.substringAfterLast('.', "")) }

        fun fromMimeType(mimeType: String?): ArchiveFormat? {
            val type = mimeType?.lowercase(Locale.US) ?: return null
            return entries.firstOrNull { type in it.mimeTypes }
        }
    }
}

fun File.archiveFormat(): ArchiveFormat? = ArchiveFormat.fromExtension(extension)

/**
 * A document matches a format when its MIME type, display name or URI path says so. Native
 * formats are checked before ZIP, so a .7z served as application/zip is still read as 7z.
 */
fun DocumentFile.archiveFormat(): ArchiveFormat? {
    val mime = type?.lowercase(Locale.US)
    val name = name
    val path = uri.path
    return ArchiveFormat.entries.sortedByDescending { it.isNative }.firstOrNull { format ->
        val suffix = ".${format.extension}"
        mime in format.mimeTypes ||
            name?.endsWith(suffix, ignoreCase = true) == true ||
            path?.endsWith(suffix, ignoreCase = true) == true
    }
}
