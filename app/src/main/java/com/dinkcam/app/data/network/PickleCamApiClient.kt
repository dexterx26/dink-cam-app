package com.dinkcam.app.data.network

import android.text.Html
import com.dinkcam.app.model.ActiveRtspRecording
import com.dinkcam.app.model.AdminDashboardStats
import com.dinkcam.app.model.AdminUserAccount
import com.dinkcam.app.model.Court
import com.dinkcam.app.model.CurrentUserPayload
import com.dinkcam.app.model.DiscoveredCamera
import com.dinkcam.app.model.HighlightBookmark
import com.dinkcam.app.model.RecordingItem
import com.dinkcam.app.model.RtspStreamInfo
import com.dinkcam.app.model.SubscriptionNoticeInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

sealed class BootstrapResult {
    data class Authenticated(
        val user: CurrentUserPayload,
        val courts: List<Court>,
        val settings: Map<String, String>,
        val recordings: List<RecordingItem>,
        val activeRtspRecordings: List<ActiveRtspRecording>,
        val ffmpegAvailable: Boolean
    ) : BootstrapResult()

    data class SubscriptionRequired(
        val info: SubscriptionNoticeInfo
    ) : BootstrapResult()

    data class Unauthenticated(
        val message: String? = null
    ) : BootstrapResult()

    data class Error(
        val message: String
    ) : BootstrapResult()
}

data class RecordingCompleteOutcome(
    val success: Boolean,
    val queued: Boolean = false,
    val recording: RecordingItem? = null,
    val cloudSuccess: Boolean = false,
    val cloudError: String? = null,
    val emailMessage: String? = null,
    val downloadsPageUrl: String? = null,
    val message: String? = null
)

/**
 * Full-featured HTTP client bridging the Native Android App to the PickleCam / DinkCam Laravel 12 Backend.
 * Works out-of-the-box against unmodified `picklecam-website` (both local XAMPP/Artisan and Laravel Cloud).
 */
