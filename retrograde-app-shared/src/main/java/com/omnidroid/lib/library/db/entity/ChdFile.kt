package com.omnidroid.lib.library.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One scanned CHD. A child CHD holds only what differs from its parent, such as a translation. It is not
 * a game of its own: it is offered on its parent's game, and replaces that disc while [isEnabled].
 */
@Entity(
    tableName = "chd_files",
    indices = [
        Index("sha1"),
        Index("parentSha1"),
    ],
)
data class ChdFile(
    @PrimaryKey val fileUri: String,
    val fileName: String,
    /** Empty when the file is not a CHD that can be read. */
    val sha1: String,
    val parentSha1: String?,
    val fileSize: Long,
    val fileLastModified: Long,
    @ColumnInfo(defaultValue = "0") val isEnabled: Boolean = false,
    val lastIndexedAt: Long,
)
