package com.omnidroid.app.shared.ps3

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.view.Surface
import com.omnidroid.R
import com.omnidroid.lib.core.CoreLibraryLocator
import com.omnidroid.lib.library.CoreID
import timber.log.Timber
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

object Armsx3Bridge {
    private val operations = ReentrantLock()
    val executor = Executors.newSingleThreadExecutor { task -> Thread(task, "PS3-session") }

    @Volatile private var initialized = false

    @Volatile private var gameActive = false

    @Volatile var stateOperationActive = false
        private set
    private var appContext: Context? = null
    private var sessionDataLock: Pair<java.io.RandomAccessFile, java.nio.channels.FileLock>? = null

    fun baseDir(context: Context) = File(context.filesDir, "ps3").apply { mkdirs() }

    private fun acquireDataLock(context: Context): Pair<java.io.RandomAccessFile, java.nio.channels.FileLock> {
        val file = java.io.RandomAccessFile(File(baseDir(context), "session.lock"), "rw")
        try {
            val lock =
                file.channel.tryLock() ?: error(context.getString(R.string.native_error_data_in_use, "PS3"))
            return file to lock
        } catch (failure: Exception) {
            file.close()
            throw failure
        }
    }

    fun <T> withDataAccess(
        context: Context,
        block: () -> T,
    ): T =
        operations.withLock {
            val (file, lock) = acquireDataLock(context)
            try {
                block()
            } finally {
                lock.release()
                file.close()
            }
        }

