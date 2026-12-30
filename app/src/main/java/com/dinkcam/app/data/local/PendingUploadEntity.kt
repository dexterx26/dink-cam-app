package com.dinkcam.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "pending_uploads")
data class PendingUploadEntity(
    @PrimaryKey
    val id: String,
    val courtId: String,
    val courtName: String,
    val localFilePath: String,
    val fileSizeBytes: Long,
    val presetType: String,
    val durationSeconds: Int,
    val bufferStartSeconds: Int = 30,
    val bufferEndSeconds: Int = 30,
    val recipientEmail: String = "",
    val highlightsJson: String = "[]",
    val status: String = STATUS_QUEUED, // QUEUED, UPLOADING, FAILED
    val progressPercent: Int = 0,
    val statusMessage: String = "Queued for cloud upload",
    val lastError: String? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis()
) {
    companion object {
        const val STATUS_QUEUED = "QUEUED"
        const val STATUS_UPLOADING = "UPLOADING"
        const val STATUS_FAILED = "FAILED"
    }
}
