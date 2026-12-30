package com.dinkcam.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PendingUploadDao {

    @Query("SELECT * FROM pending_uploads ORDER BY createdAtEpochMs DESC")
    fun observeAll(): Flow<List<PendingUploadEntity>>

    @Query("SELECT * FROM pending_uploads WHERE status != 'UPLOADING' ORDER BY createdAtEpochMs ASC")
    suspend fun getRetryableUploads(): List<PendingUploadEntity>

    @Query("SELECT * FROM pending_uploads WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PendingUploadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PendingUploadEntity)

    @Query("UPDATE pending_uploads SET status = :status, progressPercent = :progress, statusMessage = :message, lastError = :error WHERE id = :id")
    suspend fun updateProgress(
        id: String,
        status: String,
        progress: Int,
        message: String,
        error: String? = null
    )

    @Query("DELETE FROM pending_uploads WHERE id = :id")
    suspend fun deleteById(id: String)
}
