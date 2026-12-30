package com.dinkcam.app.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Lenient serializers for Laravel Eloquent JSON payloads (handles decimal strings, 0/1 booleans, etc.).
 */
object FlexibleDoubleSerializer : KSerializer<Double> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("FlexibleDouble", PrimitiveKind.DOUBLE)

    override fun deserialize(decoder: Decoder): Double {
        if (decoder is JsonDecoder) {
            val elem = decoder.decodeJsonElement()
            if (elem is JsonPrimitive) {
                return elem.doubleOrNull ?: elem.content.toDoubleOrNull() ?: 0.0
            }
        }
        return runCatching { decoder.decodeDouble() }.getOrDefault(0.0)
    }

    override fun serialize(encoder: Encoder, value: Double) {
        encoder.encodeDouble(value)
    }
}

object FlexibleBooleanSerializer : KSerializer<Boolean> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("FlexibleBoolean", PrimitiveKind.BOOLEAN)

    override fun deserialize(decoder: Decoder): Boolean {
        if (decoder is JsonDecoder) {
            val elem = decoder.decodeJsonElement()
            if (elem is JsonPrimitive) {
                elem.booleanOrNull?.let { return it }
                elem.intOrNull?.let { return it != 0 }
                val lower = elem.content.trim().lowercase()
                return lower == "true" || lower == "1" || lower == "yes"
            }
        }
        return runCatching { decoder.decodeBoolean() }.getOrDefault(false)
    }

    override fun serialize(encoder: Encoder, value: Boolean) {
        encoder.encodeBoolean(value)
    }
}

const val MATCH_BUFFER_SECONDS = 30

enum class MatchPreset(
    val id: String,
    val label: String,
    val subtitle: String,
    val badgeText: String,
    val targetSec: Int,
    val totalSec: Int,
    val isLocked: Boolean
) {
    CONTINUOUS(
        id = "continuous",
        label = "Continuous",
        subtitle = "Manual stop enabled",
        badgeText = "+ Auto-Highlights",
        targetSec = 0,
        totalSec = 0,
        isLocked = false
    ),
    ONE_MIN(
        id = "1min",
        label = "1 Min Match",
        subtitle = "Total: 2m (with 30s buffers)",
        badgeText = "Locked Stop • Non-stoppable",
        targetSec = 60,
        totalSec = 120,
        isLocked = true
    ),
    TWO_MIN(
        id = "2min",
        label = "2 Min Match",
        subtitle = "Total: 3m (with 30s buffers)",
        badgeText = "Locked Stop • Non-stoppable",
        targetSec = 120,
        totalSec = 180,
        isLocked = true
    ),
    FIFTEEN_MIN(
        id = "15min",
        label = "15 Min Match",
        subtitle = "Total: 16m (with 30s buffers)",
        badgeText = "Locked Stop • Non-stoppable",
        targetSec = 900,
        totalSec = 960,
        isLocked = true
    );

    companion object {
        fun fromId(id: String?): MatchPreset =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: CONTINUOUS
    }
}

enum class RecordingPhase(val label: String) {
    WARM_UP_BUFFER("30s Warm-Up Buffer"),
    MATCH_ACTIVE("Match Active"),
    COOLDOWN_BUFFER("30s Cooldown Buffer");

    companion object {
        fun resolve(elapsedSec: Int, preset: MatchPreset): RecordingPhase {
            return when {
                elapsedSec < MATCH_BUFFER_SECONDS -> WARM_UP_BUFFER
                preset.totalSec > 0 && elapsedSec >= (preset.totalSec - MATCH_BUFFER_SECONDS) -> COOLDOWN_BUFFER
                else -> MATCH_ACTIVE
            }
        }
    }
}

@Serializable
data class CurrentUserPayload(
    val id: Int = 0,
    val name: String = "",
    val username: String? = null,
    val email: String = "",
    val role: String = "user",
    @SerialName("is_admin")
    @Serializable(with = FlexibleBooleanSerializer::class)
    val isAdmin: Boolean = false,
    @SerialName("mail_from_name")
    val mailFromName: String = "DinkCam",
    @SerialName("max_courts")
    val maxCourts: Int = 6,
    @SerialName("subscription_plan")
    val subscriptionPlan: String? = null,
    @SerialName("subscription_status")
    val subscriptionStatus: String? = null,
    @SerialName("subscription_ends_at")
    val subscriptionEndsAt: String? = null
)

@Serializable
data class SubscriptionNoticeInfo(
    val status: String = "INACTIVE",
    val reason: String = "An active subscription is required before you can use DinkCam.",
    val accountName: String = "",
    val accountEmail: String = "",
    val currentPlan: String = "No Active Plan",
    val expiredOn: String? = null
)

