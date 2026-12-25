package com.omnidroid.lib.core

import android.content.Context
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import com.omnidroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.OverlappingFileLockException

class CoreAssetsException(
    val coreID: CoreID,
    cause: Throwable,
) : IOException(
        "Could not install ${coreID.coreDisplayName} support files. Check your connection and retry in Consoles.",
        cause,
    )

object CoreAssets {
    private val changes = MutableStateFlow(0)
    val revision = changes.asStateFlow()

    fun hasAssets(coreID: CoreID): Boolean =
        assetCore(coreID) in
            setOf(
                CoreID.GENESIS_PLUS_GX,
                CoreID.PPSSPP,
                CoreID.ARMSX2,
                CoreID.DOLPHIN,
                CoreID.CEMU,
                CoreID.YABASANSHIRO,
                CoreID.GEARCOLECO,
                CoreID.GEARGRAFX,
                CoreID.FMSX,
                CoreID.FCEUMM,
                CoreID.FBNEO,
            )

    internal fun assetCore(coreID: CoreID): CoreID =
        when (coreID) {
            CoreID.PICODRIVE -> CoreID.GENESIS_PLUS_GX
            CoreID.MEDNAFEN_PCE_FAST -> CoreID.GEARGRAFX
            else -> coreID
        }

    suspend fun isReady(
        context: Context,
        coreID: CoreID,
    ): Boolean =
        withContext(Dispatchers.IO) {
            CoreID.getAssetManager(coreID).isReady(DirectoriesManager(context.applicationContext))
        }

    suspend fun install(
        context: Context,
        coreIDs: List<CoreID>,
        api: CoreUpdater.CoreManagerApi,
        directories: DirectoriesManager,
        force: Boolean = false,
    ) {
        val preferences = SharedPreferencesHelper.getSharedPreferences(context.applicationContext)
        try {
            coreIDs.distinctBy(::assetCore).filter(::hasAssets).forEach { core ->
                try {
                    withLock(directories, core) {
                        val manager = CoreID.getAssetManager(core)
                        retryAssetInstall {
                            manager.retrieveAssetsIfNeeded(api, directories, preferences, force)
                            if (!manager.isReady(directories)) throw IOException("Support files are incomplete")
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    throw CoreAssetsException(core, error)
                }
            }
        } finally {
            changes.update { it + 1 }
        }
    }

    suspend fun remove(
        context: Context,
        coreIDs: List<CoreID>,
        directories: DirectoriesManager,
    ) {
        val preferences = SharedPreferencesHelper.getSharedPreferences(context.applicationContext)
        try {
            coreIDs.distinctBy(::assetCore).filter(::hasAssets).forEach { core ->
                withLock(directories, core) { CoreID.getAssetManager(core).clearAssets(directories, preferences) }
            }
        } finally {
            changes.update { it + 1 }
        }
    }

    internal suspend fun withLock(
        directories: DirectoriesManager,
        core: CoreID,
        block: suspend () -> Unit,
    ) {
        withContext(Dispatchers.IO) {
            val lockFile = java.io.File(directories.getSystemDirectory(), ".${assetCore(core).coreName}-assets.lock")
            RandomAccessFile(lockFile, "rw").channel.use { channel ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val lock =
                        try {
                            channel.tryLock()
                        } catch (_: OverlappingFileLockException) {
                            null
                        }
                    if (lock != null) {
                        lock.use { block() }
                        break
                    }
                    delay(50)
                }
            }
        }
    }
}

internal suspend fun retryAssetInstall(
    attempts: Int = 3,
    block: suspend () -> Unit,
) {
    repeat(attempts) { attempt ->
        try {
            block()
            return
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IOException) {
            if (attempt == attempts - 1) throw error
            delay(500L * (attempt + 1))
        }
    }
}
