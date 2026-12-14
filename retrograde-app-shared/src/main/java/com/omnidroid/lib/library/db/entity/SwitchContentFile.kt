package com.omnidroid.lib.library.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.omnidroid.lib.library.scan.SwitchContent

/**
 * One scanned Switch NSP or XCI. Base games also appear in `games`; updates and DLC live only here
 * and are attached to their base game by [baseTitleId] when it launches.
 */
@Entity(
    tableName = "switch_content",
    indices = [
        Index("baseTitleId"),
        Index("lastIndexedAt"),
    ],
)
data class SwitchContentFile(
    @PrimaryKey val fileUri: String,
    val fileName: String,
    /** A [SwitchContent.Kind] code. */
    val contentType: Int,
    val titleId: String?,
    val baseTitleId: String?,
    val version: Long?,
    val fileSize: Long,
    val fileLastModified: Long,
    @ColumnInfo(defaultValue = "1") val isEnabled: Boolean = true,
    val lastIndexedAt: Long,
) {
    val kind: SwitchContent.Kind
        get() = SwitchContent.Kind.fromCode(contentType)

    val isAddon: Boolean
        get() = kind != SwitchContent.Kind.BASE
}
