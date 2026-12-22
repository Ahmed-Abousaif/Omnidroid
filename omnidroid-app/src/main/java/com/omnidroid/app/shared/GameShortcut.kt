package com.omnidroid.app.shared

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.scale
import coil.imageLoader
import coil.size.Size
import com.omnidroid.R
import com.omnidroid.app.mobile.feature.main.MainActivity
import com.omnidroid.app.shared.covers.CoverUtils
import com.omnidroid.lib.library.db.entity.Game

/** A home screen icon that starts a game. */
object GameShortcut {
    /** Launchers shape adaptive icons themselves, and may cut off all but the middle 72 of 108 parts. */
    private const val ICON_SIZE = 432

    fun id(gameId: Int) = "game-$gameId"

    fun isSupported(context: Context) = ShortcutManagerCompat.isRequestPinShortcutSupported(context)

    /** Asks the launcher, which asks the player. Returns false when it can't. */
    suspend fun add(
        context: Context,
        game: Game,
    ): Boolean {
        val shortcut =
            ShortcutInfoCompat
                .Builder(context, id(game.id))
                .setShortLabel(game.displayName)
                .setIcon(icon(context, game))
                .setIntent(MainActivity.playIntent(context, game.id, loadSave = true).setAction(Intent.ACTION_VIEW))
                .build()
        return ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
    }

    private suspend fun icon(
        context: Context,
        game: Game,
    ): IconCompat {
        val request =
            CoverUtils
                .coverRequest(context, game, size = Size(ICON_SIZE, ICON_SIZE))
                .newBuilder()
                .allowHardware(false)
                .build()
        val cover =
            context.imageLoader
                .execute(request)
                .drawable
                ?.toBitmap()
                ?: return IconCompat.createWithResource(context, R.mipmap.omnidroid_launcher)
        return IconCompat.createWithAdaptiveBitmap(squareIcon(cover))
    }

    /** Fills a square with the middle of the cover. */
    internal fun squareIcon(cover: Bitmap): Bitmap {
        val side = minOf(cover.width, cover.height)
        val square = Bitmap.createBitmap(cover, (cover.width - side) / 2, (cover.height - side) / 2, side, side)
        return square.scale(ICON_SIZE, ICON_SIZE)
    }
}
