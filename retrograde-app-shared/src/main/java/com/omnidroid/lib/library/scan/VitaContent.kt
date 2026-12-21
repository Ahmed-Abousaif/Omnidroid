package com.omnidroid.lib.library.scan

import android.content.Context
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/** Metadata of a PS Vita app read from its sce_sys/param.sfo. */
data class VitaContent(
    val titleId: String,
    val title: String,
    val category: String,
) {
    /** Applications ("gd"); patches ("gp") and add-ons ("ac") are installed, not launched. */
    val playable: Boolean get() = category.startsWith("gd")

    companion object {
        private const val SFO_LIMIT = 1024 * 1024
        private val TITLE_ID = Regex("[A-Z]{4}[0-9]{5}")

        /** SFO tables are the same on PS3 and PS Vita; only the categories differ. */
        fun parse(sfo: ByteArray): VitaContent? =
            Ps3Content.parse(sfo)?.let { VitaContent(it.titleId, cleanTitle(it.title), it.category.lowercase()) }

        /** Trademark signs in param.sfo titles ("Rayman® Legends") only hurt artwork lookups. */
        fun cleanTitle(title: String) = title.replace(Regex("[®™©]"), "").replace(Regex("\\s+"), " ").trim()

        fun isDescriptorPath(path: String?) =
            path?.replace('\\', '/')?.let { it.endsWith("/sce_sys/param.sfo", ignoreCase = true) } == true

        /**
         * The folder holding the app's sce_sys/ inside an archive ("" for the root, "GAME/",
         * or "app/GAME/" for NoNpDrm dumps); the shallowest wins over patch or DLC folders.
         */
        fun descriptorPrefix(names: Collection<String>): String? =
            names
                .map { it.replace('\\', '/') }
                .filter { it.endsWith("sce_sys/param.sfo", ignoreCase = true) }
                .map { it.substring(0, it.length - "sce_sys/param.sfo".length) }
                .filter { (it.isEmpty() || it.endsWith('/')) && it.count { c -> c == '/' } <= 2 }
                .minByOrNull { it.length }

        /** Reads param.sfo from a natively decoded archive (.7z, .rar) without unpacking it. */
        fun fromArchiveReader(reader: ArchiveReader): VitaContent? {
            val entries = reader.entries().filterNot { it.isDirectory }
            val prefix = descriptorPrefix(entries.map { it.name }) ?: return null

            fun bytes(
                name: String,
                limit: Int,
            ): ByteArray? {
                val entry =
                    entries.firstOrNull { it.name.replace('\\', '/').equals(prefix + name, ignoreCase = true) }
                        ?: return null
                if (entry.size !in 1..limit.toLong()) return null
                return reader.openEntryHeader(entry.index, entry.size)?.use { it.read(0, entry.size.toInt()) }
            }
            return bytes("sce_sys/param.sfo", SFO_LIMIT)?.let(::parse)
        }

        /**
         * Reads a .vpk/.zip without extracting it. The app sits at the archive root, in one
         * folder, or in app/TITLEID/ (NoNpDrm dumps); the shallowest param.sfo wins.
         */
        fun fromArchive(stream: java.io.InputStream): VitaContent? {
            var sfo: ByteArray? = null
            var sfoPrefix: String? = null
            ZipInputStream(stream).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name.replace('\\', '/')
                    val lower = name.lowercase()
                    val marker = lower.lastIndexOf("sce_sys/")
                    if (marker < 0) continue
                    val prefix = name.substring(0, marker)
                    // Root, GAME/ or app/GAME/ (NoNpDrm dumps keep the ux0 layout).
                    if (prefix.count { it == '/' } > 2) continue
                    if (lower.endsWith("sce_sys/param.sfo") &&
                        (sfoPrefix == null || prefix.length < sfoPrefix!!.length)
                    ) {
                        sfo = readBounded(zip, SFO_LIMIT)
                        sfoPrefix = prefix
                    }
                }
            }
            return sfo?.let(::parse)
        }

        private fun readBounded(
            stream: java.io.InputStream,
            limit: Int,
        ): ByteArray? {
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                output.write(buffer, 0, read)
                if (output.size() > limit) return null
            }
            return output.toByteArray()
        }

        /**
         * Metadata for [uri], from the cache when the file is unchanged. Reading a solid .7z
         * can mean decoding most of the archive, so it is done once per file version.
         */
        fun read(
            context: Context,
            uri: Uri,
        ): VitaContent? = cached(context, uri) ?: readArchive(context, uri)

        private fun readArchive(
            context: Context,
            uri: Uri,
        ): VitaContent? =
            runCatching {
                val name = uri.lastPathSegment.orEmpty()
                val nativeFormat =
                    com.omnidroid.common.kotlin.ArchiveFormat
                        .fromFileName(name)
                        ?.takeIf { it.isNative }
                if (name.endsWith(".sfo", ignoreCase = true)) {
                    context.contentResolver.openInputStream(uri)?.use {
                        parse(
                            readBounded(it, SFO_LIMIT) ?: return@use null,
                        )
                    }
                } else if (nativeFormat != null) {
                    val opener =
                        requireNotNull(
                            com.omnidroid.lib.storage.local.ArchiveBackends
                                .opener(nativeFormat),
                        )
                    com.omnidroid.lib.storage.local.NativeArchiveImages
                        .open(context, uri, opener)
                        ?.use(::fromArchiveReader)
                } else {
                    context.contentResolver.openInputStream(uri)?.use(::fromArchive)
                }
            }.getOrNull()?.also { cache(context, uri, it) }

        private fun cacheKey(uri: Uri) = "${uri.scheme}:${uri.authority.orEmpty()}:${uri.path}"

        /** File size and modification time; a changed file is read again. */
        private fun fingerprint(
            context: Context,
            uri: Uri,
        ): String? =
            runCatching {
                if (uri.scheme == "file") {
                    java.io
                        .File(
                            requireNotNull(uri.path),
                        ).takeIf { it.isFile }
                        ?.let { "${it.length()}:${it.lastModified()}" }
                } else {
                    val columns =
                        arrayOf(
                            android.provider.DocumentsContract.Document.COLUMN_SIZE,
                            android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                        )
                    context.contentResolver.query(uri, columns, null, null, null)?.use {
                        if (it.moveToFirst()) "${it.getLong(0)}:${it.getLong(1)}" else null
                    }
                }
            }.getOrNull()

        /** Committed synchronously: the game process may read it right after a scan. */
        fun cache(
            context: Context,
            uri: Uri,
            info: VitaContent,
        ) {
            context
                .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .edit()
                .putString(cacheKey(uri), "${info.titleId}\n${info.category}\n${info.title}")
                .putString(cacheKey(uri) + ":stamp", fingerprint(context, uri))
                .commit()
        }

        fun cached(
            context: Context,
            uri: Uri,
        ): VitaContent? {
            // Another process (the library scan) may have written it since this process loaded it.
            @Suppress("DEPRECATION")
            val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_MULTI_PROCESS)
            val stamp = preferences.getString(cacheKey(uri) + ":stamp", null)
            if (stamp != null && stamp != fingerprint(context, uri)) return null
            val fields = preferences.getString(cacheKey(uri), null)?.split('\n', limit = 3) ?: return null
            return if (fields.size == 3 &&
                fields[0].matches(TITLE_ID)
            ) {
                VitaContent(fields[0], fields[2], fields[1])
            } else {
                null
            }
        }

        private const val PREFERENCES = "psvita-metadata"
    }
}
