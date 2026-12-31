package com.omnidroid.lib.library.db.dao

import androidx.room.Transaction
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import com.omnidroid.lib.library.db.entity.DataFile

@Dao
interface DataFileDao {
    @Query("SELECT * FROM datafiles where gameId = :gameId")
    fun selectDataFilesForGame(gameId: Int): List<DataFile>

    @Query("SELECT * FROM datafiles")
    fun selectAll(): List<DataFile>

    @Query("SELECT * FROM datafiles WHERE gameId != :gameId")
    fun selectForOtherGames(gameId: Int): List<DataFile>

    @Query("SELECT * FROM datafiles WHERE lastIndexedAt < :lastIndexedAt")
    fun selectByLastIndexedAtLessThan(lastIndexedAt: Long): List<DataFile>

    @Insert
    fun insert(dataFile: DataFile)

    @Insert
    fun insert(dataFiles: List<DataFile>)

    @Delete
    fun delete(dataFiles: List<DataFile>)

    @Query("DELETE FROM datafiles WHERE gameId = :gameId")
    fun deleteForGame(gameId: Int)

    /** Stores [dataFiles] as the only companions of the game. */
    @Transaction
    fun replaceForGame(
        gameId: Int,
        dataFiles: List<DataFile>,
    ) {
        deleteForGame(gameId)
        if (dataFiles.isNotEmpty()) insert(dataFiles)
    }
}
