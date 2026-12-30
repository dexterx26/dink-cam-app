package com.dinkcam.app.data.local

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.dinkcam.app.DinkCamApplication
import com.dinkcam.app.model.HighlightBookmark
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Background WorkManager worker that drains the offline match recording queue whenever network connectivity
 * is available, uploading via 8 MB chunks or Cloudflare R2 / S3 presigned URLs.
 */
class RecordingUploadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? DinkCamApplication ?: return Result.failure()
        val dao = app.database.pendingUploadDao()
        val api = app.apiClient

        val pendingList = dao.getRetryableUploads()
        if (pendingList.isEmpty()) {
            return Result.success()
        }

        var anyTransientFailure = false

        for (item in pendingList) {
            val file = File(item.localFilePath)
            if (!file.exists() || file.length() <= 0L) {
                dao.updateProgress(
                    id = item.id,
                    status = PendingUploadEntity.STATUS_FAILED,
                    progress = 0,
                    message = "Local video file not found",
                    error = "Recorded MP4 file was removed from device storage."
                )
                continue
            }

            val highlights = runCatching {
                api.json.decodeFromString(
                    ListSerializer(HighlightBookmark.serializer()),
                    item.highlightsJson
                )
            }.getOrDefault(emptyList())

            dao.updateProgress(
                id = item.id,
                status = PendingUploadEntity.STATUS_UPLOADING,
                progress = 5,
                message = "Starting cloud upload..."
            )

            var lastReportedPct = -1
            val outcomeResult = api.uploadRecordingCloudScale(
                videoFile = file,
                courtId = item.courtId,
                presetType = item.presetType,
                durationSeconds = item.durationSeconds,
                bufferStartSeconds = item.bufferStartSeconds,
                bufferEndSeconds = item.bufferEndSeconds,
                recipientEmail = item.recipientEmail,
                highlights = highlights
            ) { pct, msg ->
                if (pct != lastReportedPct) {
                    lastReportedPct = pct
                }
            }

            outcomeResult.fold(
                onSuccess = {
                    // Successfully uploaded & spliced/queued on server -> remove from offline queue & clean temp file
                    runCatching { file.delete() }
                    dao.deleteById(item.id)
                },
                onFailure = { err ->
                    anyTransientFailure = true
                    dao.updateProgress(
                        id = item.id,
                        status = PendingUploadEntity.STATUS_FAILED,
                        progress = 0,
                        message = "Waiting to retry upload",
                        error = err.message ?: "Network error during upload"
                    )
                }
            )
        }

        return if (anyTransientFailure) Result.retry() else Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "dinkcam_offline_recording_sync"

        fun enqueueSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<RecordingUploadWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                request
            )
        }
    }
}
