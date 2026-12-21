package com.omnidroid.app.shared.switch_emu

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.view.Surface
import com.omnidroid.R
import com.omnidroid.app.shared.nativehost.NativePad
import com.omnidroid.lib.backend.NormalizedKey
import com.omnidroid.lib.backend.NormalizedMotionSource
import com.omnidroid.lib.core.CoreLibraryLocator
import com.omnidroid.lib.core.GithubCoreDownloader
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.saves.SwitchSaveStorage
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicBoolean

/** Omnidroid's side of the Eden engine-only library (libomnidroid-eden.so). */
object EdenBridge {
    /** omni_eden_install_kind */
    private const val RELOAD_KEYS = 0
    private const val RELOAD_SYSTEM = 1

    /** Receives the session's lifecycle. */
    interface EmulationCallback {
        fun onEmulationStarted()

        fun onExitEmulation(resultCode: Int)
    }

    private val isInitialized = AtomicBoolean(false)
    private val pad = NativePad()

    @Volatile private var watcher: Thread? = null

    @Volatile private var stopRequested = false

    @Volatile private var isDockedMode = false

    @Volatile private var isAsyncShaders = true

    val isLoaded: Boolean get() = isInitialized.get()

    fun getSwitchBaseDir(context: Context): File = File(context.filesDir, "switch").apply { mkdirs() }

    fun getKeysDir(context: Context): File = File(getSwitchBaseDir(context), "keys").apply { mkdirs() }

    fun getNandDir(context: Context): File = File(getSwitchBaseDir(context), "nand").apply { mkdirs() }

    fun getFirmwareDir(context: Context): File = File(getNandDir(context), "system/Contents/registered").apply { mkdirs() }

    fun isFirmwareInstalled(context: Context): Boolean {
        val firmware = File(getNandDir(context), "system/Contents/registered")
        return firmware.listFiles { _, name -> name.endsWith(".nca", ignoreCase = true) }?.isNotEmpty() == true
    }

    fun getInstalledFirmwareVersion(context: Context): String? {
        if (!isFirmwareInstalled(context)) return null
        if (isLoaded) {
            val version = runCatching { JSONObject(EdenNative.settings("firmware") ?: "{}").optString("version") }.getOrNull()
            if (!version.isNullOrBlank()) return version
        }
        val count = getFirmwareDir(context).listFiles { _, name -> name.endsWith(".nca", ignoreCase = true) }?.size ?: 0
        return if (count > 0) "$count NCAs" else null
    }

