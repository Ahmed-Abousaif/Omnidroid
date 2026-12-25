package com.omnidroid.lib.library.delete

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.omnidroid.common.files.readLines
import com.omnidroid.lib.launch.FileUriNormalizer
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/** The few things deleting a game needs from storage, so tests never touch real files. */
interface DeviceFiles {
    data class Info(
        val name: String,
        val size: Long,
        val isDirectory: Boolean,
        val canDelete: Boolean,
    )

    /** Null when the file is gone. Throws [IOException] when storage can't tell. */
    fun find(uri: String): Info?

    /** Throws [IOException] when the file can't be read. */
    fun readLines(uri: String): List<String>

    /** The address of [name] in the same folder as [uri], whether or not it exists. */
    fun sibling(
        uri: String,
        name: String,
    ): String?

    /** Deletes one file, never a folder. */
    fun delete(uri: String): Boolean
}

class AndroidDeviceFiles(
    private val context: Context,
) : DeviceFiles {
    private val resolver get() = context.contentResolver

    override fun find(uri: String): DeviceFiles.Info? {
        val file = localFile(uri)
        if (file != null) {
            if (!file.exists()) return null
            return DeviceFiles.Info(file.name, file.length(), file.isDirectory, file.parentFile?.canWrite() == true)
        }
        return try {
            findDocument(Uri.parse(uri))
        } catch (e: FileNotFoundException) {
            null
        } catch (e: Exception) {
            if (isMissingFile(e)) return null
            throw IOException("Unable to look up a game file", e)
        }
    }

    private fun findDocument(uri: Uri): DeviceFiles.Info? {
        val columns =
            arrayOf(
                Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_SIZE,
                Document.COLUMN_MIME_TYPE,
                Document.COLUMN_FLAGS,
            )
        return resolver.query(uri, columns, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return null
            val deletable = cursor.getInt(3) and Document.FLAG_SUPPORTS_DELETE != 0
            DeviceFiles.Info(
                name = cursor.getString(0).orEmpty(),
                size = if (cursor.isNull(1)) 0L else cursor.getLong(1),
                isDirectory = cursor.getString(2) == Document.MIME_TYPE_DIR,
                canDelete = deletable && canWrite(uri),
            )
        }
    }

    private fun canWrite(uri: Uri): Boolean {
        val tree = treeId(uri)
        val isKept =
            resolver.persistedUriPermissions.any { granted ->
                granted.isWritePermission &&
                    granted.uri.authority == uri.authority &&
                    (granted.uri == uri || (tree != null && treeId(granted.uri) == tree))
            }
        return isKept ||
            context.checkCallingOrSelfUriPermission(uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun treeId(uri: Uri): String? = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()

    override fun readLines(uri: String): List<String> =
        try {
            val input = localFile(uri)?.inputStream() ?: resolver.openInputStream(Uri.parse(uri))
            (input ?: throw IOException("Unable to open a game file")).use { it.readLines() }
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException("Unable to read a game file", e)
        }

    override fun sibling(
        uri: String,
        name: String,
    ): String? {
        if ('/' in name || '\\' in name) return null
        if (uri.startsWith("/")) return uri.substringBeforeLast('/') + "/" + name
        val parsed = Uri.parse(uri)
        if (parsed.scheme == "file") {
            val parent = parsed.path?.substringBeforeLast('/') ?: return null
            return parsed
                .buildUpon()
                .path("$parent/$name")
                .build()
                .toString()
        }
        val document = FileUriNormalizer.getDocumentId(uri) ?: return null
        val folder = document.substringBeforeLast('/', "").ifEmpty { return null }
        val tree =
            runCatching {
                DocumentsContract.buildTreeDocumentUri(parsed.authority, DocumentsContract.getTreeDocumentId(parsed))
            }.getOrNull() ?: return null
        return DocumentsContract.buildDocumentUriUsingTree(tree, "$folder/$name").toString()
    }

    override fun delete(uri: String): Boolean {
        // Deleting a folder through the storage framework takes everything in it.
        if (find(uri)?.isDirectory != false) return false
        val file = localFile(uri)
        return if (file != null) {
            file.delete()
        } else {
            DocumentsContract.deleteDocument(resolver, Uri.parse(uri))
        }
    }

    private fun localFile(uri: String): File? {
        if (uri.startsWith("/")) return File(uri)
        val parsed = Uri.parse(uri)
        return if (parsed.scheme == "file") parsed.path?.let(::File) else null
    }

    internal companion object {
        /**
         * Inside a chosen folder, Android's storage provider first checks that the file belongs to the
         * folder. For a file that is gone, that check fails with the real reason only in its message.
         */
        fun isMissingFile(error: Exception): Boolean =
            error is IllegalArgumentException &&
                error.message.orEmpty().contains("FileNotFoundException: Missing file for ")
    }
}