@Serializable
data class Court(
    val id: String = "",
    @SerialName("user_id")
    val userId: Int? = null,
    val name: String = "Court 1",
    val description: String? = null,
    @SerialName("camera_type")
    val cameraType: String = "local", // "local", "network", "rtsp"
    @SerialName("camera_name")
    val cameraName: String? = null,
    @SerialName("camera_ip")
    val cameraIp: String? = null,
    @SerialName("camera_port")
    val cameraPort: Int = 554,
    @SerialName("camera_rtsp_url")
    val cameraRtspUrl: String? = null,
    @SerialName("camera_snapshot_url")
    val cameraSnapshotUrl: String? = null,
    @SerialName("camera_username")
    val cameraUsername: String? = null,
    @SerialName("has_camera_password")
    @Serializable(with = FlexibleBooleanSerializer::class)
    val hasCameraPassword: Boolean = false,
    @SerialName("is_online")
    @Serializable(with = FlexibleBooleanSerializer::class)
    val isOnline: Boolean = true,
    @SerialName("last_seen_at")
    val lastSeenAt: String? = null
) {
    val isLocalCamera: Boolean
        get() = cameraType.equals("local", ignoreCase = true)
}

@Serializable
data class HighlightBookmark(
    val id: String,
    val title: String,
    @SerialName("start_seconds")
    @Serializable(with = FlexibleDoubleSerializer::class)
    val startSeconds: Double,
    @SerialName("end_seconds")
    @Serializable(with = FlexibleDoubleSerializer::class)
    val endSeconds: Double,
    @SerialName("timestamp_seconds")
    @Serializable(with = FlexibleDoubleSerializer::class)
    val timestampSeconds: Double,
    @SerialName("detected_by")
    val detectedBy: String = "auto_smart", // "auto_smart" or "manual_tap"
    @SerialName("court_name")
    val courtName: String = ""
)

@Serializable
data class MatchHighlightDto(
    val id: String = "",
    @SerialName("recording_id")
    val recordingId: String? = null,
    @SerialName("court_name")
    val courtName: String? = null,
    val title: String = "Highlight Clip",
    @SerialName("timestamp_seconds")
    @Serializable(with = FlexibleDoubleSerializer::class)
    val timestampSeconds: Double = 0.0,
    @SerialName("start_seconds")
    @Serializable(with = FlexibleDoubleSerializer::class)
    val startSeconds: Double = 0.0,
    @SerialName("end_seconds")
    @Serializable(with = FlexibleDoubleSerializer::class)
    val endSeconds: Double = 30.0,
    @SerialName("detected_by")
    val detectedBy: String? = "auto_smart",
    @SerialName("highlight_recording_id")
    val highlightRecordingId: String? = null,
    @SerialName("gcs_url")
    val gcsUrl: String? = null,
    @SerialName("is_physically_cut")
    @Serializable(with = FlexibleBooleanSerializer::class)
    val isPhysicallyCut: Boolean = false
)

@Serializable
data class RecordingItem(
    val id: String = "",
    @SerialName("user_id")
    val userId: Int? = null,
    @SerialName("court_id")
    val courtId: String? = null,
    @SerialName("court_name")
    val courtName: String = "Court 1",
    @SerialName("camera_name")
    val cameraName: String? = null,
    @SerialName("preset_type")
    val presetType: String = "continuous",
    val title: String? = null,
    @SerialName("start_time")
    val startTime: String? = null,
    @SerialName("end_time")
    val endTime: String? = null,
    @SerialName("duration_seconds")
    val durationSeconds: Int = 0,
    @SerialName("buffer_start_seconds")
    val bufferStartSeconds: Int = 30,
    @SerialName("buffer_end_seconds")
    val bufferEndSeconds: Int = 30,
    @SerialName("local_video_path")
    val localVideoPath: String? = null,
    @SerialName("local_video_url")
    val localVideoUrl: String? = null,
    @SerialName("storage_disk")
    val storageDisk: String? = null,
    @SerialName("gcs_url")
    val gcsUrl: String? = null,
    @SerialName("gcs_object_path")
    val gcsObjectPath: String? = null,
    @SerialName("file_size_bytes")
    val fileSizeBytes: Long? = null,
    val status: String = "recorded",
    @SerialName("storage_provider")
    val storageProvider: String? = null,
    @SerialName("gdrive_file_id")
    val gdriveFileId: String? = null,
    @SerialName("gdrive_web_view_url")
    val gdriveWebViewUrl: String? = null,
    @SerialName("gdrive_download_url")
    val gdriveDownloadUrl: String? = null,
    @SerialName("is_highlight")
    @Serializable(with = FlexibleBooleanSerializer::class)
    val isHighlight: Boolean = false,
    @SerialName("is_physically_cut")
    @Serializable(with = FlexibleBooleanSerializer::class)
    val isPhysicallyCut: Boolean = false,
    @SerialName("parent_recording_id")
    val parentRecordingId: String? = null,
    @SerialName("highlight_start_seconds")
    val highlightStartSeconds: Double? = null,
    @SerialName("highlight_end_seconds")
    val highlightEndSeconds: Double? = null,
    @SerialName("error_message")
    val errorMessage: String? = null,
    @SerialName("recipient_email")
    val recipientEmail: String? = null,
    @SerialName("email_sent_at")
    val emailSentAt: String? = null,
    @SerialName("expires_at")
    val expiresAt: String? = null,
    @SerialName("created_at")
    val createdAt: String? = null,
    val highlights: List<MatchHighlightDto> = emptyList(),
    @SerialName("spliced_clips")
    val splicedClips: List<RecordingItem> = emptyList()
)

