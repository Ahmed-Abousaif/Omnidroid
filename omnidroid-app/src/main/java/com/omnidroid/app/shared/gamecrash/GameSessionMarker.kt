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
        /** Time on screen up to [notedAt]. */
        val playedMs: Long = 0L,
        /** When the game last came to the front or left it. */
        val notedAt: Long = startedAt,
        val inFront: Boolean = false,
    ) : Serializable {
        /** Time on screen for a game whose process ended at [exitedAt], null if unknown, without saying so. */
        fun playedUntil(exitedAt: Long?): Long = playedMs + (lastSeen(exitedAt) - notedAt)

        /** When it was last on screen, which can be long before Android closed it. */
        fun lastSeen(exitedAt: Long?): Long = if (inFront && exitedAt != null) maxOf(notedAt, exitedAt) else notedAt
    }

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
        playedMs: Long = 0L,
    ) {
        write(context, Session(game, loadSave, startedAt, Process.myPid(), playedMs = playedMs))
    }

    /** What [game] had been played when Android closed its process, for bringing it back in a new one. */
    fun playedBefore(
        context: Context,
        game: Game,
    ): Long {
        val session = read(context)?.takeIf { it.game.id == game.id && it.pid != Process.myPid() } ?: return 0L
        return session.playedUntil(GameExit.known(context, session.pid)?.endedAt)
    }

    fun markAutosaveLoaded(context: Context) {
        current?.let { write(context, it.copy(autosaveLoaded = true)) }
    }

    /** Kept on file because a killed game can't report its own play time. */
    fun markPlayed(
        context: Context,
        playedMs: Long,
        running: Boolean,
    ) {
        val session = current ?: return
        write(context, session.copy(playedMs = playedMs, notedAt = System.currentTimeMillis(), inFront = running))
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
        current = null
        file(context).delete()
    }

    /** Returns the interrupted session, if any, and forgets it. */
    @Synchronized
    fun take(context: Context): Session? = read(context).also { file(context).delete() }

    private fun read(context: Context): Session? {
        val file = file(context)
        if (!file.exists()) return null
        return runCatching { ObjectInputStream(file.inputStream().buffered()).use { it.readObject() as Session } }
            .onFailure { Timber.w(it, "Unable to read the interrupted game") }
            .getOrNull()
    }

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)
}