    fun importFirmware(
        context: Context,
        inputStream: InputStream,
    ): Pair<Boolean, String> {
        val tempDir = File(context.cacheDir, "fw_temp_" + System.currentTimeMillis()).apply { mkdirs() }
        return try {
            var ncaCount = 0
            java.util.zip.ZipInputStream(java.io.BufferedInputStream(inputStream)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name.endsWith(".nca", ignoreCase = true)) {
                        FileOutputStream(File(tempDir, File(entry.name).name)).use { zis.copyTo(it) }
                        ncaCount++
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            if (ncaCount == 0) {
                tempDir.deleteRecursively()
                return Pair(false, context.getString(R.string.import_no_matching_files))
            }
            val destination = getFirmwareDir(context)
            destination.deleteRecursively()
            destination.mkdirs()
            tempDir.copyRecursively(destination, overwrite = true)
            tempDir.deleteRecursively()
            if (isLoaded) runInstall(RELOAD_SYSTEM)
            val version =
                getInstalledFirmwareVersion(context)
                    ?: context.getString(R.string.import_file_count, ncaCount)
            Timber.i("Installed Switch firmware ($ncaCount files, $version)")
            Pair(true, version)
        } catch (e: Exception) {
            tempDir.deleteRecursively()
            Timber.e(e, "Error importing firmware archive")
            Pair(false, e.message ?: context.getString(R.string.settings_switch_firmware_import_failed))
        }
    }

    @Synchronized
    fun initialize(
        context: Context,
        customCoreFile: File? = null,
    ) {
        if (isInitialized.get()) return
        val coreFile = customCoreFile ?: CoreLibraryLocator.find(context, CoreID.SWITCH)
        check(coreFile?.isFile == true && coreFile.length() > 0) { "The Eden engine is not installed." }
        System.load(coreFile!!.absolutePath)
        SwitchHostCallbacks.events.attach(context)
        SwitchStorage.attach(context)
        EdenNative.open()
        val switchDir = getSwitchBaseDir(context)
        listOf("nand", "load", "config", "cache", "keys", "tas", "play_time").forEach { File(switchDir, it).mkdirs() }
        check(
            EdenNative.initialize(
                switchDir.absolutePath,
                File(context.cacheDir, "switch").apply { mkdirs() }.absolutePath,
                SwitchHostCallbacks::class.java,
                SwitchStorage::class.java,
            ),
        ) { "Eden initialization failed." }
        isInitialized.set(true)
        applyOptimizedSettings()
        ensureGpuDriver(context, coreFile)
        Timber.i("Eden engine initialized: %s", coreFile.absolutePath)
    }

    private fun setting(
        key: String,
        value: String,
    ) {
        if (isLoaded && !EdenNative.setting(key, value)) Timber.w("Eden setting rejected: %s", key)
    }

    private fun runInstall(kind: Int): String {
        val completion = CompletableFuture<String>()
        val id = SwitchHostCallbacks.events.register({}, completion)
        try {
            EdenNative.install(kind, -1, "", "", id)
            return completion.get()
        } catch (failure: java.util.concurrent.ExecutionException) {
            throw failure.cause ?: failure
        } finally {
            SwitchHostCallbacks.events.remove(id)
        }
    }

    /** prod.keys/title.keys were copied into the keys directory. */
    fun reloadKeys(): Boolean = isLoaded && runCatching { runInstall(RELOAD_KEYS) }.isSuccess

    /** Firmware NCAs changed under nand/. */
    fun reloadSystem() {
        if (isLoaded) runCatching { runInstall(RELOAD_SYSTEM) }.onFailure { Timber.w(it, "Eden could not reload system files") }
    }

    /** Title metadata read by Eden: titleId (hex), title, developer, version; the icon goes to [icon]. */
    fun probe(
        path: String,
        icon: File? = null,
    ): JSONObject? =
        runCatching { JSONObject(EdenNative.probe(launchPath(path), icon?.absolutePath ?: "") ?: "{}") }
            .getOrNull()
            ?.takeIf { it.optString("titleId").isNotEmpty() }

    fun synchronizeSaves(
        context: Context,
        restore: Boolean,
        canReadNand: () -> Boolean = { true },
    ) {
        // The NAND account ID differs between installations. Keep its public path stable.
        val roots = runCatching { JSONObject(EdenNative.settings("save-roots") ?: "{}") }.getOrNull()
        val defaultProfileRoots =
            if (roots == null || !roots.has("legacy")) {
                emptyMap()
            } else {
                mapOf(
                    roots.getString("legacy").removePrefix("/user/save/") to "0000000000000000/default",
                    roots.getString("account").removePrefix("/user/save/") to "account/default",
                )
            }
        SwitchSaveStorage.synchronize(context, getNandDir(context), restore, defaultProfileRoots, canReadNand)
    }

    fun ensureGpuDriver(
        context: Context,
        coreFile: File? = null,
    ) {
        val nativeLibDir = File(context.applicationInfo.nativeLibraryDir)
        val hookDir =
            listOfNotNull(
                nativeLibDir,
                coreFile?.parentFile,
                File(context.filesDir, "cores/${GithubCoreDownloader.CORES_VERSION}"),
            ).firstOrNull { File(it, "libhook_impl.so").exists() } ?: nativeLibDir
        val redirectDir = File(getSwitchBaseDir(context), "gpu_redirect").apply { mkdirs() }.canonicalPath + "/"
        setting(
            "host.gpu-driver",
            JSONObject()
                .put("hookDir", hookDir.absolutePath + "/")
                .put("driverDir", "")
                .put("driverName", "")
                .put("redirectDir", redirectDir)
                .toString(),
        )
    }

    fun setAudioMuted(muted: Boolean) = setting("audio_muted", muted.toString())

    fun setDockedMode(docked: Boolean) {
        isDockedMode = docked
        setting("host.docked", docked.toString())
    }

    fun setAsyncShaders(enabled: Boolean) {
        isAsyncShaders = enabled
        setting("use_asynchronous_shaders", enabled.toString())
    }

    /** The engine connects the handheld console or a docked Pro Controller with [setDockedMode]. */
    fun configureControllers(docked: Boolean) = setDockedMode(docked)

    fun setResolutionSetup(resolutionSetup: Int) = setting("resolution_setup", resolutionSetup.toString())

    private fun applyOptimizedSettings() {
        mapOf(
            "use_asynchronous_shaders" to isAsyncShaders.toString(),
            "use_asynchronous_gpu_emulation" to "false",
            "async_presentation" to "false",
            "use_reactive_flushing" to "false",
            "barrier_feedback_loops" to "true",
            "use_disk_shader_cache" to "true",
            "use_vulkan_driver_pipeline_cache" to "true",
            "nvdec_emulation" to "2", // GPU
            "astc_recompression" to "0", // Uncompressed
            "max_anisotropy" to "0", // Automatic
            "cpu_backend" to "1", // NCE
            "gpu_accuracy" to "0", // Normal
        ).forEach { (key, value) -> setting(key, value) }
    }

    /** Eden opens plain paths and SAF content URIs, not file:// URIs. */
    fun launchPath(fileUri: String): String =
        if (fileUri.startsWith("file://", ignoreCase = true)) android.net.Uri.parse(fileUri).path ?: fileUri else fileUri

    /**
     * Offers [addonPaths] (updates and DLC) to the next [startEmulation]. Later updates for the
     * same title override earlier ones, so [addonPaths] should list older versions first.
     */
    fun registerContent(
        gamePath: String,
        programId: String?,
        addonPaths: List<String>,
    ) {
        if (!isLoaded) return
        setting("host.content", JSONArray(addonPaths).toString())
        if (programId != null) {
            val patches = runCatching { JSONArray(EdenNative.settings("patches:$gamePath") ?: "[]") }.getOrNull()
            Timber.i("Switch add-ons for %s: %d registered, Eden applies %s", programId, addonPaths.size, patches)
        }
    }

    fun startEmulation(
        gamePath: String,
        surface: Surface,
        docked: Boolean,
        resolutionSetup: Int = 3,
        audioMuted: Boolean = false,
        asyncShaders: Boolean = true,
        callback: EmulationCallback,
    ) {
        if (!isLoaded) {
            Timber.e("Cannot start Eden emulation: the engine is not loaded")
            callback.onExitEmulation(-1)
            return
        }
        isAsyncShaders = asyncShaders
        EdenNative.surface(surface, 0, 0)
        setDockedMode(docked)
        setResolutionSetup(resolutionSetup)
        setAudioMuted(audioMuted)
        applyOptimizedSettings()
        var started = false
        SwitchHostCallbacks.onFirstFrame = {
            started = true
            callback.onEmulationStarted()
        }
        stopRequested = false
        val result = EdenNative.boot(gamePath)
        if (result != 0) {
            Timber.e("Eden could not start %s (%d)", gamePath, result)
            callback.onExitEmulation(-1)
            return
        }
        // The session ends when the game exits or fails to load; report it unless Omnidroid stopped it.
        watcher =
            Thread({
                while (EdenNative.state() != 0) Thread.sleep(200)
                if (!stopRequested) callback.onExitEmulation(if (started) 0 else -1)
            }, "EdenSessionWatcher").apply { start() }
    }

    fun pause() {
        if (isLoaded && EdenNative.state() == 3) EdenNative.control(0)
    }

    fun resume() {
        if (isLoaded && EdenNative.state() == 4) EdenNative.control(1)
    }

    fun isPaused(): Boolean = isLoaded && EdenNative.state() == 4

    fun stop() {
        if (!isEmulationThreadActive()) return
        stopRequested = true
        Thread({ runCatching { EdenNative.control(2) }.onFailure { Timber.e(it, "Error stopping Eden") } }, "EdenStop").start()
    }

    fun isEmulationThreadActive(): Boolean = isLoaded && EdenNative.state() != 0

    fun awaitStop(): Boolean {
        if (!isLoaded) return true
        val deadline = SystemClock.elapsedRealtime() + 10_000L
        while (EdenNative.state() != 0 && SystemClock.elapsedRealtime() < deadline) {
            stop()
            Thread.sleep(100L)
        }
        watcher?.join(1_000L)
        return EdenNative.state() == 0
    }

    fun onSurfaceChanged(surface: Surface) {
        if (isLoaded) EdenNative.surface(surface, 0, 0)
    }

    fun onSurfaceDestroyed() {
        if (isLoaded) EdenNative.surface(null, 0, 0)
    }

    @Synchronized
    fun sendButton(
        key: NormalizedKey,
        pressed: Boolean,
    ) {
        if (!isLoaded) return
        pad.button(key, pressed)
        EdenNative.input(0, pad.buttons, pad.lx, pad.ly, pad.rx, pad.ry, pad.l2, pad.r2)
    }

    /** [y] follows Omnidroid's convention: positive is down. */
    @Synchronized
    fun sendStick(
        source: NormalizedMotionSource,
        x: Float,
        y: Float,
    ) {
        if (!isLoaded) return
        pad.stick(source, x, y)
        EdenNative.input(0, pad.buttons, pad.lx, pad.ly, pad.rx, pad.ry, pad.l2, pad.r2)
    }

    @Synchronized
    fun releaseInputs() {
        pad.release()
        if (isLoaded) EdenNative.input(0, 0, 0, 0, 0, 0, 0, 0)
    }

    /** [x] and [y] are fractions of the game surface. */
    fun sendTouch(
        fingerId: Int,
        x: Float,
        y: Float,
        action: Int,
    ) {
        if (!isLoaded) return
        val hostAction =
            when (action) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> 0
                MotionEvent.ACTION_MOVE -> 1
                MotionEvent.ACTION_CANCEL -> 3
                else -> 2
            }
        EdenNative.touch(0, fingerId, hostAction, x, y)
    }
}