@Serializable
data class ActiveRtspRecording(
    @SerialName("user_id")
    val userId: Int? = null,
    @SerialName("court_id")
    val courtId: String = "",
    @SerialName("court_name")
    val courtName: String? = null,
    @SerialName("recording_id")
    val recordingId: String? = null,
    @SerialName("preset_type")
    val presetType: String = "continuous",
    @SerialName("recipient_email")
    val recipientEmail: String = "",
    @SerialName("started_at")
    val startedAt: Long = 0L,
    @SerialName("elapsed_seconds")
    val elapsedSeconds: Int = 0,
    val pid: Int = 0
)

@Serializable
data class RtspStreamInfo(
    @Serializable(with = FlexibleBooleanSerializer::class)
    val success: Boolean = false,
    @SerialName("hls_url")
    val hlsUrl: String? = null,
    @SerialName("direct_rtsp_url")
    val directRtspUrl: String? = null,
    @SerialName("is_direct_lan")
    @Serializable(with = FlexibleBooleanSerializer::class)
    val isDirectLan: Boolean = false,
    @SerialName("video_codec")
    val videoCodec: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    @Serializable(with = FlexibleDoubleSerializer::class)
    val fps: Double = 0.0,
    val message: String? = null
)

@Serializable
data class DiscoveredCamera(
    val ip: String,
    val port: Int = 554,
    val name: String? = null,
    val hardware: String? = null,
    val server: String? = null,
    @SerialName("rtsp_confirmed")
    @Serializable(with = FlexibleBooleanSerializer::class)
    val rtspConfirmed: Boolean = false,
    val protocols: List<String> = listOf("rtsp"),
    val label: String = "$ip:$port"
)

@Serializable
data class SubscriptionHistoryEntry(
    val id: Int = 0,
    @SerialName("user_id")
    val userId: Int = 0,
    @SerialName("plan_name")
    val planName: String = "",
    @Serializable(with = FlexibleDoubleSerializer::class)
    val amount: Double = 0.0,
    val currency: String = "PHP",
    val status: String = "active",
    @SerialName("payment_reference")
    val paymentReference: String? = null,
    @SerialName("starts_at")
    val startsAt: String? = null,
    @SerialName("ends_at")
    val endsAt: String? = null,
    val notes: String? = null
)

@Serializable
data class AdminUserAccount(
    val id: Int = 0,
    val name: String = "",
    val username: String? = null,
    val email: String = "",
    val role: String = "user",
    @SerialName("can_login")
    @Serializable(with = FlexibleBooleanSerializer::class)
    val canLogin: Boolean = false,
    @SerialName("mail_from_name")
    val mailFromName: String? = null,
    @SerialName("active_court_id")
    val activeCourtId: String? = null,
    @SerialName("max_courts")
    val maxCourts: Int = 6,
    @SerialName("subscription_plan")
    val subscriptionPlan: String? = null,
    @SerialName("subscription_status")
    val subscriptionStatus: String? = null,
    @SerialName("subscription_starts_at")
    val subscriptionStartsAt: String? = null,
    @SerialName("subscription_ends_at")
    val subscriptionEndsAt: String? = null,
    @SerialName("last_login_at")
    val lastLoginAt: String? = null,
    @SerialName("courts_count")
    val courtsCount: Int = 0,
    @SerialName("master_recordings_count")
    val masterRecordingsCount: Int = 0,
    @SerialName("highlight_clips_count")
    val highlightClipsCount: Int = 0,
    val subscriptions: List<SubscriptionHistoryEntry> = emptyList()
)

@Serializable
data class AdminDashboardStats(
    @SerialName("total_users")
    val totalUsers: Int = 0,
    @SerialName("active_subscribers")
    val activeSubscribers: Int = 0,
    @SerialName("pending_or_blocked")
    val pendingOrBlocked: Int = 0,
    @SerialName("expired_subscriptions")
    val expiredSubscriptions: Int = 0,
    @SerialName("expiring_soon")
    val expiringSoon: Int = 0,
    @SerialName("total_courts")
    val totalCourts: Int = 0,
    @SerialName("total_recordings")
    val totalRecordings: Int = 0
)

/**
 * Per-court live recording session state (supports multiple simultaneous court recordings).
 */
data class CourtRecordingSession(
    val courtId: String,
    val selectedPreset: MatchPreset = MatchPreset.CONTINUOUS,
    val isRecording: Boolean = false,
    val isStarting: Boolean = false,
    val isLocked: Boolean = false,
    val isRtspRecording: Boolean = false,
    val isDirectLanRtspRecording: Boolean = false,
    val startedAtElapsedRealtimeMs: Long? = null,
    val elapsedSeconds: Int = 0,
    val highlights: List<HighlightBookmark> = emptyList(),
    val lastAutoHighlightSec: Int = -100,
    val recipientEmail: String = ""
)
