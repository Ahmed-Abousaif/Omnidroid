package com.omnidroid.lib.storage.local

import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import java.io.File

/**
 * Finds the real path behind a file picked through Android's folder picker. Where Android lets the app
 * read that path (Android 10 and older with storage access, or the app's own folders), the emulator can
 * open the game in place. Elsewhere the read check fails and the game is copied.
 */
internal object DirectGameFiles {
    private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
    private const val PRIMARY_VOLUME = "primary"

    fun find(
        uri: Uri,
        expectedSize: Long,
    ): File? {
        if (uri.authority != EXTERNAL_STORAGE_AUTHORITY) return null
        val documentId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull() ?: return null

        @Suppress("DEPRECATION")
        val file = pathFor(documentId, Environment.getExternalStorageDirectory()) ?: return null
        return file.takeIf { isReadable(it, expectedSize) }
    }

    fun pathFor(
        documentId: String,
        primaryRoot: File,
    ): File? {
        val volume = documentId.substringBefore(':', "")
        val path = documentId.substringAfter(':', "")
        if (volume.isEmpty() || path.isEmpty() || '/' in volume || path.split('/').any { it == ".." }) return null
        val root = if (volume == PRIMARY_VOLUME) primaryRoot else File("/storage", volume)
        return File(root, path)
    }

    private fun isReadable(
        file: File,
        expectedSize: Long,
    ): Boolean =
        runCatching {
            // Opening is the only reliable check: scoped storage can list a file it will not open.
            file.isFile && file.length() == expectedSize && file.inputStream().use { it.read() >= 0 }
        }.getOrDefault(false)
}