    fun initialize(
        context: Context,
        coreFile: File? = null,
    ) = operations.withLock {
        if (initialized) return@withLock
        check(Build.VERSION.SDK_INT >= 33 && "arm64-v8a" in Build.SUPPORTED_ABIS) {
            context.getString(R.string.ps3_error_device)
        }
        check(context.packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL)) {
            context.getString(R.string.native_error_vulkan, "PS3")
        }
        val library = coreFile ?: CoreLibraryLocator.find(context, CoreID.ARMSX3)
        check(library?.isFile == true && library.length() > 0) {
            context.getString(R.string.native_error_engine_missing, "ARMSX3")
        }
        // Check before loading: emulator static initializers may use ARMv8.2 instructions.
        val cpuFeatures =
            runCatching { File("/proc/cpuinfo").readLines() }
                .getOrElse { error(context.getString(R.string.ps3_error_cpu_unknown)) }
                .filter { it.substringBefore(':').trim() == "Features" }
                .map {
                    it
                        .substringAfter(':')
                        .trim()
                        .split(Regex("\\s+"))
                        .toSet()
                }
        val required = setOf("atomics", "asimdrdm", "fphp", "asimdhp", "asimddp")
        check(cpuFeatures.isNotEmpty() && cpuFeatures.all { it.containsAll(required) }) {
            context.getString(R.string.ps3_error_cpu_features)
        }
        System.load(library!!.absolutePath)
        Armsx3Native.cpuError()?.let { error(it) }
        appContext = context.applicationContext
        ContentUri.attach(context)
        context.contentResolver.persistedUriPermissions
            .filter {
                it.isReadPermission &&
                    android.provider.DocumentsContract.isTreeUri(it.uri)
            }.forEach { ContentUri.keyForTree(it.uri) }
        Ps3HostCallbacks.attach(context)
        Armsx3Native.open()
        val root = baseDir(context)
        check(
            Armsx3Native.initialize(
                root.absolutePath + "/",
                File(context.cacheDir, "ps3").apply { mkdirs() }.absolutePath,
                Ps3HostCallbacks::class.java,
                ContentUri::class.java,
            ),
        ) {
            "ARMSX3 initialization failed."
        }
        // The interpreter builds thousands of Vulkan variants on its first use.
        // Start with the asynchronous recompiler on Android; persist this before boot.
        check(Armsx3Native.setting("Video@@Shader Mode", "\"Async Recompiler (multi-threaded)\""))
        // State capture must be enabled before the SPU threads are created.
        check(Armsx3Native.setting("Savestate@@Compatible Savestate Mode", "true"))
        check(Armsx3Native.setting("Savestate@@Suspend Emulation Savestate Mode", "false"))
        initialized = true
        Timber.i("PS3 engine initialized: %s", library.absolutePath)
    }

    fun boot(path: String): Int =
        operations.withLock {
            check(initialized) { "PS3 engine is not initialized." }
            check(!gameActive) { "A PS3 session is already active." }
            val uri = Uri.parse(path)
            if (uri.scheme == "content") ContentUri.refresh(requireNotNull(appContext))
            val target =
                when (uri.scheme) {
                    "file" -> requireNotNull(uri.path)
                    "content" ->
                        ContentUri.devicePathForDocument(uri)
                            ?: error(
                                "PS3 cannot access this document. Add its containing folder to your library again.",
                            )
                    else -> path
                }
            val bootTarget = if (target.endsWith("/PARAM.SFO", true)) target.substringBeforeLast('/') else target
            val lock = acquireDataLock(requireNotNull(appContext))
            try {
                val result = Armsx3Native.boot(bootTarget)
                gameActive = result == 0
                if (gameActive) {
                    sessionDataLock = lock
                } else {
                    lock.second.release()
                    lock.first.close()
                }
                if (gameActive) 0 else result
            } catch (failure: Exception) {
                lock.second.release()
                lock.first.close()
                throw failure
            }
        }

    fun stop() =
        operations.withLock {
            if (initialized && gameActive) {
                Armsx3Native.control(2)
                // Kill requests a detached join. Keep ownership until the VM has really stopped.
                val deadline = android.os.SystemClock.elapsedRealtime() + 60_000
                while (Armsx3Native.state() != 0) {
                    check(android.os.SystemClock.elapsedRealtime() < deadline) {
                        "PS3 is still shutting down. Wait before starting another session."
                    }
                    Thread.sleep(20)
                }
                gameActive = false
                sessionDataLock?.let { (file, lock) ->
                    lock.release()
                    file.close()
                }
                sessionDataLock = null
            }
        }

    fun pause() {
        if (initialized && gameActive && !stateOperationActive) Armsx3Native.control(0)
    }

    fun resume() {
        if (initialized && gameActive && !stateOperationActive) Armsx3Native.control(1)
    }

    fun displayRate(hz: Float) {
        if (initialized) Armsx3Native.displayRate(hz)
    }

    fun performanceStats() = Ps3PerformanceStats(Armsx3Native.performanceStats())

    /** Only instrumentation can change the always-on production performance policy. */
    fun performanceOptionsForTesting(options: Int) {
        check(
            requireNotNull(
                appContext,
            ).applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0,
        )
        Armsx3Native.performanceOptions(options)
    }

    fun state() = if (initialized) Armsx3Native.state() else 0

    fun settings(path: String) = Armsx3Native.settings(path)

    fun stateSlot(
        save: Boolean,
        index: Int,
        slots: com.omnidroid.lib.saves.Ps3StateSlots,
    ): Boolean =
        operations.withLock {
            check(gameActive && state() in setOf(3, 4)) { "Wait until the PS3 game is running." }
            require(index >= 0)
            if (!save && slots.file(index) == null) return@withLock false
            val nativeIndex = if (save) com.omnidroid.lib.saves.Ps3StateSlots.CAPTURE_SLOT else index
            val previous = slots.version(nativeIndex)
            stateOperationActive = true
            try {
                if (!Armsx3Native.stateSlot(save, nativeIndex)) return@withLock false
                val deadline = android.os.SystemClock.elapsedRealtime() + 180_000
                var transitioned = false
                while (android.os.SystemClock.elapsedRealtime() < deadline) {
                    check(!Armsx3Native.stateOperationFailed()) {
                        "The PS3 engine could not capture a safe snapshot. Your game is still running."
                    }
                    val current = state()
                    // The native continuous-mode flag stays set after a successful restart;
                    // observe an actual VM transition before reporting a completed load.
                    if (current !in setOf(3, 4)) transitioned = true
                    val written = slots.version(nativeIndex)
                    if (transitioned && current in setOf(3, 4) && (!save || written != previous && written != null)) {
                        if (save) slots.commitCapture(index)
                        return@withLock true
                    }
                    Thread.sleep(10)
                }
                error("PS3 ${if (save) "save" else "load"} did not complete in time.")
            } finally {
                stateOperationActive = false
            }
        }

    fun surface(
        surface: Surface?,
        width: Int = 0,
        height: Int = 0,
    ) {
        if (initialized) Armsx3Native.surface(surface, width, height)
    }

    fun pad(
        port: Int,
        d1: Int,
        d2: Int,
        lx: Int,
        ly: Int,
        rx: Int,
        ry: Int,
    ) {
        if (initialized && gameActive) Armsx3Native.pad(port, d1, d2, lx, ly, rx, ry)
    }

    fun setting(
        path: String,
        value: String,
    ) {
        if (initialized) check(Armsx3Native.setting(path, value)) { "Unsupported PS3 setting: $path" }
    }

    fun probe(
        context: Context,
        uri: Uri,
    ): com.omnidroid.lib.library.scan.Ps3Content =
        operations.withLock {
            check(initialized && !gameActive) { context.getString(R.string.native_error_stop_first, "PS3") }
            ContentUri.refresh(context)
            var path =
                when (uri.scheme) {
                    "file" -> requireNotNull(uri.path)
                    "content" ->
                        ContentUri.devicePathForDocument(uri)
                            ?: error(context.getString(R.string.native_error_add_folder))
                    else -> uri.toString()
                }
            if (path.endsWith("/PARAM.SFO", true)) path = path.substringBeforeLast('/')
            val icon =
                File(
                    baseDir(context),
                    "covers/${uri.toString().hashCode().toUInt()}.png",
                ).apply { parentFile!!.mkdirs() }
            val json = org.json.JSONObject(Armsx3Native.probe(path, icon.absolutePath))
            val id = json.optString("titleId")
            check(
                id.matches(Regex("[A-Z]{4}[0-9]{5}")),
            ) { context.getString(R.string.ps3_error_disc) }
            val info =
                com.omnidroid.lib.library.scan
                    .Ps3Content(id, json.optString("title", id), "DG")
            com.omnidroid.lib.library.scan.Ps3Content
                .cache(context, uri, info)
            info
        }

    fun install(
        context: Context,
        uri: Uri,
        operation: String,
        progress: (String) -> Unit,
    ): String {
        if (operation in keyOperations) {
            val result = Ps3KeyImporter.import(context, listOf(uri), operation)
            check(result.success) { result.message }
            return result.message
        }
        return withDataAccess(context) {
            initialize(context)
            check(!gameActive) { context.getString(R.string.native_error_stop_first, "PS3") }
            val name =
                context.contentResolver
                    .query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: uri.lastPathSegment.orEmpty()
            val extension = name.substringAfterLast('.', "").lowercase()
            val kind =
                when (operation) {
                    "firmware" -> {
                        require(extension == "pup") { context.getString(R.string.native_error_select_file, ".PUP") }
                        0
                    }
                    "package" -> {
                        require(extension == "pkg") { context.getString(R.string.native_error_select_file, ".PKG") }
                        1
                    }
                    else -> error(context.getString(R.string.import_unsupported))
                }
            val completion = CompletableFuture<String>()
            val id = Ps3HostCallbacks.register(progress, completion)
            try {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                    if (!Armsx3Native.install(kind, descriptor.fd, id)) {
                        if (completion.isDone) completion.get()
                        error(context.getString(R.string.native_error_install, "ARMSX3"))
                    }
                } ?: error(context.getString(R.string.import_cannot_open))
                completion.get()
            } finally {
                Ps3HostCallbacks.remove(id)
            }
        }
    }

    /** Licenses and disc keys are only checked and copied; the engine isn't needed. */
    val keyOperations =
        setOf(
            com.omnidroid.lib.backend.ps3.Ps3BackendDescriptor.OPERATION_LICENSE,
            com.omnidroid.lib.backend.ps3.Ps3BackendDescriptor.OPERATION_DISC_KEY,
            com.omnidroid.lib.backend.ps3.Ps3BackendDescriptor.OPERATION_KEY,
        )

    /**
     * Explains a failed boot that a missing disc key or license would cause. The engine reports
     * both as its generic failure (5), so this looks at the game's files instead.
     */
    fun bootProblem(
        context: Context,
        code: Int,
        fileName: String,
        fileUri: String,
    ): com.omnidroid.lib.backend.ps3.Ps3Files.BootProblem? {
        if (code != 5) return null
        val header = runCatching { ebootHeader(fileUri) }.getOrNull()
        return com.omnidroid.lib.backend.ps3.Ps3Files
            .diagnoseBootFailure(context.filesDir, fileName, header)
    }

    /** Reads the start of a local game's EBOOT.BIN, e.g. a game installed from a PKG. */
    private fun ebootHeader(fileUri: String): ByteArray? {
        val uri = Uri.parse(fileUri)
        if (uri.scheme != "file") return null
        val path = File(uri.path ?: return null)
        val folder = if (path.name.equals("PARAM.SFO", ignoreCase = true)) path.parentFile else path
        val eboot =
            listOf("USRDIR/EBOOT.BIN", "PS3_GAME/USRDIR/EBOOT.BIN")
                .map { File(folder, it) }
                .firstOrNull { it.isFile } ?: return null
        val header = ByteArray(com.omnidroid.lib.backend.ps3.Ps3Files.EBOOT_HEADER_BYTES)
        var size = 0
        eboot.inputStream().use { input ->
            while (size < header.size) {
                val read = input.read(header, size, header.size - size)
                if (read < 0) break
                size += read
            }
        }
        return header.copyOf(size)
    }

    fun bootError(
        context: Context,
        code: Int,
    ): String =
        when (code) {
            1 -> context.getString(R.string.ps3_error_path)
            2 -> context.getString(R.string.native_error_previous_session, "PS3")
            3 -> context.getString(R.string.ps3_error_not_found)
            4 -> context.getString(R.string.ps3_error_incompatible)
            5 -> context.getString(R.string.native_error_boot, "PS3")
            else -> context.getString(R.string.native_error_boot_code, "PS3", code)
        }
}