class PickleCamApiClient(
    val cookieJar: PersistentCookieJar,
    initialBaseUrl: String
) {
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        encodeDefaults = true
    }

    @Volatile
    var baseUrl: String = normalizeBaseUrl(initialBaseUrl)
        private set

    @Volatile
    private var csrfToken: String = ""

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    // Separate direct cloud upload client without Laravel cookies (for S3 / Cloudflare R2 presigned PUT URLs)
    private val directUploadClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(300, TimeUnit.SECONDS)
        .build()

    fun updateBaseUrl(newUrl: String) {
        val cleaned = normalizeBaseUrl(newUrl)
        if (cleaned != baseUrl) {
            baseUrl = cleaned
            csrfToken = ""
        }
    }

    fun resolveUrl(pathOrUrl: String): String {
        if (pathOrUrl.startsWith("http://", ignoreCase = true) ||
            pathOrUrl.startsWith("https://", ignoreCase = true)
        ) {
            return pathOrUrl
        }
        return "$baseUrl/${pathOrUrl.trimStart('/')}"
    }

    private fun attachCsrfHeaders(builder: Request.Builder): Request.Builder {
        if (csrfToken.isNotBlank()) {
            builder.header("X-CSRF-TOKEN", csrfToken)
        }
        baseUrl.toHttpUrlOrNull()?.let { httpUrl ->
            cookieJar.getXsrfToken(httpUrl)?.takeIf { it.isNotBlank() }?.let { xsrf ->
                builder.header("X-XSRF-TOKEN", xsrf)
            }
        }
        return builder
    }

    private fun updateCsrfFromHtml(html: String) {
        val metaRegex = Regex("""<meta\s+name=["']csrf-token["']\s+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val match = metaRegex.find(html)
        if (match != null && match.groupValues[1].isNotBlank()) {
            csrfToken = match.groupValues[1]
        }
    }

    private suspend fun ensureCsrfToken() = withContext(Dispatchers.IO) {
        if (csrfToken.isNotBlank()) return@withContext
        val req = Request.Builder()
            .url(resolveUrl("/login"))
            .get()
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            val html = resp.body?.string().orEmpty()
            updateCsrfFromHtml(html)
        }
    }

    // ================= AUTHENTICATION & BOOTSTRAP =================

    suspend fun bootstrapSession(): BootstrapResult = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(resolveUrl("/"))
                .header("Accept", "text/html,application/xhtml+xml")
                .get()
                .build()

            okHttpClient.newCall(req).execute().use { resp ->
                val finalPath = resp.request.url.encodedPath
                val body = resp.body?.string().orEmpty()
                updateCsrfFromHtml(body)

                when {
                    finalPath.endsWith("/login") || resp.code == 401 -> {
                        BootstrapResult.Unauthenticated(extractHtmlErrors(body))
                    }
                    finalPath.endsWith("/subscription-status") -> {
                        BootstrapResult.SubscriptionRequired(parseSubscriptionStatusHtml(body))
                    }
                    resp.isSuccessful && body.contains("window.CURRENT_USER") -> {
                        parseHomeDashboardHtml(body)
                    }
                    else -> {
                        BootstrapResult.Error("Unexpected response from server (HTTP ${resp.code} at $finalPath). Check your DinkCam Server URL.")
                    }
                }
            }
        }.getOrElse { e ->
            BootstrapResult.Error(e.message ?: "Unable to connect to DinkCam server at $baseUrl")
        }
    }

    suspend fun login(
        identifier: String,
        password: String,
        remember: Boolean = true
    ): BootstrapResult = withContext(Dispatchers.IO) {
        runCatching {
            // 1. Fetch /login first to establish a fresh session cookie + CSRF token
            val getLoginReq = Request.Builder()
                .url(resolveUrl("/login"))
                .header("Accept", "text/html")
                .get()
                .build()

            okHttpClient.newCall(getLoginReq).execute().use { resp ->
                val html = resp.body?.string().orEmpty()
                updateCsrfFromHtml(html)
                val finalPath = resp.request.url.encodedPath
                if (!finalPath.endsWith("/login") && html.contains("window.CURRENT_USER")) {
                    return@runCatching parseHomeDashboardHtml(html)
                }
            }

            // 2. Submit POST /login form
            val formBuilder = FormBody.Builder()
                .add("_token", csrfToken)
                .add("auth_mode", "login")
                .add("login", identifier.trim())
                .add("password", password)
            if (remember) {
                formBuilder.add("remember", "1")
            }

            val postReq = attachCsrfHeaders(
                Request.Builder()
                    .url(resolveUrl("/login"))
                    .header("Accept", "text/html,application/xhtml+xml")
                    .header("Referer", resolveUrl("/login"))
                    .post(formBuilder.build())
            ).build()

            okHttpClient.newCall(postReq).execute().use { resp ->
                val finalPath = resp.request.url.encodedPath
                val html = resp.body?.string().orEmpty()
                updateCsrfFromHtml(html)

                when {
                    finalPath.endsWith("/login") -> {
                        val err = extractHtmlErrors(html)
                            ?: "Invalid username/email or password."
                        BootstrapResult.Unauthenticated(err)
                    }
                    finalPath.endsWith("/subscription-status") -> {
                        BootstrapResult.SubscriptionRequired(parseSubscriptionStatusHtml(html))
                    }
                    html.contains("window.CURRENT_USER") -> {
                        parseHomeDashboardHtml(html)
                    }
                    else -> {
                        // Fetch home explicitly if redirected elsewhere
                        bootstrapSession()
                    }
                }
            }
        }.getOrElse { e ->
            BootstrapResult.Error("Sign-in failed: ${e.message ?: "Network error"}")
        }
    }

    suspend fun register(
        name: String,
        username: String?,
        email: String,
        mailFromName: String?,
        password: String,
        passwordConfirmation: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            // Refresh CSRF token from /login
            val getReq = Request.Builder().url(resolveUrl("/login")).get().build()
            okHttpClient.newCall(getReq).execute().use { resp ->
                updateCsrfFromHtml(resp.body?.string().orEmpty())
            }

            val payload = buildJsonObject {
                put("name", name.trim())
                if (!username.isNullOrBlank()) put("username", username.trim())
                put("email", email.trim())
                if (!mailFromName.isNullOrBlank()) put("mail_from_name", mailFromName.trim())
                put("password", password)
                put("password_confirmation", passwordConfirmation)
            }

            val req = attachCsrfHeaders(
                Request.Builder()
                    .url(resolveUrl("/register"))
                    .header("Accept", "application/json")
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            ).build()

            okHttpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                updateCsrfFromHtml(raw)
                if (resp.code == 422) {
                    throw IllegalArgumentException(parseLaravelErrorJson(raw))
                }
                if (!resp.isSuccessful && resp.code !in 301..303) {
                    throw IllegalStateException(parseLaravelErrorJson(raw).ifBlank { "Registration failed (HTTP ${resp.code})" })
                }
                "Account registered! An administrator must enable your login and activate your subscription before you can sign in."
            }
        }
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        runCatching {
            ensureCsrfToken()
            val form = FormBody.Builder().add("_token", csrfToken).build()
            val req = attachCsrfHeaders(
                Request.Builder()
                    .url(resolveUrl("/logout"))
                    .post(form)
            ).build()
            okHttpClient.newCall(req).execute().close()
        }
        csrfToken = ""
        cookieJar.clearAll()
    }

    suspend fun sessionPing(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val req = attachCsrfHeaders(
                Request.Builder()
                    .url(resolveUrl("/api/session/ping"))
                    .header("Accept", "application/json")
                    .post("{}".toRequestBody(JSON_MEDIA_TYPE))
            ).build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use false
                val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                obj["csrf_token"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let {
                    csrfToken = it
                }
                obj["success"]?.jsonPrimitive?.booleanOrNull ?: true
            }
        }.getOrDefault(false)
    }

    suspend fun updatePassword(
        currentPassword: String,
        newPassword: String,
        confirmPassword: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureCsrfToken()
            val body = buildJsonObject {
                put("current_password", currentPassword)
                put("password", newPassword)
                put("password_confirmation", confirmPassword)
            }
            val obj = executeJsonRequest("/api/account/password", "POST", body)
            val ok = obj["success"]?.jsonPrimitive?.booleanOrNull ?: true
            val msg = obj["message"]?.jsonPrimitive?.contentOrNull ?: "Password updated."
            if (!ok) throw IllegalArgumentException(msg)
            msg
        }
    }

    // ================= COURTS & CAMERAS =================

    suspend fun getCourts(): Result<List<Court>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = attachCsrfHeaders(
                Request.Builder()
                    .url(resolveUrl("/api/courts"))
                    .header("Accept", "application/json")
                    .get()
            ).build()
            okHttpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException(parseLaravelErrorJson(raw))
                json.decodeFromString(ListSerializer(Court.serializer()), raw)
            }
        }
    }

    suspend fun saveCourt(
        courtId: String?,
        name: String,
        description: String?,
        cameraType: String,
        cameraIp: String?,
        cameraPort: Int,
        cameraRtspUrl: String?,
        cameraSnapshotUrl: String?,
        cameraUsername: String?,
        cameraPassword: String?
    ): Result<Court> = withContext(Dispatchers.IO) {
        runCatching {
            ensureCsrfToken()
            val payload = buildJsonObject {
                put("name", name.trim())
                put("description", description?.trim().orEmpty())
                put("camera_type", cameraType)
                put("camera_name", "${name.trim()} Camera")
                put("camera_ip", cameraIp?.trim().orEmpty())
                put("camera_port", if (cameraType == "local") 0 else cameraPort)
                put("camera_rtsp_url", cameraRtspUrl?.trim().orEmpty())
                put("camera_snapshot_url", cameraSnapshotUrl?.trim().orEmpty())
                put("camera_username", cameraUsername?.trim().orEmpty())
                if (!cameraPassword.isNullOrEmpty()) {
                    put("camera_password", cameraPassword)
                }
            }
            val endpoint = if (courtId.isNullOrBlank()) "/api/courts" else "/api/courts/$courtId"
            val method = if (courtId.isNullOrBlank()) "POST" else "PUT"
            val obj = executeJsonRequest(endpoint, method, payload)
            val courtElem = obj["court"]
                ?: throw IllegalStateException(obj["message"]?.jsonPrimitive?.contentOrNull ?: "Could not save court")
            json.decodeFromJsonElement(Court.serializer(), courtElem)
        }
    }

    suspend fun deleteCourt(courtId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            ensureCsrfToken()
            executeJsonRequest("/api/courts/$courtId", "DELETE", null)
            Unit
        }
    }

    suspend fun discoverServerCameras(): List<DiscoveredCamera> = withContext(Dispatchers.IO) {
        runCatching {
            val req = attachCsrfHeaders(
                Request.Builder()
                    .url(resolveUrl("/api/courts/discover-cameras"))
                    .header("Accept", "application/json")
                    .get()
            ).build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val arr = obj["cameras"] ?: return@use emptyList()
                json.decodeFromJsonElement(ListSerializer(DiscoveredCamera.serializer()), arr)
            }
        }.getOrDefault(emptyList())
    }

    suspend fun testCameraConnection(
        courtId: String?,
        ip: String?,
        port: Int,
        rtspUrl: String?,
        snapshotUrl: String?,
        username: String?,
        password: String?
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureCsrfToken()
            val payload = buildJsonObject {
                if (!courtId.isNullOrBlank()) put("court_id", courtId)
                if (!ip.isNullOrBlank()) put("ip", ip.trim())
                put("port", port)
                if (!rtspUrl.isNullOrBlank()) put("rtsp_url", rtspUrl.trim())
                if (!snapshotUrl.isNullOrBlank()) put("snapshot_url", snapshotUrl.trim())
                if (!username.isNullOrBlank()) put("username", username.trim())
                if (!password.isNullOrBlank()) put("password", password)
            }
            val obj = executeJsonRequest("/api/courts/test-camera", "POST", payload)
            val ok = obj["success"]?.jsonPrimitive?.booleanOrNull ?: false
            val msg = obj["message"]?.jsonPrimitive?.contentOrNull ?: if (ok) "Camera online!" else "Camera unreachable"
            if (!ok) throw IllegalStateException(msg)
            msg
        }
    }

    /**
     * Retrieves the owner's full unmasked RTSP connection URL for Direct Wi-Fi LAN RTSP mode.
     */
    suspend fun getCourtRtspConnection(courtId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = attachCsrfHeaders(
                Request.Builder()
                    .url(resolveUrl("/api/courts/$courtId/rtsp-connection"))
                    .header("Accept", "application/json")
                    .get()
            ).build()
            okHttpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException(parseLaravelErrorJson(raw).ifBlank { "Unable to fetch RTSP connection details" })
                }
                val obj = json.parseToJsonElement(raw).jsonObject
                val rtspUrl = obj["rtsp_url"]?.jsonPrimitive?.contentOrNull
                if (rtspUrl.isNullOrBlank()) {
                    throw IllegalStateException(obj["message"]?.jsonPrimitive?.contentOrNull ?: "No RTSP URL configured")
                }
                rtspUrl
            }
        }
    }

    suspend fun startRtspLiveStream(courtId: String): Result<RtspStreamInfo> = withContext(Dispatchers.IO) {
        runCatching {
            ensureCsrfToken()
            val req = attachCsrfHeaders(
                Request.Builder()
                    .url(resolveUrl("/api/courts/$courtId/stream/start"))
                    .header("Accept", "application/json")
                    .post("{}".toRequestBody(JSON_MEDIA_TYPE))
            ).build()
            okHttpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val info = runCatching { json.decodeFromString(RtspStreamInfo.serializer(), raw) }
                    .getOrNull()
                if (!resp.isSuccessful || info == null || !info.success || info.hlsUrl.isNullOrBlank()) {
                    throw IllegalStateException(info?.message ?: parseLaravelErrorJson(raw).ifBlank { "Unable to start RTSP stream" })
                }
                info
            }
        }
    }

    suspend fun heartbeatRtspStream(courtId: String) = withContext(Dispatchers.IO) {
        runCatching {
            val req = attachCsrfHeaders(
                Request.Builder()
                    .url(resolveUrl("/api/courts/$courtId/stream/heartbeat"))
                    .header("Accept", "application/json")
                    .post("{}".toRequestBody(JSON_MEDIA_TYPE))
            ).build()
            okHttpClient.newCall(req).execute().close()
        }
    }

    suspend fun stopRtspLiveStream(courtId: String) = withContext(Dispatchers.IO) {
        runCatching {
            val req = attachCsrfHeaders(
                Request.Builder()
                    .url(resolveUrl("/api/courts/$courtId/stream/stop"))
                    .header("Accept", "application/json")
                    .post("{}".toRequestBody(JSON_MEDIA_TYPE))
            ).build()
            okHttpClient.newCall(req).execute().close()
        }
    }

    // ================= RECORDINGS, RTSP RECORDING & CLOUD-SCALE UPLOAD =================

    suspend fun getRecordings(
        courtId: String = "all",
        filterType: String = "all"
    ): Result<Pair<List<RecordingItem>, Boolean>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = attachCsrfHeaders(
                Request.Builder()
                    .url(resolveUrl("/api/recordings?court_id=$courtId&type=$filterType"))
                    .header("Accept", "application/json")
                    .get()
            ).build()
            okHttpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException(parseLaravelErrorJson(raw))
                val obj = json.parseToJsonElement(raw).jsonObject
                val recs = obj["recordings"]?.let {
                    json.decodeFromJsonElement(ListSerializer(RecordingItem.serializer()), it)
                } ?: emptyList()
                val ffmpeg = obj["ffmpeg_available"]?.jsonPrimitive?.booleanOrNull ?: false
                recs to ffmpeg
            }
        }
    }

    suspend fun getActiveRtspRecordings(): List<ActiveRtspRecording> = withContext(Dispatchers.IO) {
        runCatching {
            val req = attachCsrfHeaders(
                Request.Builder()
                    .url(resolveUrl("/api/recordings/rtsp/active"))
                    .header("Accept", "application/json")
                    .get()
            ).build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                obj["recordings"]?.let {
                    json.decodeFromJsonElement(ListSerializer(ActiveRtspRecording.serializer()), it)
                } ?: emptyList()
            }
        }.getOrDefault(emptyList())
    }

    suspend fun startRtspRecording(
        courtId: String,
        presetType: String,
        recipientEmail: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureCsrfToken()
            val payload = buildJsonObject {
                put("court_id", courtId)
                put("preset_type", presetType)
                put("recipient_email", recipientEmail.trim())
            }
            val obj = executeJsonRequest("/api/recordings/rtsp/start", "POST", payload)
            obj["recording_id"]?.jsonPrimitive?.contentOrNull ?: ""
        }
    }

    suspend fun stopRtspRecording(
        courtId: String,
        durationSeconds: Int,
        bufferStartSeconds: Int,
        bufferEndSeconds: Int,
        highlights: List<HighlightBookmark>,
        recipientEmail: String
    ): Result<RecordingCompleteOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            ensureCsrfToken()
            val hlJsonElem = json.encodeToJsonElement(ListSerializer(HighlightBookmark.serializer()), highlights)
            val payload = buildJsonObject {
                put("court_id", courtId)
                put("duration_seconds", durationSeconds)
                put("buffer_start_seconds", bufferStartSeconds)
                put("buffer_end_seconds", bufferEndSeconds)
                put("recipient_email", recipientEmail.trim())
                put("highlights", hlJsonElem)
            }
            val obj = executeJsonRequest("/api/recordings/rtsp/stop", "POST", payload)
            parseRecordingCompleteOutcome(obj)
        }
    }

    /**
     * 3-Step Cloud-Scale Video Upload matching `RecordingController@initUpload`, `uploadChunk` / `s3_presigned`, and `completeUpload`.
     * Streams 8 MB slices directly from disk without loading the full MP4 into memory.
     */
    suspend fun uploadRecordingCloudScale(
        videoFile: File,
        courtId: String,
        presetType: String,
        durationSeconds: Int,
        bufferStartSeconds: Int,
        bufferEndSeconds: Int,
        recipientEmail: String,
        highlights: List<HighlightBookmark>,
        onProgress: (percent: Int, statusText: String) -> Unit
    ): Result<RecordingCompleteOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            require(videoFile.exists() && videoFile.length() > 0L) {
                "Local recorded video file is missing or empty."
            }

            ensureCsrfToken()
            val totalBytes = videoFile.length()
            val ext = videoFile.extension.lowercase().ifBlank { "mp4" }
            val contentType = if (ext == "webm") "video/webm" else "video/mp4"

            onProgress(5, "Initializing cloud upload...")

            // Step 1: POST /api/recordings/upload/init
            val initPayload = buildJsonObject {
                put("court_id", courtId)
                put("file_ext", ext)
                put("content_type", contentType)
                put("file_size", totalBytes)
            }
            val initObj = executeJsonRequest("/api/recordings/upload/init", "POST", initPayload)
            val uploadId = initObj["upload_id"]?.jsonPrimitive?.contentOrNull
                ?: throw IllegalStateException("Server did not return an upload_id")
            val mode = initObj["mode"]?.jsonPrimitive?.contentOrNull ?: "chunked"

            // Step 2A: Presigned S3 / Cloudflare R2 Direct Upload
            val uploadUrl = initObj["upload_url"]?.jsonPrimitive?.contentOrNull
            if (mode == "s3_presigned" && !uploadUrl.isNullOrBlank()) {
                val streamingBody = FileSliceRequestBody(
                    file = videoFile,
                    offset = 0L,
                    length = totalBytes,
                    mediaType = contentType.toMediaType()
                ) { sentBytes ->
                    val pct = (8 + ((sentBytes.toDouble() / totalBytes.toDouble()) * 78.0)).toInt().coerceIn(8, 86)
                    onProgress(pct, "Uploading directly to Cloud Storage ($pct%)...")
                }

                val putBuilder = Request.Builder()
                    .url(uploadUrl)
                    .put(streamingBody)

                val hdrObj = initObj["upload_headers"] as? JsonObject
                hdrObj?.forEach { (k, v) ->
                    if (!k.equals("host", ignoreCase = true)) {
                        val headerVal = when (v) {
                            is JsonPrimitive -> v.contentOrNull
                            else -> v.jsonArray.firstOrNull()?.jsonPrimitive?.contentOrNull
                        }
                        if (!headerVal.isNullOrBlank()) {
                            putBuilder.header(k, headerVal)
                        }
                    }
                }
                if (hdrObj == null || !hdrObj.keys.any { it.equals("Content-Type", true) }) {
                    putBuilder.header("Content-Type", contentType)
                }

                directUploadClient.newCall(putBuilder.build()).execute().use { putResp ->
                    if (!putResp.isSuccessful) {
                        throw IllegalStateException("Presigned cloud upload failed (HTTP ${putResp.code})")
                    }
                }
            } else {
                // Step 2B: Universal 8 MB Chunked Upload
                val chunkSize = (initObj["chunk_size"]?.jsonPrimitive?.longOrNull ?: 8_388_608L).coerceAtLeast(262_144L)
                val totalChunks = ((totalBytes + chunkSize - 1L) / chunkSize).toInt().coerceAtLeast(1)

                for (chunkIdx in 0 until totalChunks) {
                    val startOffset = chunkIdx.toLong() * chunkSize
                    val sliceLen = minOf(chunkSize, totalBytes - startOffset)

                    val chunkBody = FileSliceRequestBody(
                        file = videoFile,
                        offset = startOffset,
                        length = sliceLen,
                        mediaType = contentType.toMediaType()
                    ) { sliceSent ->
                        val overallSent = startOffset + sliceSent
                        val pct = (10 + ((overallSent.toDouble() / totalBytes.toDouble()) * 76.0)).toInt().coerceIn(10, 86)
                        onProgress(pct, "Uploading video part ${chunkIdx + 1} of $totalChunks ($pct%)...")
                    }

                    val multipart = MultipartBody.Builder()
                        .setType(MultipartBody.FORM)
                        .addFormDataPart("upload_id", uploadId)
                        .addFormDataPart("chunk_index", chunkIdx.toString())
                        .addFormDataPart("chunk", "chunk_$chunkIdx.$ext", chunkBody)
                        .build()

                    val chunkReq = attachCsrfHeaders(
                        Request.Builder()
                            .url(resolveUrl("/api/recordings/upload/chunk"))
                            .header("Accept", "application/json")
                            .post(multipart)
                    ).build()

                    okHttpClient.newCall(chunkReq).execute().use { chunkResp ->
                        val raw = chunkResp.body?.string().orEmpty()
                        if (!chunkResp.isSuccessful) {
                            throw IllegalStateException(parseLaravelErrorJson(raw).ifBlank {
                                "Failed uploading video chunk ${chunkIdx + 1} (HTTP ${chunkResp.code})"
                            })
                        }
                    }
                }
            }

            // Step 3: POST /api/recordings/upload/complete
            onProgress(90, "Finalizing highlights${if (recipientEmail.isNotBlank()) " & sending email" else ""}...")
            val hlJsonElem = json.encodeToJsonElement(ListSerializer(HighlightBookmark.serializer()), highlights)
            val completePayload = buildJsonObject {
                put("upload_id", uploadId)
                put("preset_type", presetType)
                put("duration_seconds", durationSeconds)
                put("buffer_start_seconds", bufferStartSeconds)
                put("buffer_end_seconds", bufferEndSeconds)
                put("recipient_email", recipientEmail.trim())
                put("highlights", hlJsonElem)
            }

            val completeObj = executeJsonRequest("/api/recordings/upload/complete", "POST", completePayload)
            onProgress(100, "Match saved!")
            parseRecordingCompleteOutcome(completeObj)
        }
    }

    suspend fun uploadToGoogleDrive(recordingId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureCsrfToken()
            val obj = executeJsonRequest("/api/recordings/$recordingId/upload-gdrive", "POST", null)
            val localDeleted = obj["result"]?.jsonObject?.get("local_deleted")?.jsonPrimitive?.booleanOrNull ?: false
            if (localDeleted) {
                "Video uploaded to Google Drive and temporary server copy was removed."
            } else {
                "Video uploaded to Google Drive successfully!"
            }
        }
    }

    suspend fun uploadToGcs(recordingId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureCsrfToken()
            val obj = executeJsonRequest("/api/recordings/$recordingId/upload-gcs", "POST", null)
            val path = obj["result"]?.jsonObject?.get("object_path")?.jsonPrimitive?.contentOrNull ?: "Google Cloud Storage"
            "Uploaded to $path"
        }
    }

    suspend fun sendRecordingEmail(recordingId: String, recipientEmail: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureCsrfToken()
                val payload = buildJsonObject {
                    put("email", recipientEmail.trim())
                }
                val obj = executeJsonRequest("/api/recordings/$recordingId/send-email", "POST", payload)
                obj["email_result"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                    ?: "Download links emailed successfully."
            }
        }

    suspend fun sliceHighlight(highlightId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            ensureCsrfToken()
            executeJsonRequest("/api/highlights/$highlightId/slice", "POST", null)
            Unit
        }
    }

    suspend fun deleteRecording(recordingId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            ensureCsrfToken()
            executeJsonRequest("/api/recordings/$recordingId", "DELETE", null)
            Unit
        }
    }

    // ================= SETTINGS (ROLE-BASED) =================

    suspend fun getSettings(): Result<Map<String, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = attachCsrfHeaders(
                Request.Builder()
                    .url(resolveUrl("/api/settings"))
                    .header("Accept", "application/json")
                    .get()
            ).build()
            okHttpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException(parseLaravelErrorJson(raw))
                jsonObjectToStringMap(json.parseToJsonElement(raw).jsonObject)
            }
        }
    }

    suspend fun saveSettings(settingsMap: Map<String, String>): Result<Map<String, String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureCsrfToken()
                val payload = buildJsonObject {
                    settingsMap.forEach { (k, v) -> put(k, v) }
                }
                val obj = executeJsonRequest("/api/settings", "POST", payload)
                val updated = obj["settings"]?.jsonObject?.let { jsonObjectToStringMap(it) } ?: settingsMap
                updated
            }
        }

    suspend fun testEmailSettings(
        testRecipientEmail: String,
        overrides: Map<String, String>
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureCsrfToken()
            val payload = buildJsonObject {
                put("test_email", testRecipientEmail.trim())
                overrides.forEach { (k, v) -> put(k, v) }
            }
            val obj = executeJsonRequest("/api/settings/test-email", "POST", payload)
            obj["message"]?.jsonPrimitive?.contentOrNull ?: "Test email sent!"
        }
    }

    suspend fun testGoogleDrive(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureCsrfToken()
            val obj = executeJsonRequest("/api/settings/test-gdrive", "POST", null)
            obj["message"]?.jsonPrimitive?.contentOrNull ?: "Google Drive connected!"
        }
    }

    suspend fun disconnectGoogleDrive(): Result<Map<String, String>> = withContext(Dispatchers.IO) {
        runCatching {
            ensureCsrfToken()
            val obj = executeJsonRequest("/api/settings/disconnect-gdrive", "POST", null)
            obj["settings"]?.jsonObject?.let { jsonObjectToStringMap(it) } ?: emptyMap()
        }
    }

    suspend fun testGcsSettings(payloadMap: Map<String, String>): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureCsrfToken()
                val payload = buildJsonObject {
                    payloadMap.forEach { (k, v) -> put(k, v) }
                }
                val obj = executeJsonRequest("/api/settings/test-gcs", "POST", payload)
                obj["message"]?.jsonPrimitive?.contentOrNull ?: "GCS connected!"
            }
        }

    suspend fun pruneExpiredNow(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureCsrfToken()
            val obj = executeJsonRequest("/api/settings/prune-expired", "POST", null)
            obj["message"]?.jsonPrimitive?.contentOrNull ?: "Expired videos purged."
        }
    }

    // ================= SUPER ADMIN USER & SUBSCRIPTION MANAGEMENT =================

    suspend fun getAdminDashboard(): Result<Pair<List<AdminUserAccount>, AdminDashboardStats>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = attachCsrfHeaders(
                    Request.Builder()
                        .url(resolveUrl("/api/admin/users"))
                        .header("Accept", "application/json")
                        .get()
                ).build()
                okHttpClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw IllegalStateException(parseLaravelErrorJson(raw))
                    val obj = json.parseToJsonElement(raw).jsonObject
                    val users = obj["users"]?.let {
                        json.decodeFromJsonElement(ListSerializer(AdminUserAccount.serializer()), it)
                    } ?: emptyList()
                    val stats = obj["stats"]?.let {
                        json.decodeFromJsonElement(AdminDashboardStats.serializer(), it)
                    } ?: AdminDashboardStats()
                    users to stats
                }
            }
        }

    suspend fun saveAdminUser(
        userId: Int?,
        name: String,
        username: String?,
        email: String,
        password: String?,
        mailFromName: String?,
        role: String,
        maxCourts: Int,
        canLogin: Boolean,
        subscriptionPlan: String?,
        subscriptionStatus: String?,
        subscriptionDays: Int?
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureCsrfToken()
            val isEdit = userId != null && userId > 0
            val payload = buildJsonObject {
                put("name", name.trim())
                if (!username.isNullOrBlank()) put("username", username.trim()) else put("username", JsonNull)
                put("email", email.trim())
                put("mail_from_name", mailFromName?.trim().orEmpty())
                put("role", role)
                put("max_courts", maxCourts)
                put("can_login", canLogin)
                if (!password.isNullOrBlank()) {
                    put("password", password)
                }
                if (!isEdit) {
                    put("subscription_plan", subscriptionPlan?.trim().orEmpty().ifBlank { "Monthly Plan" })
                    put("subscription_status", subscriptionStatus ?: "active")
                    put("subscription_days", subscriptionDays ?: 30)
                }
            }
            val path = if (isEdit) "/api/admin/users/$userId" else "/api/admin/users"
            val method = if (isEdit) "PUT" else "POST"
            val obj = executeJsonRequest(path, method, payload)
            obj["message"]?.jsonPrimitive?.contentOrNull ?: "Account saved."
        }
    }

    suspend fun toggleUserLogin(userId: Int, allow: Boolean): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureCsrfToken()
                val payload = buildJsonObject { put("can_login", allow) }
                val obj = executeJsonRequest("/api/admin/users/$userId/toggle-login", "POST", payload)
                obj["message"]?.jsonPrimitive?.contentOrNull ?: "Login access updated."
            }
        }

    suspend fun updateUserSubscription(
        userId: Int,
        action: String,
        planName: String? = null,
        status: String? = null,
        endsAt: String? = null,
        enableLogin: Boolean = true,
        amount: Double = 0.0,
        paymentReference: String? = null,
        notes: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureCsrfToken()
            val payload = buildJsonObject {
                put("action", action)
                put("enable_login", enableLogin)
                if (!planName.isNullOrBlank()) put("plan_name", planName.trim())
                if (!status.isNullOrBlank()) put("status", status)
                if (action == "custom") {
                    if (!endsAt.isNullOrBlank()) put("ends_at", endsAt.trim()) else put("ends_at", JsonNull)
                    put("amount", amount)
                    if (!paymentReference.isNullOrBlank()) put("payment_reference", paymentReference.trim())
                    if (!notes.isNullOrBlank()) put("notes", notes.trim())
                }
            }
            val obj = executeJsonRequest("/api/admin/users/$userId/subscription", "POST", payload)
            obj["message"]?.jsonPrimitive?.contentOrNull ?: "Subscription updated."
        }
    }

    suspend fun deleteAdminUser(userId: Int): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureCsrfToken()
            val obj = executeJsonRequest("/api/admin/users/$userId", "DELETE", null)
            obj["message"]?.jsonPrimitive?.contentOrNull ?: "User account deleted."
        }
    }

    // ================= INTERNAL HELPERS & LARAVEL HTML/JSON PARSERS =================

    private fun executeJsonRequest(
        path: String,
        method: String,
        bodyObj: JsonObject?
    ): JsonObject {
        val body = (bodyObj?.toString() ?: "{}").toRequestBody(JSON_MEDIA_TYPE)
        val reqBuilder = Request.Builder()
            .url(resolveUrl(path))
            .header("Accept", "application/json")
        when (method.uppercase()) {
            "POST" -> reqBuilder.post(body)
            "PUT" -> reqBuilder.put(body)
            "DELETE" -> reqBuilder.delete(if (bodyObj != null) body else null)
            else -> reqBuilder.get()
        }
        val req = attachCsrfHeaders(reqBuilder).build()
        okHttpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val parsed = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
            if (!resp.isSuccessful) {
                val errMsg = parsed?.let { extractJsonError(it) } ?: parseLaravelErrorJson(raw)
                throw IllegalStateException(errMsg.ifBlank { "Request failed (HTTP ${resp.code})" })
            }
            if (parsed != null && parsed["success"]?.jsonPrimitive?.booleanOrNull == false) {
                throw IllegalStateException(extractJsonError(parsed))
            }
            return parsed ?: buildJsonObject { put("success", true) }
        }
    }

    private fun parseRecordingCompleteOutcome(obj: JsonObject): RecordingCompleteOutcome {
        val success = obj["success"]?.jsonPrimitive?.booleanOrNull ?: true
        val queued = obj["queued"]?.jsonPrimitive?.booleanOrNull ?: false
        val rec = obj["recording"]?.let {
            runCatching { json.decodeFromJsonElement(RecordingItem.serializer(), it) }.getOrNull()
        }
        val cloudObj = obj["cloud_result"] as? JsonObject
        val cloudOk = cloudObj?.get("success")?.jsonPrimitive?.booleanOrNull ?: false
        val cloudNotConf = cloudObj?.get("not_configured")?.jsonPrimitive?.booleanOrNull ?: false
        val cloudErr = if (!cloudOk && !cloudNotConf) {
            cloudObj?.get("error")?.jsonPrimitive?.contentOrNull
        } else null

        val emailObj = obj["email_result"] as? JsonObject
        val emailMsg = emailObj?.get("message")?.jsonPrimitive?.contentOrNull
        val downloadsUrl = obj["downloads_page_url"]?.jsonPrimitive?.contentOrNull

        return RecordingCompleteOutcome(
            success = success,
            queued = queued,
            recording = rec,
            cloudSuccess = cloudOk,
            cloudError = cloudErr,
            emailMessage = emailMsg,
            downloadsPageUrl = downloadsUrl,
            message = obj["message"]?.jsonPrimitive?.contentOrNull
        )
    }

    private fun parseHomeDashboardHtml(html: String): BootstrapResult {
        val userJson = extractWindowJson(html, "window.CURRENT_USER")
        val courtsJson = extractWindowJson(html, "window.INITIAL_COURTS")
        val settingsJson = extractWindowJson(html, "window.INITIAL_SETTINGS")
        val recordingsJson = extractWindowJson(html, "window.INITIAL_RECORDINGS")
        val activeRtspJson = extractWindowJson(html, "window.INITIAL_ACTIVE_RTSP_RECORDINGS")
        val ffmpegAvail = Regex("""window\.FFMPEG_AVAILABLE\s*=\s*(true|false)""")
            .find(html)?.groupValues?.getOrNull(1)?.toBoolean() ?: false

        val user = userJson?.takeIf { it != "null" }?.let {
            json.decodeFromString(CurrentUserPayload.serializer(), it)
        } ?: return BootstrapResult.Unauthenticated()

        val courts = courtsJson?.let {
            runCatching { json.decodeFromString(ListSerializer(Court.serializer()), it) }.getOrNull()
        } ?: emptyList()

        val settings = settingsJson?.let {
            runCatching { jsonObjectToStringMap(json.parseToJsonElement(it).jsonObject) }.getOrNull()
        } ?: emptyMap()

        val recordings = recordingsJson?.let {
            runCatching { json.decodeFromString(ListSerializer(RecordingItem.serializer()), it) }.getOrNull()
        } ?: emptyList()

        val activeRtsp = activeRtspJson?.let {
            runCatching { json.decodeFromString(ListSerializer(ActiveRtspRecording.serializer()), it) }.getOrNull()
        } ?: emptyList()

        return BootstrapResult.Authenticated(
            user = user,
            courts = courts,
            settings = settings,
            recordings = recordings,
            activeRtspRecordings = activeRtsp,
            ffmpegAvailable = ffmpegAvail
        )
    }

    /**
     * Bracket-balanced JSON extractor for `window.VAR_NAME = ...;` blocks inside Laravel Blade HTML.
     */
    private fun extractWindowJson(html: String, varName: String): String? {
        val idx = html.indexOf(varName)
        if (idx == -1) return null
        val eqIdx = html.indexOf('=', idx + varName.length)
        if (eqIdx == -1) return null

        var i = eqIdx + 1
        while (i < html.length && html[i].isWhitespace()) i++
        if (i >= html.length) return null

        if (html.startsWith("null", i)) return "null"

        val openChar = html[i]
        if (openChar != '{' && openChar != '[') return null
        val closeChar = if (openChar == '{') '}' else ']'

        var depth = 0
        var inString = false
        var escaped = false
        val start = i

        while (i < html.length) {
            val ch = html[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    openChar -> depth++
                    closeChar -> {
                        depth--
                        if (depth == 0) {
                            return html.substring(start, i + 1)
                        }
                    }
                }
            }
            i++
        }
        return null
    }

    private fun extractHtmlErrors(html: String): String? {
        // Matches errors rendered in auth/login.blade.php rose error alert box
        val errorBoxIdx = html.indexOf("bg-rose-500/10")
        if (errorBoxIdx == -1) return null
        val endDiv = html.indexOf("</div>\n      <!-- SIGN IN FORM -->", errorBoxIdx)
            .takeIf { it != -1 } ?: (errorBoxIdx + 1400).coerceAtMost(html.length)
        val snippet = html.substring(errorBoxIdx, endDiv)
        val spans = Regex("""<span[^>]*>(.*?)</span>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(snippet)
            .map { stripHtml(it.groupValues[1]) }
            .filter { it.isNotBlank() }
            .toList()
        return spans.joinToString("\n").takeIf { it.isNotBlank() }
    }

    private fun parseSubscriptionStatusHtml(html: String): SubscriptionNoticeInfo {
        val status = Regex("""Subscription Status:\s*([A-Z_]+)""")
            .find(html)?.groupValues?.getOrNull(1)?.trim() ?: "INACTIVE"
        val reason = Regex("""<h1[^>]*>Active Subscription Required</h1>\s*<p[^>]*>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL)
            .find(html)?.groupValues?.getOrNull(1)?.let { stripHtml(it) }
            ?: "An active subscription is required before you can use DinkCam."

        fun findField(label: String): String? {
            val r = Regex("""${Regex.escape(label)}</span>\s*<span[^>]*>(.*?)</span>""", RegexOption.DOT_MATCHES_ALL)
            return r.find(html)?.groupValues?.getOrNull(1)?.let { stripHtml(it) }?.takeIf { it.isNotBlank() }
        }

        return SubscriptionNoticeInfo(
            status = status,
            reason = reason,
            accountName = findField("Account Name:") ?: "",
            accountEmail = findField("Account Email:") ?: "",
            currentPlan = findField("Current Plan:") ?: "No Active Plan",
            expiredOn = findField("Expired On:")
        )
    }

    private fun stripHtml(raw: String): String =
        Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString().trim()

    private fun parseLaravelErrorJson(raw: String): String {
        val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
        if (obj != null) return extractJsonError(obj)
        return stripHtml(raw).take(220)
    }

    private fun extractJsonError(obj: JsonObject): String {
        val errorsObj = obj["errors"] as? JsonObject
        if (errorsObj != null && errorsObj.isNotEmpty()) {
            val flat = errorsObj.values.flatMap { elem ->
                runCatching { elem.jsonArray.mapNotNull { it.jsonPrimitive.contentOrNull } }
                    .getOrDefault(listOfNotNull((elem as? JsonPrimitive)?.contentOrNull))
            }
            if (flat.isNotEmpty()) return flat.joinToString(" ")
        }
        obj["result"]?.let { resElem ->
            (resElem as? JsonObject)?.get("error")?.jsonPrimitive?.contentOrNull?.let { return it }
            (resElem as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull?.let { return it }
        }
        obj["email_result"]?.let { emElem ->
            (emElem as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull?.let { return it }
        }
        return obj["message"]?.jsonPrimitive?.contentOrNull
            ?: obj["error"]?.jsonPrimitive?.contentOrNull
            ?: "Operation failed."
    }

    private fun jsonObjectToStringMap(obj: JsonObject): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        for ((k, v) in obj) {
            when (v) {
                is JsonNull -> result[k] = ""
                is JsonPrimitive -> {
                    val boolVal = v.booleanOrNull
                    result[k] = when {
                        boolVal != null && !v.isString -> if (boolVal) "1" else "0"
                        else -> v.content
                    }
                }
                else -> result[k] = v.toString()
            }
        }
        return result
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun normalizeBaseUrl(raw: String): String {
            var trimmed = raw.trim()
                .replace("\n", "")
                .replace("\r", "")
                .trimEnd('/')
            if (trimmed.isBlank()) {
                return "http://10.0.2.2:8000"
            }
            if (!trimmed.startsWith("http://", ignoreCase = true) &&
                !trimmed.startsWith("https://", ignoreCase = true)
            ) {
                trimmed = if (trimmed.contains("laravel.cloud", ignoreCase = true)) {
                    "https://$trimmed"
                } else {
                    "http://$trimmed"
                }
            }
            // Strip accidentally pasted route suffixes like /login, /register, /admin
            trimmed = trimmed.replace(
                Regex("""/(login|register|admin|subscription-status)$""", RegexOption.IGNORE_CASE),
                ""
            ).trimEnd('/')
            return trimmed
        }
    }
}

/**
 * Memory-safe streaming `RequestBody` that streams an arbitrary byte range `[offset, offset + length)`
 * directly from a `File` using a small 64 KB buffer (prevents OOM on 300+ MB 15-minute 1080p match videos).
 */
private class FileSliceRequestBody(
    private val file: File,
    private val offset: Long,
    private val length: Long,
    private val mediaType: MediaType,
    private val onBytesWritten: (Long) -> Unit
) : RequestBody() {

    override fun contentType(): MediaType = mediaType

    override fun contentLength(): Long = length

    override fun writeTo(sink: BufferedSink) {
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(offset)
            val buffer = ByteArray(65_536)
            var remaining = length
            var written = 0L

            while (remaining > 0L) {
                val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                val read = raf.read(buffer, 0, toRead)
                if (read <= 0) break
                sink.write(buffer, 0, read)
                remaining -= read
                written += read
                onBytesWritten(written)
            }
        }
    }
}
