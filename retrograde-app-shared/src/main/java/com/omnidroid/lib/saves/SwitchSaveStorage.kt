package com.omnidroid.lib.saves

import android.content.Context
import android.util.AtomicFile
import com.omnidroid.lib.library.SystemID
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest
import java.util.Properties

/** Eden requires a local NAND directory. The selected saves folder may be a document tree. */
object SwitchSaveStorage {
    private val savePath = "saves/${SaveConsoleFolders.forSystem(SystemID.SWITCH)}"
    private val excludedRoots = setOf("cache", "Conflicts")

    @Synchronized
    fun synchronize(
        context: Context,
        nand: File,
        restore: Boolean,
        profileRoots: Map<String, String> = emptyMap(),
        canReadNand: () -> Boolean = { true },
    ) {
        val storage = CustomSaveStorage(context)
        val location = storage.getCustomSavesFolderUriString()
        if (!storage.isReachable(location)) return // Eden retains offline progress in the NAND.

        val nativeDirectory = File(nand, "user/save")
        val baselineFile = AtomicFile(File(nand.parentFile, "save-storage.properties"))
        val baseline =
            Properties().apply {
                try {
                    baselineFile.openRead().use { load(it) }
                } catch (_: FileNotFoundException) {
                    if (baselineFile.baseFile.exists()) throw IOException("Could not open Switch save history")
                }
            }
        val localPaths =
            nativeDirectory
                .walkTopDown()
                .onEnter { it == nativeDirectory || it != File(nativeDirectory, "cache") }
                .onFail { _, error -> throw error }
                .filter(File::isFile)
                .associateBy { it.relativeTo(nativeDirectory).invariantSeparatorsPath.replaceRoot(profileRoots) }
        val nativeRoots = profileRoots.entries.associate { (native, shared) -> shared to native }
        val sharedPaths =
            storage
                .listFilesAtLocation(location, savePath)
                .map { it.removePrefix("$savePath/") }
                .toSet()
        val paths = localPaths.keys + sharedPaths + baseline.stringPropertyNames()
        val updated = Properties()
        for (path in paths) {
            if (!isSavePath(path)) continue
            if (!canReadNand()) return
            val nativeFile = localPaths[path] ?: File(nativeDirectory, path.replaceRoot(nativeRoots))
            if (!nativeFile.canonicalFile.toPath().startsWith(nativeDirectory.canonicalFile.toPath())) continue
            val sharedPath = "$savePath/$path"
            val native = if (path in localPaths) nativeFile.readBytes() else null
            if (!canReadNand()) return
            val shared =
                if (path in sharedPaths) {
                    storage.readAtLocation(location, sharedPath) ?: throw IOException("Could not read $sharedPath")
                } else {
                    null
                }
            val previous = baseline.getProperty(path)
            val nativeHash = native?.sha256()
            val sharedHash = shared?.sha256()

            val syncedHash =
                when {
                    nativeHash == sharedHash -> nativeHash
                    shared != null && (nativeHash == previous || native == null && sharedHash != previous) -> {
                        if (restore) {
                            replaceNativeFile(nand, nativeFile, shared)
                            sharedHash
                        } else {
                            previous
                        }
                    }
                    native != null -> {
                        if (shared != null && sharedHash != previous) {
                            // Keep edits made in the selected folder while the NAND also changed.
                            writeVerified(storage, location, "$savePath/Conflicts/$sharedHash/$path", shared)
                        }
                        writeVerified(storage, location, sharedPath, native)
                        nativeHash
                    }
                    sharedHash == previous -> {
                        if (!storage.deleteAtLocation(location, sharedPath)) {
                            throw IOException("Could not remove $sharedPath")
                        }
                        null
                    }
                    else -> previous
                }
            if (syncedHash != null) updated.setProperty(path, syncedHash)
        }
        if (updated == baseline) return
        val output = baselineFile.startWrite()
        try {
            updated.store(output, null)
            baselineFile.finishWrite(output)
        } catch (failure: IOException) {
            baselineFile.failWrite(output)
            throw failure
        }
    }

    private fun isSavePath(path: String): Boolean =
        path.substringBefore('/') !in excludedRoots &&
            path.split('/').none { it.isEmpty() || it == "." || it == ".." || '\\' in it }

    private fun writeVerified(
        storage: CustomSaveStorage,
        location: String?,
        path: String,
        data: ByteArray,
    ) {
        val written = storage.writeToLocation(location, path, data)
        if (!written || !data.contentEquals(storage.readAtLocation(location, path))) {
            throw IOException("Could not copy $path to the saves folder")
        }
    }

    private fun String.replaceRoot(roots: Map<String, String>): String {
        val root = roots.entries.firstOrNull { startsWith("${it.key}/") } ?: return this
        return root.value + removePrefix(root.key)
    }

    private fun replaceNativeFile(
        nand: File,
        destination: File,
        data: ByteArray,
    ) {
        destination.parentFile?.mkdirs()
        val staging = File.createTempFile("switch-save-", ".tmp", nand)
        try {
            staging.writeBytes(data)
            if (!staging.renameTo(destination)) throw IOException("Could not restore ${destination.name}")
        } finally {
            staging.delete()
        }
    }

    private fun ByteArray.sha256(): String =
        MessageDigest.getInstance("SHA-256").digest(this).joinToString("") { "%02x".format(it) }
}
