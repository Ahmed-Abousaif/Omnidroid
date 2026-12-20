package com.omnidroid.app.shared.vita

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.view.Surface
import com.omnidroid.R
import com.omnidroid.lib.backend.vita.VitaBackendDescriptor
import com.omnidroid.lib.core.CoreLibraryLocator
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.scan.VitaContent
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** Omnidroid's side of the Vita3K engine-only library. */
object Vita3kBridge {
    /** omni_vita_install_kind */
    private const val INSTALL_FIRMWARE = 0
    private const val INSTALL_PKG = 1
    private const val INSTALL_ARCHIVE = 2
    private const val INSTALL_FOLDER = 3
    private const val INSTALL_LICENSE = 4

    private val operations = ReentrantLock()
    val executor = Executors.newSingleThreadExecutor { task -> Thread(task, "Vita-session") }

    @Volatile private var initialized = false

    @Volatile private var gameActive = false
    private var sessionLock: Pair<RandomAccessFile, FileLock>? = null

    fun baseDir(context: Context) = VitaBackendDescriptor.baseDir(context).apply { mkdirs() }

    private fun acquireDataLock(context: Context): Pair<RandomAccessFile, FileLock> {
        val file = RandomAccessFile(File(baseDir(context), "session.lock"), "rw")
        try {
            val lock =
                file.channel.tryLock()
                    ?: error(context.getString(R.string.native_error_data_in_use, "PS Vita"))
            return file to lock
        } catch (failure: Exception) {
            file.close()
            throw failure
        }
    }

    private fun release(lock: Pair<RandomAccessFile, FileLock>) {
        lock.second.release()
        lock.first.close()
    }

    /** Runs [block] while holding the cross-process data lock (main-process installs vs. the game process). */
    fun <T> withDataAccess(
        context: Context,
        block: () -> T,
    ): T =
        operations.withLock {
            val lock = acquireDataLock(context)
            try {
                block()
            } finally {
                release(lock)
            }
        }

