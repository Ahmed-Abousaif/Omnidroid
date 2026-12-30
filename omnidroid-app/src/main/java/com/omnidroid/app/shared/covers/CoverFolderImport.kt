package com.omnidroid.app.shared.covers

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.omnidroid.app.OmnidroidApplication
import com.omnidroid.lib.library.db.dao.GameDao
import com.omnidroid.lib.library.db.entity.Game
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Sets covers from a folder of images named after the game files, such as RetroArch box art.
 * Covers set or matched by hand are kept.
 */
object CoverFolderImport {
    private val imageTypes = setOf("jpg", "jpeg", "png", "webp")

    /** RetroArch writes these characters as '_' in its thumbnail names. */
    private val retroArchReplaced = Regex("""[&*/:`"<>?\\|]""")

    /** The games [com.omnidroid.lib.library.db.dao.CatalogDao.automaticGameIds] picks covers for. */
    internal fun needsCover(game: Game): Boolean =
        !game.isManualMatch && (game.customCoverPath == null || game.customCoverOrigin == "embedded")

    private fun key(name: String): String = name.trim().lowercase().replace(retroArchReplaced, "_")

    /** Pairs each game with the image named after its file, with or without the file's extension. */
    internal fun match(
        imageNames: Collection<String>,
        games: List<Game>,
    ): Map<Game, String> {
        val byName = mutableMapOf<String, String>()
        imageNames
            .filter { it.substringAfterLast('.', "").lowercase() in imageTypes }
            .sorted()
            .forEach { byName.putIfAbsent(key(it.substringBeforeLast('.')), it) }
        return games
            .mapNotNull { game ->
                // A game read from an archive is named by its entry, which may sit in a folder, and
                // its URI names the archive.
                listOfNotNull(game.fileName, Uri.parse(game.fileUri).lastPathSegment)
                    .map { it.substringAfterLast('/').substringAfterLast('\\') }
                    .filter { it.isNotBlank() }
                    .firstNotNullOfOrNull { byName[key(it)] ?: byName[key(it.substringBeforeLast('.'))] }
                    ?.let { game to it }
            }.toMap()
    }

    /** Returns how many games got a cover. */
    suspend fun run(
        context: Context,
        folder: Uri,
    ): Int =
        withContext(Dispatchers.IO) {
            val application = context.applicationContext as OmnidroidApplication
            val dao = application.retrogradeDb.gameDao()
            val images = images(application, folder)
            val matches = match(images.keys, dao.selectAll().filter(::needsCover))
            save(dao, matches.mapValues { images.getValue(it.value) }, CustomCoverManager(application)::saveCustomCover)
        }

    /** Saves each game's cover with [saveCover] and returns how many games got one. */
    internal suspend fun save(
        dao: GameDao,
        covers: Map<Game, Uri>,
        saveCover: suspend (gameId: Int, image: Uri) -> String,
    ): Int {
        var count = 0
        covers.forEach { (game, image) ->
            try {
                // The player may have set a cover by hand, or removed the game, since the games were read.
                if (dao.selectById(game.id)?.let(::needsCover) != true) return@forEach
                count += dao.setCoverIfAutomatic(game.id, saveCover(game.id, image))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Timber.w(failure, "Could not use $image as a cover")
            }
        }
        return count
    }

    /** Files directly in [folder] by name, read in one query instead of one per file. */
    private fun images(
        context: Context,
        folder: Uri,
    ): Map<String, Uri> {
        val images = mutableMapOf<String, Uri>()
        try {
            val root = DocumentsContract.getTreeDocumentId(folder)
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, root)
            val projection =
                arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
            val cursor = context.contentResolver.query(children, projection, null, null, null) ?: return images
            cursor.use {
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    if (cursor.getString(2) != Document.MIME_TYPE_DIR) {
                        images[name] = DocumentsContract.buildDocumentUriUsingTree(folder, id)
                    }
                }
            }
        } catch (failure: Exception) {
            Timber.w(failure, "Could not list $folder")
        }
        return images
    }
}
