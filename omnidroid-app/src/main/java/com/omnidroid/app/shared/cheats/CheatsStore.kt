package com.omnidroid.app.shared.cheats

import android.util.AtomicFile
import com.omnidroid.lib.library.db.entity.Game
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/** Atomic per-ROM storage shared by the menu and game process. Failed reads never overwrite data. */
class CheatsStore(
    private val directory: File,
) {
    private val json = Json { ignoreUnknownKeys = true }

    private fun file(game: Game): AtomicFile {
        val identity = "${game.systemId}\n${game.fileUri}"
        val key =
            MessageDigest
                .getInstance("SHA-256")
                .digest(identity.toByteArray())
                .joinToString("") { "%02x".format(it) }
        return AtomicFile(File(directory, "$key.json"))
    }

    fun load(game: Game): List<Cheat> {
        val file = file(game)
        return synchronized(locks.getOrPut(file.baseFile.absolutePath) { Any() }) {
            if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return@synchronized emptyList()
            file.openRead().bufferedReader().use { json.decodeFromString<List<Cheat>>(it.readText()) }
        }
    }

    fun save(
        game: Game,
        cheats: List<Cheat>,
    ) {
        val file = file(game)
        synchronized(locks.getOrPut(file.baseFile.absolutePath) { Any() }) {
            check(directory.isDirectory || directory.mkdirs()) { "Cannot open cheat storage" }
            val stream = file.startWrite()
            try {
                stream.write(json.encodeToString(cheats).toByteArray())
                file.finishWrite(stream)
                changes.tryEmit(game.fileUri)
            } catch (error: Throwable) {
                file.failWrite(stream)
                throw error
            }
        }
    }

    companion object {
        private val locks = java.util.concurrent.ConcurrentHashMap<String, Any>()
        // The menu and emulator share :game; a save that finishes after menu dismissal is still applied.
        val changes =
            kotlinx.coroutines.flow.MutableSharedFlow<String>(
                extraBufferCapacity = 16,
                onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
            )
    }
}