    fun initialize(
        context: Context,
        coreFile: File? = null,
    ) = operations.withLock {
        if (initialized) return@withLock
        check("arm64-v8a" in Build.SUPPORTED_ABIS) { context.getString(R.string.vita_error_device) }
        check(context.packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL)) {
            context.getString(R.string.native_error_vulkan, "PS Vita")
        }
        val library = coreFile ?: CoreLibraryLocator.find(context, CoreID.VITA3K)
        check(library?.isFile == true && library.length() > 0) {
            context.getString(R.string.native_error_engine_missing, "Vita3K")
        }
        System.load(library!!.absolutePath)
        VitaHostCallbacks.events.attach(context)
        Vita3kNative.open()
        val root = baseDir(context)
        check(
            Vita3kNative.initialize(
                root.absolutePath + "/",
                File(context.cacheDir, "vita").apply { mkdirs() }.absolutePath,
                VitaHostCallbacks::class.java,
                null,
            ),
        ) { "Vita3K initialization failed." }
        initialized = true
        Timber.i("Vita engine initialized: %s", library.absolutePath)
    }

    fun setting(
        key: String,
        json: String,
    ) {
        if (initialized && !Vita3kNative.setting(key, json)) Timber.w("Vita setting rejected: %s", key)
    }

    fun installedApps(): List<VitaContent> {
        if (!initialized) return emptyList()
        val array = runCatching { JSONArray(Vita3kNative.settings("apps") ?: "[]") }.getOrElse { JSONArray() }
        return (0 until array.length()).map { index ->
            val app = array.getJSONObject(index)
            VitaContent(app.optString("titleId"), app.optString("title"), app.optString("category"))
        }
    }

    /** The installed title ID for [uri], installing its .vpk/.zip or dumped folder first when needed. */
    fun ensureInstalled(
        context: Context,
        uri: Uri,
        progress: (String) -> Unit = {},
    ): String =
        withDataAccess(context) {
            initialize(context)
            check(!gameActive) { context.getString(R.string.native_error_stop_first, "PS Vita") }
            installTitle(context, uri, progress)
        }

    /** Installs [uri] when its title is missing. Callers hold the data lock. */
    private fun installTitle(
        context: Context,
        uri: Uri,
        progress: (String) -> Unit,
    ): String {
        val info =
            VitaContent.read(context, uri)
                ?: error(
                    context.getString(R.string.vita_error_unreadable),
                )
        if (installedApps().any { it.titleId == info.titleId }) return info.titleId
        Timber.i("Installing PS Vita title %s before its first launch", info.titleId)
        val nativeFormat =
            com.omnidroid.common.kotlin.ArchiveFormat
                .fromFileName(uri.lastPathSegment)
                ?.takeIf { it.isNative }
        if (VitaContent.isDescriptorPath(uri.path) || uri.lastPathSegment?.endsWith(".sfo", true) == true) {
            installFolder(context, info, progress) { staging -> copyDumpedFolder(context, uri, staging, progress) }
        } else if (nativeFormat != null) {
            installFolder(
                context,
                info,
                progress,
            ) { staging -> extractNativeArchive(context, uri, nativeFormat, staging, progress) }
        } else {
            runInstall(context, INSTALL_ARCHIVE, uri, "", progress)
        }
        check(installedApps().any { it.titleId == info.titleId }) {
            context.getString(R.string.vita_error_title_install, info.title)
        }
        return info.titleId
    }

    /**
     * Fills a private staging folder with the app (the folder holding sce_sys/) and lets
     * Vita3K install it; Vita3K also imports a NoNpDrm dump's sce_sys/package/work.bin.
     */
    private fun installFolder(
        context: Context,
        info: VitaContent,
        progress: (String) -> Unit,
        populate: (File) -> Unit,
    ) {
        val staging = File(baseDir(context), "import/${info.titleId}")
        staging.deleteRecursively()
        try {
            staging.mkdirs()
            populate(staging)
            val completion = CompletableFuture<String>()
            val id = VitaHostCallbacks.events.register(progress, completion)
            try {
                Vita3kNative.install(INSTALL_FOLDER, -1, staging.absolutePath, "", id)
                await(completion)
            } finally {
                VitaHostCallbacks.events.remove(id)
            }
        } finally {
            staging.deleteRecursively()
        }
    }

    private fun copyDumpedFolder(
        context: Context,
        descriptor: Uri,
        staging: File,
        progress: (String) -> Unit,
    ) {
        if (descriptor.scheme == "file") {
            File(requireNotNull(descriptor.path)).parentFile!!.parentFile!!.copyRecursively(staging, overwrite = true)
        } else {
            copyDocumentFolder(context, descriptor, staging, progress)
        }
    }

    /** Unpacks the app folder of a .7z/.rar dump with Omnidroid's native archive backends. */
    private fun extractNativeArchive(
        context: Context,
        uri: Uri,
        format: com.omnidroid.common.kotlin.ArchiveFormat,
        staging: File,
        progress: (String) -> Unit,
    ) {
        val opener =
            requireNotNull(
                com.omnidroid.lib.storage.local.ArchiveBackends
                    .opener(format),
            )
        val root = staging.canonicalFile.toPath()
        context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
            opener.open(descriptor).use { archive ->
                val entries = archive.entries()
                val prefix =
                    VitaContent.descriptorPrefix(entries.map { it.name })
                        ?: error(context.getString(R.string.vita_error_archive))
                val files = entries.filter { !it.isDirectory && it.name.replace('\\', '/').startsWith(prefix) }
                val total = files.sumOf { it.size }.coerceAtLeast(1)
                var done = 0L
                for (entry in files) {
                    val relative = entry.name.replace('\\', '/').removePrefix(prefix)
                    val target = File(staging, relative)
                    check(target.canonicalFile.toPath().startsWith(root)) { "Unsafe path in archive: ${entry.name}" }
                    target.parentFile!!.mkdirs()
                    android.os.ParcelFileDescriptor
                        .open(
                            target,
                            android.os.ParcelFileDescriptor.MODE_CREATE or
                                android.os.ParcelFileDescriptor.MODE_TRUNCATE or
                                android.os.ParcelFileDescriptor.MODE_WRITE_ONLY,
                        ).use { output ->
                            archive.extract(entry.index, output)?.let { failure ->
                                error(context.getString(R.string.vita_error_unpack, entry.name, failure))
                            }
                        }
                    done += entry.size
                    progress(context.getString(R.string.vita_unpacking, (done * 100 / total).toInt()))
                }
            }
        } ?: error(context.getString(R.string.import_cannot_open))
    }

    private fun copyDocumentFolder(
        context: Context,
        descriptor: Uri,
        destination: File,
        progress: (String) -> Unit,
    ) {
        val documentId = DocumentsContract.getDocumentId(descriptor)
        // .../GAME/sce_sys/param.sfo -> .../GAME
        val rootId = documentId.substringBeforeLast('/').substringBeforeLast('/')
        val authority = requireNotNull(descriptor.authority)
        val treeUri =
            if (DocumentsContract.isTreeUri(descriptor)) {
                DocumentsContract.buildTreeDocumentUri(authority, DocumentsContract.getTreeDocumentId(descriptor))
            } else {
                error(context.getString(R.string.native_error_add_folder))
            }
        var copied = 0

        fun copy(
            id: String,
            target: File,
        ) {
            target.mkdirs()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, id)
            val columns =
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                )
            context.contentResolver.query(children, columns, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val childId = cursor.getString(0)
                    val name = File(cursor.getString(1)).name
                    require(name.isNotBlank() && name != "." && name != "..")
                    if (cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                        copy(childId, File(target, name))
                    } else {
                        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            File(target, name).outputStream().use { input.copyTo(it) }
                        } ?: error(context.getString(R.string.native_error_read, name))
                        if (++copied % 50 == 0) progress(context.getString(R.string.vita_copying, copied))
                    }
                }
            }
        }
        copy(rootId, destination)
    }

    /** The engine's own failure message, not Java's ExecutionException wrapper. */
    private fun await(completion: CompletableFuture<String>): String =
        try {
            completion.get()
        } catch (failure: java.util.concurrent.ExecutionException) {
            throw failure.cause ?: failure
        }

    private fun runInstall(
        context: Context,
        kind: Int,
        uri: Uri,
        argument: String,
        progress: (String) -> Unit,
    ): String {
        val completion = CompletableFuture<String>()
        val id = VitaHostCallbacks.events.register(progress, completion)
        try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                val result = Vita3kNative.install(kind, descriptor.fd, "", argument, id)
                if (result != 0 && !completion.isDone) error(context.getString(R.string.native_error_install, "Vita3K"))
            } ?: error(context.getString(R.string.import_cannot_open))
            return await(completion)
        } finally {
            VitaHostCallbacks.events.remove(id)
        }
    }

    /** Requirement-screen imports: firmware, content packages and licenses. */
    fun install(
        context: Context,
        uri: Uri,
        operation: String,
        progress: (String) -> Unit,
    ): String =
        withDataAccess(context) {
            initialize(context)
            check(!gameActive) { context.getString(R.string.native_error_stop_first, "PS Vita") }
            val name =
                context.contentResolver
                    .query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: uri.lastPathSegment.orEmpty()
            val extension = name.substringAfterLast('.', "").lowercase()
            val message =
                when (operation) {
                    VitaBackendDescriptor.OPERATION_FIRMWARE -> {
                        require(extension == "pup") {
                            context.getString(R.string.native_error_select_file, "PSVUPDAT.PUP, PSP2UPDAT.PUP")
                        }
                        runInstall(context, INSTALL_FIRMWARE, uri, "", progress)
                    }
                    VitaBackendDescriptor.OPERATION_CONTENT ->
                        when (extension) {
                            "vpk", "zip" -> runInstall(context, INSTALL_ARCHIVE, uri, "", progress)
                            "pkg" -> runInstall(context, INSTALL_PKG, uri, "", progress)
                            "7z", "rar" -> {
                                val title = installTitle(context, uri, progress)
                                context.getString(R.string.native_installed, title)
                            }
                            else -> error(context.getString(R.string.native_error_select_file, ".VPK, .ZIP, .7Z, .PKG"))
                        }
                    VitaBackendDescriptor.OPERATION_LICENSE -> {
                        require(extension in setOf("bin", "rif")) {
                            context.getString(R.string.native_error_select_file, "work.bin, .RIF")
                        }
                        runInstall(context, INSTALL_LICENSE, uri, "", progress)
                    }
                    else -> error(context.getString(R.string.import_unsupported))
                }
            summary(context, message)
        }

    private fun summary(
        context: Context,
        message: String,
    ): String {
        val installed = runCatching { JSONObject(message).optJSONArray("installed") }.getOrNull() ?: return message
        val titles = installedApps().associate { it.titleId to it.title }
        val names = (0 until installed.length()).map { installed.getString(it) }.map { titles[it] ?: it }
        return if (names.isEmpty()) {
            context.getString(R.string.import_complete)
        } else {
            context.getString(R.string.native_installed, names.joinToString())
        }
    }

    fun boot(
        context: Context,
        titleId: String,
    ): Int =
        operations.withLock {
            check(initialized) { context.getString(R.string.native_error_engine_missing, "Vita3K") }
            check(!gameActive) { context.getString(R.string.native_error_stop_first, "PS Vita") }
            val lock = acquireDataLock(context)
            try {
                val result = Vita3kNative.boot(titleId)
                gameActive = result == 0
                if (gameActive) sessionLock = lock else release(lock)
                result
            } catch (failure: Exception) {
                release(lock)
                throw failure
            }
        }

    fun stop() =
        operations.withLock {
            if (!initialized || !gameActive) return@withLock
            Vita3kNative.control(2)
            gameActive = false
            sessionLock?.let(::release)
            sessionLock = null
        }

    fun pause() {
        if (initialized && gameActive) Vita3kNative.control(0)
    }

    fun resume() {
        if (initialized && gameActive) Vita3kNative.control(1)
    }

    fun state() = if (initialized) Vita3kNative.state() else 0

    fun surface(
        surface: Surface?,
        width: Int = 0,
        height: Int = 0,
    ) {
        if (initialized) Vita3kNative.surface(surface, width, height)
    }

    fun displayRate(hz: Float) {
        if (initialized) Vita3kNative.displayRate(hz)
    }

    fun input(
        port: Int,
        pad: com.omnidroid.app.shared.nativehost.NativePad,
    ) {
        if (initialized &&
            gameActive
        ) {
            Vita3kNative.input(port, pad.buttons, pad.lx, pad.ly, pad.rx, pad.ry, pad.l2, pad.r2)
        }
    }

    fun touch(
        pointer: Int,
        action: Int,
        x: Float,
        y: Float,
    ) {
        if (initialized && gameActive) Vita3kNative.touch(0, pointer, action, x, y)
    }

    fun sensor(
        kind: Int,
        x: Float,
        y: Float,
        z: Float,
        timestampNs: Long,
    ) {
        if (initialized && gameActive) Vita3kNative.sensor(kind, x, y, z, timestampNs)
    }

    fun bootError(
        context: Context,
        code: Int,
    ): String =
        when (code) {
            1 -> context.getString(R.string.vita_error_title_id)
            2 -> context.getString(R.string.native_error_previous_session, "PS Vita")
            3 -> context.getString(R.string.vita_error_not_installed)
            5 -> context.getString(R.string.native_error_boot, "PS Vita")
            else -> context.getString(R.string.native_error_boot_code, "PS Vita", code)
        }
}
