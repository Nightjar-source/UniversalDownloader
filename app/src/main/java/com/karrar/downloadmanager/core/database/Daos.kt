package com.karrar.downloadmanager.core.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun findById(id: Long): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE state IN ('RESOLVING','DOWNLOADING','MERGING')")
    suspend fun findInterrupted(): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE sourceUrl = :url AND formatId = :formatId LIMIT 1")
    suspend fun findDuplicate(url: String, formatId: String): DownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: DownloadEntity): Long

    @Update
    suspend fun update(item: DownloadEntity)

    @Delete
    suspend fun delete(item: DownloadEntity)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM downloads")
    suspend fun clear()

    @Query("UPDATE downloads SET state = :state, errorCode = :error WHERE id = :id")
    suspend fun setState(id: Long, state: String, error: String?)
}

@Dao
interface LibraryDao {
    @Query("SELECT * FROM library ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<LibraryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: LibraryEntity): Long

    @Query("DELETE FROM library WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE library SET title = :title WHERE id = :id")
    suspend fun rename(id: Long, title: String)
}
