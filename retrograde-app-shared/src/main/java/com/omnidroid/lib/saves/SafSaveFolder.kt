package com.omnidroid.lib.saves

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.webkit.MimeTypeMap
import java.io.IOException
import java.util.Locale

internal class SafSaveFolder(
    private val resolver: ContentResolver,
    private val treeUri: Uri,
) {
    private val rootId = DocumentsContract.getTreeDocumentId(treeUri)

    private data class Entry(
        val id: String,
        val name: String,
        val isDirectory: Boolean,
        val size: Long?,
        val modified: Long,
    )

    private fun uri(id: String): Uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)

    // Query a directory's names and metadata together. DocumentFile.findFile queries each child separately.
    private fun children(id: String): List<Entry> {
        val parent = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, id)
        val cursor =
            resolver.query(parent, PROJECTION, null, null, null)
                ?: throw IOException("Cannot list documents in $parent")
        return cursor.use {
            buildList {
                while (cursor.moveToNext()) {
                    val childId = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    if (name == "." || name == ".." || '/' in name) continue
                    add(
                        Entry(
                            childId,
                            name,
                            cursor.getString(2) == Document.MIME_TYPE_DIR,
                            if (cursor.isNull(3)) null else cursor.getLong(3),
                            if (cursor.isNull(4)) 0L else cursor.getLong(4),
                        ),
                    )
                }
            }
        }
    }

    private fun directoryId(
        path: String,
        create: Boolean = false,
    ): String? {
        var id = rootId
        for (name in path.split('/').filter { it.isNotEmpty() }) {
            val entry = children(id).firstOrNull { it.name == name }
            id =
                when {
                    entry != null -> entry.takeIf { it.isDirectory }?.id ?: return null
                    !create -> return null
                    else -> {
                        val directory = createDocument(id, name, Document.MIME_TYPE_DIR) ?: return null
                        DocumentsContract.getDocumentId(directory)
                    }
                }
        }
        return id
    }

    private fun createDocument(
        parentId: String,
        name: String,
        mime: String,
    ): Uri? {
        val document = DocumentsContract.createDocument(resolver, uri(parentId), mime, name) ?: return null
        val actualName =
            resolver.query(document, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        if (actualName == name || (mime != Document.MIME_TYPE_DIR && actualName?.let(::legacyName) == name)) {
            return document
        }
        DocumentsContract.deleteDocument(resolver, document)
        return null
    }

    private fun files(id: String): Map<String, Entry> = files(children(id))

    private fun files(entries: List<Entry>): Map<String, Entry> {
        val files = entries.filterNot { it.isDirectory }
        return buildMap {
            // Older versions asked the provider for a binary document even when writing a JPEG.
            // Prefer the exact name if both it and an older .bin copy are present.
            for (file in files) {
                if (legacyName(file.name) == null) put(file.name, file)
            }
            for (file in files) {
                val name = legacyName(file.name) ?: continue
                if (!containsKey(name)) put(name, file)
            }
        }
    }

    private fun legacyName(name: String): String? =
        name.removeSuffix(".bin").takeIf { it != name && SAVE_NAME.containsMatchIn(it) }

    private fun find(path: String): Entry? =
        directoryId(path.substringBeforeLast('/', ""))?.let { files(it)[path.substringAfterLast('/')] }

    fun read(path: String): ByteArray? =
        find(path)?.let {
            val document = uri(it.id)
            val stream = resolver.openInputStream(document) ?: throw IOException("Cannot open $document")
            stream.use { it.readBytes() }
        }

    fun write(
        path: String,
        data: ByteArray,
    ): Boolean {
        val parentId = directoryId(path.substringBeforeLast('/', ""), create = true) ?: return false
        val name = path.substringAfterLast('/')
        val existing = files(parentId)[name]
        val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val mime =
            if (extension == "jpg") {
                "image/jpeg"
            } else {
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream"
            }
        val document = existing?.let { uri(it.id) } ?: createDocument(parentId, name, mime) ?: return false
        try {
            val stream = resolver.openOutputStream(document, "wt") ?: throw IOException("Cannot open $document")
            stream.use { it.write(data) }
        } catch (e: Exception) {
            if (existing == null) runCatching { DocumentsContract.deleteDocument(resolver, document) }
            throw e
        }
        return true
    }

    private fun info(entry: Entry): SaveInfo {
        val exists =
            (entry.size ?: 0L) > 0L ||
                resolver.openInputStream(uri(entry.id))?.use { it.read() != -1 } == true
        return SaveInfo(exists, if (exists) entry.modified else 0L)
    }

    fun info(path: String): SaveInfo? = find(path)?.let(::info)

    fun delete(path: String): Boolean =
        find(path)?.let { DocumentsContract.deleteDocument(resolver, uri(it.id)) } ?: false

    fun rename(
        oldPath: String,
        newPath: String,
    ): Boolean {
        val entry = find(oldPath) ?: return false
        return DocumentsContract.renameDocument(resolver, uri(entry.id), newPath.substringAfterLast('/')) != null
    }

    fun list(path: String?): Set<String> = directoryId(path.orEmpty())?.let { files(it).keys }.orEmpty()

    fun listInfo(
        path: String?,
        matches: (String) -> Boolean,
    ): Map<String, SaveInfo> =
        directoryId(path.orEmpty())
            ?.let { id ->
                files(id).filterKeys(matches).mapValues { (_, entry) ->
                    runCatching { info(entry) }.getOrDefault(SaveInfo(false, 0L))
                }
            }.orEmpty()

    fun listAll(path: String = ""): List<String> =
        buildList {
            val directory = directoryId(path) ?: return@buildList
            val visited = mutableSetOf<String>()

            fun visit(
                id: String,
                prefix: String,
            ) {
                if (!visited.add(id)) return
                val entries = children(id)
                files(entries).keys.forEach { add(prefix + it) }
                entries.filter { it.isDirectory }.forEach { visit(it.id, "$prefix${it.name}/") }
            }
            visit(directory, if (path.isEmpty()) "" else "$path/")
        }

    companion object {
        private val SAVE_NAME = Regex("""\.(srm|sav|state(\.metadata)?|slot[0-9]+(\.metadata|\.jpg)?)$""")
        private val PROJECTION =
            arrayOf(
                Document.COLUMN_DOCUMENT_ID,
                Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_MIME_TYPE,
                Document.COLUMN_SIZE,
                Document.COLUMN_LAST_MODIFIED,
            )
    }
}
