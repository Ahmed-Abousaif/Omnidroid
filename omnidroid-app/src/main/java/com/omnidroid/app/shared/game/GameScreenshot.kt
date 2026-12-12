package com.omnidroid.app.shared.game

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import com.omnidroid.lib.library.db.entity.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Saves pictures of a game where the player's gallery shows them, and shares them. */
object GameScreenshot {
    private const val FOLDER = "Omnidroid"
    private const val MIME_TYPE = "image/png"

    /** Before Android 10 the gallery needs a storage permission, so the picture can only be shared. */
    val savesToGallery get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    suspend fun save(
        context: Context,
        game: Game,
        picture: Bitmap,
    ): Uri =
        withContext(Dispatchers.IO) {
            val name = fileName(game.displayName, Date())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveToGallery(context, name, picture)
            } else {
                saveToCache(context, name, picture)
            }
        }

    fun shareIntent(uri: Uri): Intent =
        Intent.createChooser(
            Intent(Intent.ACTION_SEND)
                .setType(MIME_TYPE)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .apply { clipData = ClipData.newRawUri(null, uri) },
            null,
        )

    internal fun fileName(
        title: String,
        time: Date,
    ): String {
        val safeTitle = title.replace(Regex("""[^\p{L}\p{N} ._()-]"""), " ").replace(Regex(" +"), " ").trim().take(80)
        return "$safeTitle ${SimpleDateFormat("yyyy-MM-dd HH-mm-ss", Locale.US).format(time)}.png".trimStart()
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveToGallery(
        context: Context,
        name: String,
        picture: Bitmap,
    ): Uri {
        val resolver = context.contentResolver
        val values =
            ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, MIME_TYPE)
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$FOLDER")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        val uri =
            resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                ?: throw IOException("The gallery refused the picture")
        try {
            (resolver.openOutputStream(uri) ?: throw IOException("Cannot write the picture")).use(picture::writePng)
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        return uri
    }

    private fun saveToCache(
        context: Context,
        name: String,
        picture: Bitmap,
    ): Uri {
        val folder = File(context.cacheDir, "screenshots")
        folder.deleteRecursively()
        folder.mkdirs()
        val file = File(folder, name)
        file.outputStream().use(picture::writePng)
        return FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }
}

private fun Bitmap.writePng(output: OutputStream) {
    if (!compress(Bitmap.CompressFormat.PNG, 100, output)) throw IOException("Cannot encode the picture")
}
