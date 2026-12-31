package com.omnidroid.lib.library.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.omnidroid.lib.library.db.entity.ChdFile
import kotlinx.coroutines.flow.Flow

@Dao
interface ChdFileDao {
    @Query("SELECT * FROM chd_files")
    fun selectAll(): List<ChdFile>

    @Query("SELECT * FROM chd_files")
    fun observeAll(): Flow<List<ChdFile>>

    @Upsert
    fun upsert(files: List<ChdFile>)

    @Query("UPDATE chd_files SET lastIndexedAt = :lastIndexedAt WHERE fileUri IN (:fileUris)")
    fun touch(
        fileUris: List<String>,
        lastIndexedAt: Long,
    )

    @Query("DELETE FROM chd_files WHERE fileUri IN (:fileUris)")
    fun delete(fileUris: List<String>)

    @Query("UPDATE chd_files SET isEnabled = :enabled WHERE fileUri IN (:fileUris)")
    fun setEnabled(
        fileUris: List<String>,
        enabled: Boolean,
    )

    /** Turns on [fileUri], or none, and turns off the rest of [family]: a disc can only be one of them. */
    @Transaction
    fun enableOnly(
        fileUri: String?,
        family: List<String>,
    ) {
        setEnabled(family, false)
        if (fileUri != null) setEnabled(listOf(fileUri), true)
    }
}
