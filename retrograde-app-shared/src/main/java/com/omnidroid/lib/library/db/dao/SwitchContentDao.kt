package com.omnidroid.lib.library.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.omnidroid.lib.library.db.entity.SwitchContentFile
import kotlinx.coroutines.flow.Flow

@Dao
interface SwitchContentDao {
    @Query("SELECT * FROM switch_content WHERE fileUri = :fileUri")
    fun selectByUri(fileUri: String): SwitchContentFile?

    @Query("SELECT * FROM switch_content")
    fun selectAll(): List<SwitchContentFile>

    @Upsert
    fun upsert(files: List<SwitchContentFile>)

    @Query("UPDATE switch_content SET lastIndexedAt = :lastIndexedAt WHERE fileUri IN (:fileUris)")
    fun touch(
        fileUris: List<String>,
        lastIndexedAt: Long,
    )

    @Query("DELETE FROM switch_content WHERE fileUri IN (:fileUris)")
    fun delete(fileUris: List<String>)

    @Query(
        "UPDATE switch_content SET titleId = :titleId, baseTitleId = :titleId " +
            "WHERE fileUri = :fileUri AND contentType = 0",
    )
    fun setBaseTitleId(
        fileUri: String,
        titleId: String,
    )

    @Query("UPDATE switch_content SET isEnabled = :enabled WHERE fileUri = :fileUri")
    fun setEnabled(
        fileUri: String,
        enabled: Boolean,
    )

    @Query(
        "SELECT * FROM switch_content WHERE contentType != 0 AND baseTitleId = :baseTitleId " +
            "ORDER BY contentType, version, fileName",
    )
    fun selectAddons(baseTitleId: String): List<SwitchContentFile>

    @Query("SELECT * FROM switch_content WHERE fileUri = :fileUri")
    fun observeByUri(fileUri: String): Flow<SwitchContentFile?>

    @Query(
        "SELECT * FROM switch_content WHERE contentType != 0 AND baseTitleId = :baseTitleId " +
            "ORDER BY contentType, version, fileName",
    )
    fun observeAddons(baseTitleId: String): Flow<List<SwitchContentFile>>
}
