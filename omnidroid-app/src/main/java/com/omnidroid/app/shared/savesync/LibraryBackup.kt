package com.omnidroid.app.shared.savesync

import android.content.Context
import androidx.room.withTransaction
import com.omnidroid.app.mobile.feature.gamedetails.PlayTimeStore
import com.omnidroid.app.shared.covers.CustomCoverManager
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.db.entity.GameSession
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File
import java.io.InputStream

/**
 * What the player did with each game: favorites, names, covers, and play time.
 *
 * Games get new IDs on every installation, so entries are matched by console and file name. A restored
 * entry waits until a library scan finds its game, because a new installation starts without any.
 */
class LibraryBackup(
    private val context: Context,
    private val database: RetrogradeDatabase,
) {
    @Serializable
    data class Entry(
        val system: String,
        val fileName: String,
        val favorite: Boolean = false,
        val hidden: Boolean = false,
        val name: String? = null,
        val cover: String? = null,
        val match: Match? = null,
        val lastPlayedAt: Long? = null,
        val playTimeMs: Long = 0L,
        val sessions: List<Session> = emptyList(),
    )

    /** Details the player picked with Fix match. */
    @Serializable
    data class Match(
        val title: String,
        val developer: String? = null,
        val coverUrl: String? = null,
    )

    @Serializable
    data class Session(
        val durationMs: Long,
        val playedAt: Long,
        val xp: Long,
        val streak: Int,
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val playTime = PlayTimeStore(context)
    private val waiting = File(context.filesDir, "library-restore")
    private val waitingEntries = File(waiting, FILE_NAME)

    private fun entryOf(
        game: Game,
        sessions: List<GameSession>,
        cover: String?,
    ) = Entry(
        system = game.systemId,
        fileName = game.fileName,
        favorite = game.isFavorite,
        hidden = game.isHidden,
        name = game.customName,
        cover = cover,
        match = if (game.isManualMatch) Match(game.title, game.developer, game.coverFrontUrl) else null,
        lastPlayedAt = game.lastPlayedAt,
        playTimeMs = playTime.get(game.id),
        sessions = sessions.map { Session(it.durationMs, it.playedAt, it.xpEarned, it.streakDay) },
    )

    /** Keeps what the player did with [game], without its cover, for when its file comes back. */
    suspend fun keepForLater(game: Game) =
        waitingLock.withLock {
            val sessions = database.gameSessionDao().selectAll().filter { it.gameId == game.id }
            val entry = entryOf(game, sessions, cover = null)
            val others = readWaiting().filterNot { it.system == entry.system && it.fileName == entry.fileName }
            if (entry == Entry(game.systemId, game.fileName)) return@withLock
            waiting.mkdirs()
            waitingEntries.writeText(json.encodeToString(others + entry))
        }

    private fun readWaiting(): List<Entry> {
        if (!waitingEntries.exists()) return emptyList()
        return runCatching { json.decodeFromString<List<Entry>>(waitingEntries.readText()) }
            .onFailure { Timber.e(it, "The library in this backup cannot be read") }
            .getOrDefault(emptyList())
    }

    /** Calls [write] with every file to add to the backup. */
    suspend fun export(write: (path: String, open: () -> InputStream) -> Unit) {
        val sessions = database.gameSessionDao().selectAll().groupBy { it.gameId }
        val entries =
            database.gameDao().selectAll().mapNotNull { game ->
                val cover =
                    game.customCoverPath
                        ?.takeIf { game.customCoverOrigin == "user" }
                        ?.let { File(it.substringBefore('?')) }
                        ?.takeIf { it.isFile }
                val coverPath = cover?.let { "$COVERS/${game.id}.${it.extension.ifEmpty { "img" }}" }
                val entry = entryOf(game, sessions[game.id].orEmpty(), coverPath)
                if (entry == Entry(game.systemId, game.fileName)) return@mapNotNull null
                if (cover != null) write(entry.cover!!) { cover.inputStream() }
                entry
            }
        if (entries.isNotEmpty()) write(FILE_NAME) { json.encodeToString(entries).byteInputStream() }
    }

    /** Takes one file of a backup. Returns false when it is not part of the library. */
    fun accept(
        path: String,
        input: InputStream,
    ): Boolean {
        val target =
            when {
                path == FILE_NAME -> waitingEntries
                path.startsWith("$COVERS/") -> File(File(waiting, COVERS), path.substringAfterLast('/'))
                else -> return false
            }
        val kept = if (path == FILE_NAME) readWaiting() else emptyList()
        target.parentFile?.mkdirs()
        target.outputStream().use { input.copyTo(it) }
        if (kept.isNotEmpty()) {
            val restored = readWaiting()
            val known = restored.map { it.system to it.fileName }.toSet()
            val missing = kept.filterNot { (it.system to it.fileName) in known }
            waitingEntries.writeText(json.encodeToString(restored + missing))
        }
        return true
    }

    /** Applies the entries whose games are in the library, and keeps the rest for after the next scan. */
    suspend fun applyWaiting() = waitingLock.withLock { applyWaitingLocked() }

    private suspend fun applyWaitingLocked() {
        if (!waitingEntries.exists()) return
        val entries = readWaiting()
        val games = database.gameDao().selectAll().associateBy { it.systemId to it.fileName }
        val missing =
            entries.filter { entry ->
                val game = games[entry.system to entry.fileName] ?: return@filter true
                runCatching { apply(entry, game) }.onFailure { Timber.e(it, "Unable to restore ${entry.fileName}") }
                false
            }
        if (missing.isEmpty()) waiting.deleteRecursively() else waitingEntries.writeText(json.encodeToString(missing))
        if (entries.size > missing.size) Timber.i("Restored ${entries.size - missing.size} games; ${missing.size} wait for a scan")
    }

    /** Adds to what is already here, so importing the same backup twice changes nothing. */
    private suspend fun apply(
        entry: Entry,
        game: Game,
    ) {
        val cover = entry.cover?.let { File(File(waiting, COVERS), it.substringAfterLast('/')) }?.takeIf { it.isFile }
        val coverPath =
            if (cover != null && game.customCoverPath == null) {
                CustomCoverManager(context).saveFromBytes(game.id, cover.readBytes())
            } else {
                null
            }
        val match = entry.match?.takeUnless { game.isManualMatch }
        val written =
            database.withTransaction {
                val current = database.gameDao().selectById(game.id) ?: return@withTransaction false
                database.gameDao().update(
                    current.copy(
                        isFavorite = current.isFavorite || entry.favorite,
                        isHidden = current.isHidden || entry.hidden,
                        customName = current.customName ?: entry.name,
                        customCoverPath = coverPath ?: current.customCoverPath,
                        customCoverOrigin = if (coverPath != null) "user" else current.customCoverOrigin,
                        title = match?.title ?: current.title,
                        developer = if (match != null) match.developer else current.developer,
                        coverFrontUrl = if (match != null) match.coverUrl else current.coverFrontUrl,
                        isManualMatch = current.isManualMatch || match != null,
                        lastPlayedAt = listOfNotNull(current.lastPlayedAt, entry.lastPlayedAt).maxOrNull(),
                    ),
                )
                true
            }
        if (!written) return
        val known = database.gameSessionDao().selectEndTimes(game.id).toSet()
        entry.sessions.filterNot { it.playedAt in known }.forEach {
            database.gameSessionDao().insert(
                GameSession(
                    gameId = game.id,
                    durationMs = it.durationMs,
                    playedAt = it.playedAt,
                    xpEarned = it.xp,
                    streakDay = it.streak,
                ),
            )
        }
        playTime.add(game.id, entry.playTimeMs - playTime.get(game.id))
    }

    companion object {
        private const val FILE_NAME = "library.json"
        private const val COVERS = "covers"
        private val waitingLock = Mutex()
    }
}
