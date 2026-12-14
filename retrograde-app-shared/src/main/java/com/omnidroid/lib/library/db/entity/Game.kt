/*
 * Game.kt
 *
 * Copyright (C) 2017 Retrograde Project
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package com.omnidroid.lib.library.db.entity

import androidx.recyclerview.widget.DiffUtil
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Ignore
import androidx.room.Index
import androidx.room.PrimaryKey
import java.io.Serializable

@Entity(
    tableName = "games",
    indices = [
        Index("id", unique = true),
        Index("fileUri", unique = true),
        Index("title"),
        Index("systemId"),
        Index("lastIndexedAt"),
        Index("lastPlayedAt"),
        Index("isFavorite"),
    ],
)
data class Game(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val fileName: String,
    val fileUri: String,
    val title: String,
    val systemId: String,
    val developer: String?,
    val coverFrontUrl: String?,
    val lastIndexedAt: Long,
    val lastPlayedAt: Long? = null,
    val isFavorite: Boolean = false,
    val customCoverPath: String? = null,
    val customName: String? = null,
    val fileSize: Long? = null,
    val fileLastModified: Long? = null,
    val isAvailable: Boolean = true,
    val partialHash: String? = null,
    @ColumnInfo(defaultValue = "0") val isManualMatch: Boolean = false,
    @ColumnInfo(defaultValue = "'user'") val customCoverOrigin: String = "user",
    /** The player took this game out of the library. Its file stays, so scans must not bring it back. */
    @ColumnInfo(defaultValue = "0") val isHidden: Boolean = false,
) : Serializable {
    @get:Ignore
    val displayName: String
        get() = customName?.trim()?.takeIf { it.isNotEmpty() } ?: title

    companion object {
        val DIFF_CALLBACK =
            object : DiffUtil.ItemCallback<Game>() {
                override fun areItemsTheSame(
                    oldItem: Game,
                    newItem: Game,
                ): Boolean = oldItem.id == newItem.id

                override fun areContentsTheSame(
                    oldItem: Game,
                    newItem: Game,
                ): Boolean = oldItem == newItem
            }
    }
}
