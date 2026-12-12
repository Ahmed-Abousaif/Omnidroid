package com.omnidroid.app.shared.gamecrash

import android.content.Context
import android.os.Process
import com.omnidroid.lib.library.db.entity.Game
import timber.log.Timber
import java.io.File
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.io.Serializable

/**
 * A file that exists while a game is running. The game process writes it on start and deletes it on
 * every orderly exit, so finding it after the process is gone means the game was cut short.
 */
object GameSessionMarker {
    data class Session(
        val game: Game,
        val loadSave: Boolean,
        val startedAt: Long,
        val pid: Int,
        /** The game was restored from its autosave, which could be what breaks it. */
        val autosaveLoaded: Boolean = false,
    ) : Serializable

    private const val FILE_NAME = "running_game"

    /** The game running in this process. */
    @Volatile
    var current: Session? = null
        private set

    fun write(
        context: Context,
        game: Game,
        loadSave: Boolean,
        startedAt: Long,
    ) {
        write(context, Session(game, loadSave, startedAt, Process.myPid()))
    }

    fun markAutosaveLoaded(context: Context) {
        current?.let { write(context, it.copy(autosaveLoaded = true)) }
    }

    private fun write(
        context: Context,
        session: Session,
    ) {
        current = session
        runCatching { ObjectOutputStream(file(context).outputStream().buffered()).use { it.writeObject(session) } }
            .onFailure { Timber.w(it, "Unable to mark the running game") }
    }

    fun clear(context: Context) {
        file(context).delete()
    }

    /** Returns the interrupted session, if any, and forgets it. */
    fun take(context: Context): Session? {
        val file = file(context)
        if (!file.exists()) return null
        val session =
            runCatching { ObjectInputStream(file.inputStream().buffered()).use { it.readObject() as Session } }
                .onFailure { Timber.w(it, "Unable to read the interrupted game") }
                .getOrNull()
        file.delete()
        return session
    }

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)
}
