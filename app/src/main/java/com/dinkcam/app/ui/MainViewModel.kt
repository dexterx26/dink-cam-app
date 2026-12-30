package com.dinkcam.app.ui

import android.app.Application
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.SystemClock
import androidx.camera.view.PreviewView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.dinkcam.app.DinkCamApplication
import com.dinkcam.app.data.local.PendingUploadEntity
import com.dinkcam.app.data.local.RecordingUploadWorker
import com.dinkcam.app.data.network.BootstrapResult
import com.dinkcam.app.media.AudioRallyDetector
import com.dinkcam.app.media.CameraRecordingController
import com.dinkcam.app.media.DirectLanRtspEngine
import com.dinkcam.app.media.LanCameraScanner
import com.dinkcam.app.media.RtspDirectProber
import com.dinkcam.app.media.RtspUrlHelper
import com.dinkcam.app.media.SoundEffects
import com.dinkcam.app.model.ActiveRtspRecording
import com.dinkcam.app.model.AdminDashboardStats
import com.dinkcam.app.model.AdminUserAccount
import com.dinkcam.app.model.Court
import com.dinkcam.app.model.CourtRecordingSession
import com.dinkcam.app.model.CurrentUserPayload
import com.dinkcam.app.model.DiscoveredCamera
import com.dinkcam.app.model.HighlightBookmark
import com.dinkcam.app.model.MATCH_BUFFER_SECONDS
import com.dinkcam.app.model.MatchPreset
import com.dinkcam.app.model.RecordingItem
import com.dinkcam.app.model.RtspStreamInfo
import com.dinkcam.app.model.SubscriptionNoticeInfo
import com.dinkcam.app.ui.components.FormatUtils
import com.dinkcam.app.ui.components.ToastMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.util.UUID

enum class AppTab(val title: String) {
    RECORD("Record"),
    COURTS("Courts"),
    LIBRARY("Library"),
    SETTINGS("Settings"),
    ADMIN("Admin")
}

sealed class AuthUiState {
    data object Loading : AuthUiState()
    data class Unauthenticated(val errorMessage: String? = null, val infoMessage: String? = null) : AuthUiState()
    data class SubscriptionRequired(val info: SubscriptionNoticeInfo) : AuthUiState()
    data object Authenticated : AuthUiState()
}

data class PlaybackTarget(
    val title: String,
    val subtitle: String,
    val isHighlight: Boolean = false,
    val videoUrl: String? = null,
    val localFilePath: String? = null,
    val gdriveFileId: String? = null,
    val watchPortalUrl: String? = null,
    val isPhysicallyCut: Boolean = true,
    val highlightStartSec: Double = 0.0,
    val highlightEndSec: Double = 0.0
)

data class MainUiState(
    val authState: AuthUiState = AuthUiState.Loading,
    val isAuthSubmitting: Boolean = false,
    val serverUrl: String = DinkCamApplication.DEFAULT_SERVER_URL,
    val currentUser: CurrentUserPayload? = null,
    val selectedTab: AppTab = AppTab.RECORD,

    // Courts & Per-Court Multi-Recording Sessions
    val courts: List<Court> = emptyList(),
    val activeCourtId: String = "",
    val sessions: Map<String, CourtRecordingSession> = emptyMap(),
    val localRecordingCourtId: String? = null,

    // Phone Camera & Audio Visualizer
    val cameraBound: Boolean = false,
    val useFrontCamera: Boolean = false,
    val isMicEnabled: Boolean = true,
    val audioLevelPercent: Int = 0,
    val highlightFlashEpochMs: Long = 0L,

    // RTSP Live Stream Relay State
    val rtspStreamCourtId: String? = null,
    val rtspStreamInfo: RtspStreamInfo? = null,
    val rtspStreamLoading: Boolean = false,
    val rtspStreamError: String? = null,

    // On-Device RTSP Probe State (Add/Edit Court Modal)
    val isProbingRtsp: Boolean = false,
    val rtspProbeStatus: String? = null,
    val rtspProbeSuccess: Boolean? = null,

    // Pre-Start Recipient Email Prompt
    val emailPromptCourtId: String? = null,

    // Live Upload Banner & Offline Queue
    val uploadBannerVisible: Boolean = false,
    val uploadBannerText: String = "",
    val uploadBannerPercent: Int = 0,
    val pendingUploads: List<PendingUploadEntity> = emptyList(),

    // Library
    val recordings: List<RecordingItem> = emptyList(),
    val libraryFilter: String = "all", // "all", "highlights", "matches"
    val isRefreshingLibrary: Boolean = false,
    val playbackTarget: PlaybackTarget? = null,

    // Settings
    val settings: Map<String, String> = emptyMap(),
    val ffmpegAvailable: Boolean = false,
    val isSavingSettings: Boolean = false,

    // LAN CCTV Discovery
    val discoveredCameras: List<DiscoveredCamera> = emptyList(),
    val isScanningLan: Boolean = false,
    val lanScanStatus: String = "Scans your Wi-Fi via ONVIF & RTSP (port 554/8554).",

    // Super Admin Dashboard
    val adminUsers: List<AdminUserAccount> = emptyList(),
    val adminStats: AdminDashboardStats = AdminDashboardStats(),
    val isLoadingAdmin: Boolean = false,

    // Toast
    val toast: ToastMessage? = null
) {
    val activeCourt: Court?
        get() = courts.firstOrNull { it.id == activeCourtId } ?: courts.firstOrNull()

    val activeSession: CourtRecordingSession?
        get() = activeCourt?.let { sessions[it.id] ?: CourtRecordingSession(courtId = it.id) }

    val activeRecordingsCount: Int
        get() = sessions.values.count { it.isRecording }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val dinkApp = application as DinkCamApplication
    val apiClient = dinkApp.apiClient
    private val pendingDao = dinkApp.database.pendingUploadDao()

    val cameraController = CameraRecordingController(application)
    private val audioDetector = AudioRallyDetector(application)
    private val directLanRecorder = DirectLanRtspEngine.DirectLanRtspRecorder()
    private val lanRtspPrefs = application.getSharedPreferences("dinkcam_lan_rtsp_cache", Context.MODE_PRIVATE)

    private val _uiState = MutableStateFlow(
        MainUiState(serverUrl = apiClient.baseUrl)
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var tickerJob: Job? = null
    private var keepAliveJob: Job? = null
    private var rtspHeartbeatJob: Job? = null
    private var processingPollJob: Job? = null

    init {
        // Observe Room Offline Upload Queue continuously
        viewModelScope.launch {
            pendingDao.observeAll().collect { items ->
                _uiState.update { it.copy(pendingUploads = items) }
            }
        }

        startMasterWallClockTicker()
        startSessionKeepAliveLoop()
        checkExistingSession()
    }

    // ================= TOASTS & SERVER URL =================

    fun showToast(title: String, message: String, isError: Boolean = false) {
        val msg = ToastMessage(title = title, message = message, isError = isError)
        _uiState.update { it.copy(toast = msg) }
        viewModelScope.launch {
            delay(4500)
            _uiState.update { cur -> if (cur.toast?.id == msg.id) cur.copy(toast = null) else cur }
        }
    }

    fun dismissToast() {
        _uiState.update { it.copy(toast = null) }
    }

    fun updateServerUrl(newUrl: String, reconnect: Boolean = true) {
        val previousUrl = apiClient.baseUrl
        val saved = dinkApp.saveServerUrl(newUrl)
        val changed = !saved.equals(previousUrl, ignoreCase = true)

        if (changed) {
            // Clear old server's cookies & in-memory data so the app strictly connects to the new backend
            dinkApp.cookieJar.clearAll()
            viewModelScope.launch { stopActiveRtspStreamInternal() }
            _uiState.update { cur ->
                MainUiState(
                    authState = if (reconnect) AuthUiState.Loading else AuthUiState.Unauthenticated(),
                    serverUrl = saved,
                    pendingUploads = cur.pendingUploads
                )
            }
        } else {
            _uiState.update { it.copy(serverUrl = saved) }
        }

        showToast("Server URL Updated", "Backend target: $saved")
        if (reconnect) {
            checkExistingSession()
        }
    }

    // ================= AUTHENTICATION & BOOTSTRAP =================

    fun checkExistingSession() {
        viewModelScope.launch {
            _uiState.update { it.copy(authState = AuthUiState.Loading) }
            when (val res = apiClient.bootstrapSession()) {
                is BootstrapResult.Authenticated -> applyAuthenticatedBootstrap(res)
                is BootstrapResult.SubscriptionRequired -> {
                    _uiState.update { it.copy(authState = AuthUiState.SubscriptionRequired(res.info)) }
                }
                is BootstrapResult.Unauthenticated -> {
                    _uiState.update { it.copy(authState = AuthUiState.Unauthenticated(res.message)) }
                }
                is BootstrapResult.Error -> {
                    _uiState.update { it.copy(authState = AuthUiState.Unauthenticated(res.message)) }
                }
            }
        }
    }

    fun signIn(identifier: String, password: String, remember: Boolean) {
        if (identifier.isBlank() || password.isBlank()) {
            showToast("Missing Credentials", "Enter your username/email and password.", isError = true)
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthSubmitting = true) }
            val res = apiClient.login(identifier, password, remember)
            _uiState.update { it.copy(isAuthSubmitting = false) }
            when (res) {
                is BootstrapResult.Authenticated -> {
                    applyAuthenticatedBootstrap(res)
                    showToast("Welcome to DinkCam", "Signed in as ${res.user.name}")
                }
                is BootstrapResult.SubscriptionRequired -> {
                    _uiState.update { it.copy(authState = AuthUiState.SubscriptionRequired(res.info)) }
                }
                is BootstrapResult.Unauthenticated -> {
                    _uiState.update { it.copy(authState = AuthUiState.Unauthenticated(errorMessage = res.message)) }
                }
                is BootstrapResult.Error -> {
                    _uiState.update { it.copy(authState = AuthUiState.Unauthenticated(errorMessage = res.message)) }
                }
            }
        }
    }

    fun registerAccount(
        name: String,
        username: String,
        email: String,
        mailFromName: String,
        password: String,
        confirmPassword: String
    ) {
        if (name.isBlank() || email.isBlank() || password.length < 6) {
            showToast("Validation Error", "Fill in Club/Account Name, Email, and a password (min 6 chars).", true)
            return
        }
        if (password != confirmPassword) {
            showToast("Password Mismatch", "Password and confirmation do not match.", true)
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthSubmitting = true) }
            val res = apiClient.register(
                name = name,
                username = username.takeIf { it.isNotBlank() },
                email = email,
                mailFromName = mailFromName.takeIf { it.isNotBlank() },
                password = password,
                passwordConfirmation = confirmPassword
            )
            _uiState.update { it.copy(isAuthSubmitting = false) }
            res.fold(
                onSuccess = { statusMsg ->
                    _uiState.update {
                        it.copy(authState = AuthUiState.Unauthenticated(infoMessage = statusMsg))
                    }
                    showToast("Registration Submitted", statusMsg)
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(authState = AuthUiState.Unauthenticated(errorMessage = err.message))
                    }
                    showToast("Registration Failed", err.message ?: "Unable to register", true)
                }
            )
        }
    }

    fun signOut() {
        viewModelScope.launch {
            stopActiveRtspStreamInternal()
            directLanRecorder.stopAll()
            if (cameraController.isActivelyRecording) {
                cameraController.stopRecording()
            }
            audioDetector.stopIdleVisualizer()
            apiClient.logout()
            _uiState.update {
                MainUiState(
                    authState = AuthUiState.Unauthenticated(),
                    serverUrl = apiClient.baseUrl,
                    pendingUploads = it.pendingUploads
                )
            }
        }
    }

    private fun applyAuthenticatedBootstrap(data: BootstrapResult.Authenticated) {
        val preferredCourtId = data.settings["active_court_id"]
            ?.takeIf { id -> data.courts.any { it.id == id } }
            ?: data.courts.firstOrNull()?.id.orEmpty()

        val initialSessions = LinkedHashMap<String, CourtRecordingSession>()
        data.courts.forEach { court ->
            initialSessions[court.id] = CourtRecordingSession(courtId = court.id)
        }
        hydrateActiveRtspSessions(initialSessions, data.activeRtspRecordings)

        _uiState.update { cur ->
            cur.copy(
                authState = AuthUiState.Authenticated,
                currentUser = data.user,
                courts = data.courts,
                activeCourtId = preferredCourtId,
                sessions = initialSessions,
                settings = data.settings,
                recordings = data.recordings,
                ffmpegAvailable = data.ffmpegAvailable,
                selectedTab = if (cur.selectedTab == AppTab.ADMIN && !data.user.isAdmin) AppTab.RECORD else cur.selectedTab
            )
        }

        val activeCourt = data.courts.firstOrNull { it.id == preferredCourtId } ?: data.courts.firstOrNull()
        if (activeCourt != null && !activeCourt.isLocalCamera) {
            connectRtspLiveStream(activeCourt)
        }
        if (data.recordings.any { it.status == "processing" }) {
            scheduleProcessingPoll()
        }
        if (data.user.isAdmin) {
            refreshAdminDashboard()
        }
        RecordingUploadWorker.enqueueSync(dinkApp)
    }

    private fun hydrateActiveRtspSessions(
        map: MutableMap<String, CourtRecordingSession>,
        activeList: List<ActiveRtspRecording>
    ) {
        val nowElapsed = SystemClock.elapsedRealtime()
        for (rec in activeList) {
            if (rec.courtId.isBlank()) continue
            val preset = MatchPreset.fromId(rec.presetType)
            val elapsed = rec.elapsedSeconds.coerceAtLeast(0)
            map[rec.courtId] = CourtRecordingSession(
                courtId = rec.courtId,
                selectedPreset = preset,
                isRecording = true,
                isStarting = false,
                isLocked = preset.isLocked,
                isRtspRecording = true,
                startedAtElapsedRealtimeMs = nowElapsed - (elapsed * 1000L),
                elapsedSeconds = elapsed,
                recipientEmail = rec.recipientEmail
            )
        }
    }

    // ================= NAVIGATION & COURT SELECTION =================

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(selectedTab = tab) }
        when (tab) {
            AppTab.LIBRARY -> refreshRecordings()
            AppTab.ADMIN -> if (_uiState.value.currentUser?.isAdmin == true) refreshAdminDashboard()
            AppTab.COURTS -> refreshCourts()
            else -> Unit
        }
    }

    fun selectCourt(courtId: String) {
        val state = _uiState.value
        val court = state.courts.firstOrNull { it.id == courtId } ?: return
        if (state.activeCourtId == courtId) return

        // Ensure session exists
        _uiState.update { cur ->
            val updatedSessions = cur.sessions.toMutableMap()
            if (!updatedSessions.containsKey(courtId)) {
                updatedSessions[courtId] = CourtRecordingSession(courtId = courtId)
            }
            cur.copy(activeCourtId = courtId, sessions = updatedSessions)
        }

        // Persist active_court_id on server asynchronously
        viewModelScope.launch {
            apiClient.saveSettings(mapOf("active_court_id" to courtId))
        }

        // Switch viewfinder source (background RTSP & phone recordings continue uninterrupted!)
        if (court.isLocalCamera) {
            viewModelScope.launch { stopActiveRtspStreamInternal() }
        } else {
            connectRtspLiveStream(court)
        }
    }

    // ================= PHONE CAMERA & RTSP LIVE STREAM VIEWFINDER =================

    fun bindLocalCameraPreview(lifecycleOwner: LifecycleOwner, previewView: PreviewView) {
        cameraController.bindPreview(
            lifecycleOwner = lifecycleOwner,
            previewView = previewView,
            onBound = {
                _uiState.update {
                    it.copy(
                        cameraBound = true,
                        useFrontCamera = cameraController.useFrontCamera,
                        isMicEnabled = cameraController.isMicEnabled
                    )
                }
                audioDetector.startIdleVisualizer(
                    scope = viewModelScope,
                    isEnabled = {
                        !cameraController.isActivelyRecording &&
                            _uiState.value.isMicEnabled &&
                            _uiState.value.activeCourt?.isLocalCamera == true
                    },
                    onLevelPercent = { pct ->
                        if (!cameraController.isActivelyRecording) {
                            _uiState.update { it.copy(audioLevelPercent = pct) }
                        }
                    }
                )
            },
            onError = { msg ->
                _uiState.update { it.copy(cameraBound = false) }
                showToast("Camera Error", msg, isError = true)
            }
        )
    }

    fun switchPhoneCameraLens() {
        cameraController.switchCameraLens { err ->
            showToast("Camera Busy", err, isError = true)
        }
        _uiState.update { it.copy(useFrontCamera = cameraController.useFrontCamera) }
    }

    fun toggleMicrophone() {
        val next = !_uiState.value.isMicEnabled
        cameraController.setMicrophoneEnabled(next)
        _uiState.update {
            it.copy(isMicEnabled = next, audioLevelPercent = if (next) it.audioLevelPercent else 0)
        }
    }

    private fun cacheLocalCourtRtspCredentials(
        courtId: String?,
        cameraIp: String?,
        fullRtspUrl: String? = null,
        password: String? = null
    ) {
        val editor = lanRtspPrefs.edit()
        if (!courtId.isNullOrBlank()) {
            if (!fullRtspUrl.isNullOrBlank() && !DirectLanRtspEngine.hasMaskedPassword(fullRtspUrl)) {
                editor.putString("rtsp_url_$courtId", fullRtspUrl)
            }
            if (!password.isNullOrEmpty()) {
                editor.putString("cam_pw_$courtId", password)
            }
        }
        if (!cameraIp.isNullOrBlank() && !password.isNullOrEmpty()) {
            editor.putString("cam_pw_ip_${cameraIp.trim()}", password)
        }
        editor.apply()
    }

    private suspend fun resolveDirectLanRtspUrl(
        court: Court,
        overridePassword: String? = null
    ): Result<String> {
        // 1. Fetch authoritative unmasked RTSP URL from authenticated owner endpoint on backend
        val serverConn = apiClient.getCourtRtspConnection(court.id).getOrNull()
        if (!serverConn.isNullOrBlank() && !DirectLanRtspEngine.hasMaskedPassword(serverConn)) {
            cacheLocalCourtRtspCredentials(court.id, court.cameraIp, fullRtspUrl = serverConn)
            return Result.success(serverConn)
        }

        // 2. Fallback to locally cached credentials on this phone (works even before backend deploy or offline)
        val cachedPw = overridePassword?.takeIf { it.isNotEmpty() }
            ?: lanRtspPrefs.getString("cam_pw_${court.id}", null)?.takeIf { it.isNotEmpty() }
            ?: court.cameraIp?.trim()?.let { lanRtspPrefs.getString("cam_pw_ip_$it", null) }?.takeIf { it.isNotEmpty() }

        val built = DirectLanRtspEngine.buildFullRtspUrl(
            rawRtspUrl = court.cameraRtspUrl,
            ip = court.cameraIp,
            port = court.cameraPort,
            username = court.cameraUsername,
            password = cachedPw
        )
        if (!built.isNullOrBlank() && !DirectLanRtspEngine.hasMaskedPassword(built)) {
            return Result.success(built)
        }

        val cachedFull = lanRtspPrefs.getString("rtsp_url_${court.id}", null)
        if (!cachedFull.isNullOrBlank() && !DirectLanRtspEngine.hasMaskedPassword(cachedFull)) {
            return Result.success(cachedFull)
        }

        return Result.failure(
            IllegalStateException(
                "Tap Edit on ${court.name} and re-enter the camera password once (or deploy the latest backend update) to enable Direct Wi-Fi CCTV connection."
            )
        )
    }

    fun connectRtspLiveStream(court: Court) {
        viewModelScope.launch {
            stopActiveRtspStreamInternal()
            _uiState.update {
                it.copy(
                    rtspStreamCourtId = court.id,
                    rtspStreamInfo = null,
                    rtspStreamLoading = true,
                    rtspStreamError = null
                )
            }

            val preferDirectLan = DirectLanRtspEngine.isCourtOnPrivateLan(court.cameraIp, court.cameraRtspUrl)

            if (preferDirectLan) {
                val urlRes = resolveDirectLanRtspUrl(court)
                val directUrl = urlRes.getOrNull()
                if (!directUrl.isNullOrBlank()) {
                    val probeRes = DirectLanRtspEngine.probeStream(directUrl, 6000)
                    if (_uiState.value.activeCourt?.id != court.id) return@launch

                    if (probeRes.isSuccess) {
                        val probe = probeRes.getOrThrow()
                        _uiState.update {
                            it.copy(
                                rtspStreamCourtId = court.id,
                                rtspStreamInfo = RtspStreamInfo(
                                    success = true,
                                    directRtspUrl = directUrl,
                                    isDirectLan = true,
                                    videoCodec = probe.videoCodec,
                                    width = probe.width,
                                    height = probe.height,
                                    message = probe.message
                                ),
                                rtspStreamLoading = false,
                                rtspStreamError = null
                            )
                        }
                        return@launch
                    } else {
                        // If server happens to be running locally on the same LAN, try server HLS fallback; otherwise report Wi-Fi error
                        val fallbackServer = apiClient.startRtspLiveStream(court.id)
                        if (_uiState.value.activeCourt?.id != court.id) return@launch
                        if (fallbackServer.isSuccess) {
                            _uiState.update {
                                it.copy(
                                    rtspStreamCourtId = court.id,
                                    rtspStreamInfo = fallbackServer.getOrThrow(),
                                    rtspStreamLoading = false,
                                    rtspStreamError = null
                                )
                            }
                            startRtspHeartbeatLoop(court.id)
                            return@launch
                        }

                        val directErr = probeRes.exceptionOrNull()?.message ?: "Could not connect to camera over Wi-Fi"
                        _uiState.update {
                            it.copy(
                                rtspStreamLoading = false,
                                rtspStreamError = "Direct Wi-Fi RTSP (${court.cameraIp ?: "LAN"}:${court.cameraPort}): $directErr. Ensure your phone is connected to the same Wi-Fi as the CCTV camera."
                            )
                        }
                        return@launch
                    }
                } else {
                    if (_uiState.value.activeCourt?.id != court.id) return@launch
                    _uiState.update {
                        it.copy(
                            rtspStreamLoading = false,
                            rtspStreamError = urlRes.exceptionOrNull()?.message ?: "Camera RTSP credentials unavailable."
                        )
                    }
                    return@launch
                }
            }

            // Public IP / Remote RTSP: try server-side HLS relay first, then direct RTSP fallback
            val res = apiClient.startRtspLiveStream(court.id)
            if (_uiState.value.activeCourt?.id != court.id) return@launch

            res.fold(
                onSuccess = { info ->
                    _uiState.update {
                        it.copy(
                            rtspStreamCourtId = court.id,
                            rtspStreamInfo = info,
                            rtspStreamLoading = false,
                            rtspStreamError = null
                        )
                    }
                    startRtspHeartbeatLoop(court.id)
                },
                onFailure = { err ->
                    val directUrl = resolveDirectLanRtspUrl(court).getOrNull()
                    val directProbe = if (!directUrl.isNullOrBlank()) {
                        DirectLanRtspEngine.probeStream(directUrl, 6000).getOrNull()
                    } else null

                    if (_uiState.value.activeCourt?.id != court.id) return@launch

                    if (directUrl != null && directProbe != null) {
                        _uiState.update {
                            it.copy(
                                rtspStreamCourtId = court.id,
                                rtspStreamInfo = RtspStreamInfo(
                                    success = true,
                                    directRtspUrl = directUrl,
                                    isDirectLan = true,
                                    videoCodec = directProbe.videoCodec,
                                    width = directProbe.width,
                                    height = directProbe.height,
                                    message = directProbe.message
                                ),
                                rtspStreamLoading = false,
                                rtspStreamError = null
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                rtspStreamLoading = false,
                                rtspStreamError = err.message ?: "Unable to stream RTSP camera"
                            )
                        }
                    }
                }
            )
        }
    }

    fun retryRtspStream() {
        val court = _uiState.value.activeCourt ?: return
        if (!court.isLocalCamera) {
            connectRtspLiveStream(court)
        }
    }

    private fun startRtspHeartbeatLoop(courtId: String) {
        rtspHeartbeatJob?.cancel()
        rtspHeartbeatJob = viewModelScope.launch {
            while (isActive && _uiState.value.rtspStreamCourtId == courtId) {
                delay(20_000)
                if (_uiState.value.rtspStreamCourtId == courtId) {
                    apiClient.heartbeatRtspStream(courtId)
                }
            }
        }
    }

    fun onDirectExoPlayerError(courtId: String, message: String) {
        if (_uiState.value.rtspStreamCourtId != courtId) return
        val wasDirect = _uiState.value.rtspStreamInfo?.isDirectLan == true
        val court = _uiState.value.courts.firstOrNull { it.id == courtId }

        if (wasDirect && court != null) {
            // Try server HLS fallback (which transcodes HEVC -> H.264 cleanly if server is on LAN)
            viewModelScope.launch {
                _uiState.update { it.copy(rtspStreamLoading = true, rtspStreamError = null) }
                val fallback = apiClient.startRtspLiveStream(court.id)
                if (_uiState.value.activeCourt?.id != court.id) return@launch
                if (fallback.isSuccess) {
                    _uiState.update {
                        it.copy(
                            rtspStreamCourtId = court.id,
                            rtspStreamInfo = fallback.getOrThrow(),
                            rtspStreamLoading = false,
                            rtspStreamError = null
                        )
                    }
                    startRtspHeartbeatLoop(court.id)
                } else {
                    _uiState.update {
                        it.copy(
                            rtspStreamInfo = null,
                            rtspStreamLoading = false,
                            rtspStreamError = message
                        )
                    }
                }
            }
        } else {
            _uiState.update {
                it.copy(
                    rtspStreamInfo = null,
                    rtspStreamLoading = false,
                    rtspStreamError = message
                )
            }
        }
    }

    private suspend fun stopActiveRtspStreamInternal() {
        rtspHeartbeatJob?.cancel()
        rtspHeartbeatJob = null
        val prevId = _uiState.value.rtspStreamCourtId
        val wasDirectLan = _uiState.value.rtspStreamInfo?.isDirectLan == true
        _uiState.update {
            it.copy(
                rtspStreamCourtId = null,
                rtspStreamInfo = null,
                rtspStreamLoading = false,
                rtspStreamError = null
            )
        }
        if (!prevId.isNullOrBlank() && !wasDirectLan) {
            apiClient.stopRtspLiveStream(prevId)
        }
    }

    // ================= MULTI-COURT RECORDING ENGINE & HIGHLIGHTS =================

    fun selectPreset(preset: MatchPreset) {
        val court = _uiState.value.activeCourt ?: return
        val session = _uiState.value.sessions[court.id] ?: CourtRecordingSession(courtId = court.id)
        if (session.isRecording) {
            showToast(
                "Recording in Progress",
                "Cannot change preset for ${court.name} while recording is active.",
                isError = true
            )
            return
        }
        updateCourtSession(court.id) { it.copy(selectedPreset = preset) }
    }

    fun updateRecipientEmail(email: String) {
        val court = _uiState.value.activeCourt ?: return
        updateCourtSession(court.id) { it.copy(recipientEmail = email) }
    }

    fun onToggleRecordingClicked() {
        val state = _uiState.value
        val court = state.activeCourt ?: return
        val session = state.sessions[court.id] ?: CourtRecordingSession(courtId = court.id)
        if (session.isStarting) return

        if (session.isRecording) {
            if (session.isLocked) {
                showToast(
                    "Recording Locked",
                    "Timed match recordings (${session.selectedPreset.label}) cannot be stopped manually until match completion.",
                    isError = true
                )
                return
            }
            stopRecordingForCourt(court.id)
        } else {
            val email = session.recipientEmail.trim()
            if (email.isBlank()) {
                _uiState.update { it.copy(emailPromptCourtId = court.id) }
                return
            }
            val invalid = FormatUtils.findInvalidEmail(email)
            if (invalid != null) {
                showToast("Invalid Email", "\"$invalid\" is not a valid email address.", isError = true)
                return
            }
            startRecordingForCourt(court.id)
        }
    }

    fun dismissEmailPrompt() {
        _uiState.update { it.copy(emailPromptCourtId = null) }
    }

    fun confirmEmailPromptAndStart(email: String?) {
        val courtId = _uiState.value.emailPromptCourtId ?: return
        if (!email.isNullOrBlank()) {
            val invalid = FormatUtils.findInvalidEmail(email)
            if (invalid != null) {
                showToast("Invalid Email", "\"$invalid\" is not a valid email address.", isError = true)
                return
            }
            updateCourtSession(courtId) { it.copy(recipientEmail = email.trim()) }
        }
        _uiState.update { it.copy(emailPromptCourtId = null) }
        startRecordingForCourt(courtId)
    }

    private fun startRecordingForCourt(courtId: String) {
        val state = _uiState.value
        val court = state.courts.firstOrNull { it.id == courtId } ?: return
        val session = state.sessions[courtId] ?: CourtRecordingSession(courtId = courtId)
        if (session.isRecording || session.isStarting) return

        if (court.isLocalCamera) {
            val busyLocalCourtId = state.localRecordingCourtId
            if (busyLocalCourtId != null && busyLocalCourtId != courtId) {
                val busyName = state.courts.firstOrNull { it.id == busyLocalCourtId }?.name ?: "another court"
                showToast(
                    "Phone Camera Busy",
                    "This device's camera is currently recording $busyName. Stop it first or use an RTSP camera for simultaneous courts.",
                    isError = true
                )
                return
            }

            updateCourtSession(courtId) { it.copy(isStarting = true, isRtspRecording = false) }
            audioDetector.stopIdleVisualizer()

            cameraController.startRecording(
                courtId = courtId,
                onStarted = {
                    val now = SystemClock.elapsedRealtime()
                    _uiState.update { it.copy(localRecordingCourtId = courtId) }
                    updateCourtSession(courtId) { cur ->
                        cur.copy(
                            isStarting = false,
                            isRecording = true,
                            isRtspRecording = false,
                            isLocked = cur.selectedPreset.isLocked,
                            startedAtElapsedRealtimeMs = now,
                            elapsedSeconds = 0,
                            highlights = emptyList(),
                            lastAutoHighlightSec = -100
                        )
                    }
                    SoundEffects.playRecordStartBeep()
                    showToast(
                        "Match Recording Started",
                        "Recording ${court.name} (${session.selectedPreset.label}) at 2.0 Mbps MP4."
                    )
                },
                onAudioAmplitude = { amp ->
                    val pct = audioDetector.amplitudeToPercent(amp)
                    if (_uiState.value.activeCourt?.id == courtId) {
                        _uiState.update { it.copy(audioLevelPercent = pct) }
                    }
                    val sensitivity = _uiState.value.settings["detection_sensitivity"]
                    if (pct > audioDetector.thresholdForSensitivity(sensitivity)) {
                        onRallyAudioPeakDetected(courtId)
                    }
                },
                onFinalized = { outputFile, errorMsg ->
                    _uiState.update {
                        it.copy(
                            localRecordingCourtId = if (it.localRecordingCourtId == courtId) null else it.localRecordingCourtId,
                            audioLevelPercent = 0
                        )
                    }
                    if (errorMsg != null || outputFile == null) {
                        updateCourtSession(courtId) {
                            it.copy(isStarting = false, isRecording = false, isLocked = false)
                        }
                        showToast("${court.name} Recording Error", errorMsg ?: "Capture failed", isError = true)
                    } else {
                        handleCompletedLocalRecording(court, outputFile)
                    }
                }
            )
        } else {
            val useDirectLanRtsp = DirectLanRtspEngine.isCourtOnPrivateLan(court.cameraIp, court.cameraRtspUrl)

            if (useDirectLanRtsp) {
                // Direct Wi-Fi RTSP-to-MP4 Recording on the Android phone (no port forwarding or court PC needed!)
                viewModelScope.launch {
                    updateCourtSession(courtId) {
                        it.copy(isStarting = true, isRtspRecording = false, isDirectLanRtspRecording = false)
                    }
                    showToast(
                        "Starting Wi-Fi CCTV Recorder...",
                        "Connecting directly to ${court.name} (${court.cameraIp ?: "LAN"}) over Wi-Fi..."
                    )

                    val urlRes = resolveDirectLanRtspUrl(court)
                    val directUrl = urlRes.getOrElse { err ->
                        updateCourtSession(courtId) { it.copy(isStarting = false) }
                        showToast("${court.name} Wi-Fi RTSP Error", err.message ?: "Missing RTSP credentials", true)
                        return@launch
                    }

                    val recRes = directLanRecorder.startRecording(
                        context = dinkApp,
                        courtId = court.id,
                        rtspUrl = directUrl
                    )

                    recRes.fold(
                        onSuccess = {
                            val now = SystemClock.elapsedRealtime()
                            updateCourtSession(courtId) { cur ->
                                cur.copy(
                                    isStarting = false,
                                    isRecording = true,
                                    isRtspRecording = true,
                                    isDirectLanRtspRecording = true,
                                    isLocked = cur.selectedPreset.isLocked,
                                    startedAtElapsedRealtimeMs = now,
                                    elapsedSeconds = 0,
                                    highlights = emptyList(),
                                    lastAutoHighlightSec = -100
                                )
                            }
                            SoundEffects.playRecordStartBeep()
                            showToast(
                                "Wi-Fi CCTV Recording Started",
                                "Recording ${court.name} (${session.selectedPreset.label}) over Wi-Fi. Keep phone on court Wi-Fi until match ends."
                            )
                        },
                        onFailure = { err ->
                            updateCourtSession(courtId) { it.copy(isStarting = false) }
                            showToast(
                                "${court.name} Wi-Fi RTSP Error",
                                "${err.message ?: "Could not capture RTSP stream"}. Ensure phone is on the camera's Wi-Fi.",
                                true
                            )
                        }
                    )
                }
            } else {
                // Public IP / Remote RTSP: Server-side FFmpeg RTSP Recording
                viewModelScope.launch {
                    updateCourtSession(courtId) { it.copy(isStarting = true) }
                    showToast("Starting RTSP Recorder...", "Connecting server FFmpeg recorder to ${court.name}...")
                    val res = apiClient.startRtspRecording(
                        courtId = court.id,
                        presetType = session.selectedPreset.id,
                        recipientEmail = session.recipientEmail
                    )
                    res.fold(
                        onSuccess = {
                            val now = SystemClock.elapsedRealtime()
                            updateCourtSession(courtId) { cur ->
                                cur.copy(
                                    isStarting = false,
                                    isRecording = true,
                                    isRtspRecording = true,
                                    isDirectLanRtspRecording = false,
                                    isLocked = cur.selectedPreset.isLocked,
                                    startedAtElapsedRealtimeMs = now,
                                    elapsedSeconds = 0,
                                    highlights = emptyList(),
                                    lastAutoHighlightSec = -100
                                )
                            }
                            SoundEffects.playRecordStartBeep()
                            showToast(
                                "RTSP Recording Started",
                                "Recording ${court.name} (${session.selectedPreset.label}). You can switch courts freely!"
                            )
                        },
                        onFailure = { err ->
                            updateCourtSession(courtId) { it.copy(isStarting = false) }
                            showToast("${court.name} RTSP Error", err.message ?: "Could not start RTSP recording", true)
                        }
                    )
                }
            }
        }
    }

    private data class PendingStopSnapshot(
        val durationSec: Int,
        val presetType: String,
        val highlights: List<HighlightBookmark>,
        val recipientEmail: String
    )

    private val localStopSnapshots = mutableMapOf<String, PendingStopSnapshot>()

    fun stopRecordingForCourt(courtId: String) {
        val state = _uiState.value
        val court = state.courts.firstOrNull { it.id == courtId } ?: return
        val session = state.sessions[courtId] ?: return
        if (!session.isRecording) return

        val elapsed = computeSessionElapsedSeconds(session).coerceAtLeast(1)
        val snapshot = PendingStopSnapshot(
            durationSec = elapsed,
            presetType = session.selectedPreset.id,
            highlights = session.highlights,
            recipientEmail = session.recipientEmail.trim()
        )

        val wasRtsp = session.isRtspRecording
        val wasDirectLanRtsp = session.isDirectLanRtspRecording

        updateCourtSession(courtId) { cur ->
            cur.copy(
                isRecording = false,
                isStarting = false,
                isLocked = false,
                isRtspRecording = false,
                isDirectLanRtspRecording = false,
                startedAtElapsedRealtimeMs = null,
                elapsedSeconds = 0,
                recipientEmail = ""
            )
        }
        SoundEffects.playRecordStopBeep()

        when {
            wasDirectLanRtsp -> {
                localStopSnapshots[courtId] = snapshot
                finalizeDirectLanRtspRecording(court)
            }
            wasRtsp -> {
                finalizeRtspRecording(court, snapshot)
            }
            else -> {
                localStopSnapshots[courtId] = snapshot
                cameraController.stopRecording()
            }
        }
    }

    private fun finalizeDirectLanRtspRecording(court: Court) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    uploadBannerVisible = true,
                    uploadBannerPercent = 3,
                    uploadBannerText = "${court.name}: Finalizing Wi-Fi CCTV MP4..."
                )
            }
            val stopRes = directLanRecorder.stopRecording(court.id)
            stopRes.fold(
                onSuccess = { mp4File ->
                    // Uploads via 8 MB chunked / S3 presigned pipeline -> Cloud FFmpeg Highlight Splicing -> Google Drive -> Email!
                    handleCompletedLocalRecording(court, mp4File)
                },
                onFailure = { err ->
                    localStopSnapshots.remove(court.id)
                    _uiState.update {
                        it.copy(
                            uploadBannerVisible = true,
                            uploadBannerPercent = 100,
                            uploadBannerText = "❌ ${court.name}: ${err.message}"
                        )
                    }
                    showToast("${court.name} CCTV Save Error", err.message ?: "Failed finalizing RTSP MP4", true)
                    delay(5000)
                    _uiState.update { it.copy(uploadBannerVisible = false) }
                }
            )
        }
    }

    fun bookmarkHighlightManually() {
        val court = _uiState.value.activeCourt ?: return
        val session = _uiState.value.sessions[court.id] ?: return
        if (!session.isRecording) return
        appendHighlightBookmark(
            courtId = court.id,
            label = "⭐ Court Rally Highlight",
            detectedBy = "manual_tap"
        )
    }

    private fun onRallyAudioPeakDetected(courtId: String) {
        val state = _uiState.value
        if (state.settings["auto_highlight_enabled"] == "0") return
        val session = state.sessions[courtId] ?: return
        if (!session.isRecording) return

        val sec = computeSessionElapsedSeconds(session)
        // Matches `if (sec > 15 && (sec - session.lastAutoHighlightTime > 25))` in picklecam.js
        if (sec > 15 && (sec - session.lastAutoHighlightSec > 25)) {
            updateCourtSession(courtId) { it.copy(lastAutoHighlightSec = sec) }
            appendHighlightBookmark(
                courtId = courtId,
                label = "⚡ Paddle Smash Rally",
                detectedBy = "auto_smart"
            )
        }
    }

    private fun appendHighlightBookmark(
        courtId: String,
        label: String,
        detectedBy: String
    ) {
        val state = _uiState.value
        val court = state.courts.firstOrNull { it.id == courtId } ?: return
        val session = state.sessions[courtId] ?: return

        val sec = computeSessionElapsedSeconds(session)
        val clipDur = state.settings["highlight_clip_duration_seconds"]?.toIntOrNull() ?: 30
        val startSec = (sec - clipDur).coerceAtLeast(0).toDouble()
        val endSec = sec.toDouble()
        val nextNum = session.highlights.size + 1
        val hlTitle = "Highlight #$nextNum - $label"
        val hlId = "hl_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}"

        val bookmark = HighlightBookmark(
            id = hlId,
            title = hlTitle,
            startSeconds = startSec,
            endSeconds = endSec,
            timestampSeconds = endSec,
            detectedBy = detectedBy,
            courtName = court.name
        )

        updateCourtSession(courtId) { cur ->
            cur.copy(highlights = cur.highlights + bookmark)
        }

        if (state.activeCourt?.id == courtId) {
            SoundEffects.playHighlightChime()
            _uiState.update { it.copy(highlightFlashEpochMs = System.currentTimeMillis()) }
        }

        showToast(
            title = if (detectedBy == "auto_smart") "🔥 Auto-Highlight Detected!" else "⭐ Highlight Bookmarked!",
            message = "${court.name}: $hlTitle (${FormatUtils.formatDuration(startSec.toInt())} - ${FormatUtils.formatDuration(endSec.toInt())})"
        )
    }

    private fun handleCompletedLocalRecording(court: Court, videoFile: File) {
        val snapshot = localStopSnapshots.remove(court.id) ?: PendingStopSnapshot(
            durationSec = 10,
            presetType = MatchPreset.CONTINUOUS.id,
            highlights = emptyList(),
            recipientEmail = ""
        )

        viewModelScope.launch {
            val queueId = UUID.randomUUID().toString()
            val hlJson = apiClient.json.encodeToString(
                ListSerializer(HighlightBookmark.serializer()),
                snapshot.highlights
            )

            // 1. Persist immediately in Room Offline Queue so zero footage is ever lost if Wi-Fi/LTE drops!
            val entity = PendingUploadEntity(
                id = queueId,
                courtId = court.id,
                courtName = court.name,
                localFilePath = videoFile.absolutePath,
                fileSizeBytes = videoFile.length(),
                presetType = snapshot.presetType,
                durationSeconds = snapshot.durationSec,
                bufferStartSeconds = MATCH_BUFFER_SECONDS,
                bufferEndSeconds = MATCH_BUFFER_SECONDS,
                recipientEmail = snapshot.recipientEmail,
                highlightsJson = hlJson,
                status = PendingUploadEntity.STATUS_UPLOADING,
                progressPercent = 5,
                statusMessage = "Initializing cloud upload..."
            )
            pendingDao.upsert(entity)

            _uiState.update {
                it.copy(
                    uploadBannerVisible = true,
                    uploadBannerPercent = 5,
                    uploadBannerText = "${court.name}: Initializing Cloud Upload..."
                )
            }

            // 2. Attempt immediate streaming 8 MB chunked / presigned R2 upload
            val res = apiClient.uploadRecordingCloudScale(
                videoFile = videoFile,
                courtId = court.id,
                presetType = snapshot.presetType,
                durationSeconds = snapshot.durationSec,
                bufferStartSeconds = MATCH_BUFFER_SECONDS,
                bufferEndSeconds = MATCH_BUFFER_SECONDS,
                recipientEmail = snapshot.recipientEmail,
                highlights = snapshot.highlights
            ) { pct, msg ->
                _uiState.update {
                    it.copy(
                        uploadBannerVisible = true,
                        uploadBannerPercent = pct,
                        uploadBannerText = "${court.name}: $msg"
                    )
                }
            }

            res.fold(
                onSuccess = { outcome ->
                    // Remove from offline queue & clean local staging file
                    pendingDao.deleteById(queueId)
                    runCatching { videoFile.delete() }

                    val bannerMsg = if (outcome.queued) {
                        "✅ ${court.name}: Uploaded! Splicing highlights & syncing in background..."
                    } else {
                        "✅ ${court.name}: Match Saved!"
                    }
                    _uiState.update {
                        it.copy(
                            uploadBannerVisible = true,
                            uploadBannerPercent = 100,
                            uploadBannerText = bannerMsg
                        )
                    }

                    val details = buildString {
                        append("Recorded ${snapshot.durationSec}s.")
                        if (outcome.cloudSuccess) append(" Saved to Cloud.")
                        outcome.cloudError?.let { append(" (Cloud warning: $it)") }
                        outcome.emailMessage?.let { append(" $it") }
                    }
                    showToast(
                        title = if (outcome.queued) "${court.name} Queued for Processing" else "${court.name} Match Saved",
                        message = details,
                        isError = outcome.cloudError != null
                    )

                    if (outcome.queued) scheduleProcessingPoll()
                    refreshRecordings()
                    delay(4000)
                    _uiState.update { it.copy(uploadBannerVisible = false) }
                },
                onFailure = { err ->
                    // Keep safely in Room Offline Queue & schedule WorkManager background retry!
                    pendingDao.updateProgress(
                        id = queueId,
                        status = PendingUploadEntity.STATUS_QUEUED,
                        progress = 0,
                        message = "Saved offline • Will auto-sync when online",
                        error = err.message
                    )
                    RecordingUploadWorker.enqueueSync(dinkApp)

                    _uiState.update {
                        it.copy(
                            uploadBannerVisible = true,
                            uploadBannerPercent = 100,
                            uploadBannerText = "📦 ${court.name}: Saved to Offline Queue (will auto-upload when online)"
                        )
                    }
                    showToast(
                        title = "Saved to Offline Queue",
                        message = "Upload paused (${err.message}). Your match & ${snapshot.highlights.size} highlight(s) are safely queued in Library.",
                        isError = true
                    )
                    delay(5000)
                    _uiState.update { it.copy(uploadBannerVisible = false) }
                }
            )
        }
    }

    private fun finalizeRtspRecording(court: Court, snapshot: PendingStopSnapshot) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    uploadBannerVisible = true,
                    uploadBannerPercent = 50,
                    uploadBannerText = "${court.name}: Finalizing RTSP MP4 & Splicing Highlights..."
                )
            }
            val res = apiClient.stopRtspRecording(
                courtId = court.id,
                durationSeconds = snapshot.durationSec,
                bufferStartSeconds = MATCH_BUFFER_SECONDS,
                bufferEndSeconds = MATCH_BUFFER_SECONDS,
                highlights = snapshot.highlights,
                recipientEmail = snapshot.recipientEmail
            )
            res.fold(
                onSuccess = { outcome ->
                    _uiState.update {
                        it.copy(
                            uploadBannerVisible = true,
                            uploadBannerPercent = 100,
                            uploadBannerText = "✅ ${court.name}: RTSP Match Saved!"
                        )
                    }
                    val details = buildString {
                        append("Recorded ${snapshot.durationSec}s.")
                        if (outcome.cloudSuccess) append(" Saved to Google Drive.")
                        outcome.emailMessage?.let { append(" $it") }
                    }
                    showToast("${court.name} Match Saved", details)
                    if (outcome.queued) scheduleProcessingPoll()
                    refreshRecordings()
                    delay(4000)
                    _uiState.update { it.copy(uploadBannerVisible = false) }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            uploadBannerVisible = true,
                            uploadBannerPercent = 100,
                            uploadBannerText = "❌ ${court.name}: ${err.message}"
                        )
                    }
                    showToast("${court.name} Save Error", err.message ?: "Failed finalizing RTSP", true)
                    delay(5000)
                    _uiState.update { it.copy(uploadBannerVisible = false) }
                }
            )
        }
    }

    fun retryOfflineUploadNow(item: PendingUploadEntity) {
        viewModelScope.launch {
            val file = File(item.localFilePath)
            if (!file.exists()) {
                showToast("File Missing", "Local MP4 file no longer exists.", true)
                pendingDao.deleteById(item.id)
                return@launch
            }
            val highlights = runCatching {
                apiClient.json.decodeFromString(
                    ListSerializer(HighlightBookmark.serializer()),
                    item.highlightsJson
                )
            }.getOrDefault(emptyList())

            pendingDao.updateProgress(
                id = item.id,
                status = PendingUploadEntity.STATUS_UPLOADING,
                progress = 5,
                message = "Uploading to server..."
            )

            val res = apiClient.uploadRecordingCloudScale(
                videoFile = file,
                courtId = item.courtId,
                presetType = item.presetType,
                durationSeconds = item.durationSeconds,
                bufferStartSeconds = item.bufferStartSeconds,
                bufferEndSeconds = item.bufferEndSeconds,
                recipientEmail = item.recipientEmail,
                highlights = highlights
            ) { pct, msg ->
                viewModelScope.launch {
                    pendingDao.updateProgress(
                        id = item.id,
                        status = PendingUploadEntity.STATUS_UPLOADING,
                        progress = pct,
                        message = msg
                    )
                }
            }

            res.fold(
                onSuccess = { outcome ->
                    pendingDao.deleteById(item.id)
                    runCatching { file.delete() }
                    showToast("Offline Match Synced!", "${item.courtName} uploaded & processed.")
                    if (outcome.queued) scheduleProcessingPoll()
                    refreshRecordings()
                },
                onFailure = { err ->
                    pendingDao.updateProgress(
                        id = item.id,
                        status = PendingUploadEntity.STATUS_FAILED,
                        progress = 0,
                        message = "Upload failed",
                        error = err.message
                    )
                    showToast("Sync Failed", err.message ?: "Could not upload", true)
                }
            )
        }
    }

    fun deleteOfflineUpload(item: PendingUploadEntity) {
        viewModelScope.launch {
            runCatching { File(item.localFilePath).delete() }
            pendingDao.deleteById(item.id)
            showToast("Removed", "Offline queued recording deleted.")
        }
    }

    // ================= BACKGROUND WALL-CLOCK TICKER & KEEP-ALIVE =================

    private fun computeSessionElapsedSeconds(session: CourtRecordingSession): Int {
        val start = session.startedAtElapsedRealtimeMs ?: return session.elapsedSeconds
        if (!session.isRecording) return session.elapsedSeconds
        return ((SystemClock.elapsedRealtime() - start) / 1000L).toInt().coerceAtLeast(0)
    }

    private fun startMasterWallClockTicker() {
        tickerJob?.cancel()
        tickerJob = viewModelScope.launch {
            while (isActive) {
                delay(500)
                val curSessions = _uiState.value.sessions
                if (curSessions.values.none { it.isRecording }) continue

                val toAutoStop = mutableListOf<String>()
                val nextMap = curSessions.toMutableMap()
                var changed = false

                for ((courtId, sess) in curSessions) {
                    if (!sess.isRecording) continue
                    val sec = computeSessionElapsedSeconds(sess)
                    if (sec != sess.elapsedSeconds) {
                        nextMap[courtId] = sess.copy(elapsedSeconds = sec)
                        changed = true
                    }
                    if (sess.selectedPreset.totalSec > 0 && sec >= sess.selectedPreset.totalSec) {
                        nextMap[courtId] = (nextMap[courtId] ?: sess).copy(isLocked = false)
                        changed = true
                        toAutoStop.add(courtId)
                    }
                }

                if (changed) {
                    _uiState.update { it.copy(sessions = nextMap) }
                }
                toAutoStop.forEach { stopRecordingForCourt(it) }
            }
        }
    }

    private fun startSessionKeepAliveLoop() {
        keepAliveJob?.cancel()
        keepAliveJob = viewModelScope.launch {
            while (isActive) {
                delay(60_000)
                if (_uiState.value.authState is AuthUiState.Authenticated) {
                    apiClient.sessionPing()
                }
            }
        }
    }

    private fun scheduleProcessingPoll() {
        if (processingPollJob?.isActive == true) return
        processingPollJob = viewModelScope.launch {
            while (isActive) {
                delay(4500)
                val res = apiClient.getRecordings("all", "all")
                val list = res.getOrNull()?.first ?: break
                _uiState.update { it.copy(recordings = list) }
                if (list.none { it.status == "processing" }) break
            }
        }
    }

    private fun updateCourtSession(
        courtId: String,
        transform: (CourtRecordingSession) -> CourtRecordingSession
    ) {
        _uiState.update { cur ->
            val next = cur.sessions.toMutableMap()
            val existing = next[courtId] ?: CourtRecordingSession(courtId = courtId)
            next[courtId] = transform(existing)
            cur.copy(sessions = next)
        }
    }

    // ================= COURTS CRUD & LAN CCTV DISCOVERY =================

    fun refreshCourts() {
        viewModelScope.launch {
            apiClient.getCourts().onSuccess { list ->
                _uiState.update { cur ->
                    val activeId = if (list.any { it.id == cur.activeCourtId }) {
                        cur.activeCourtId
                    } else {
                        list.firstOrNull()?.id.orEmpty()
                    }
                    cur.copy(courts = list, activeCourtId = activeId)
                }
            }
        }
    }

    fun saveCourt(
        courtId: String?,
        name: String,
        description: String,
        cameraType: String,
        cameraIp: String,
        cameraPort: Int,
        cameraRtspUrl: String,
        cameraSnapshotUrl: String,
        cameraUsername: String,
        cameraPassword: String,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            val res = apiClient.saveCourt(
                courtId = courtId,
                name = name,
                description = description,
                cameraType = cameraType,
                cameraIp = cameraIp,
                cameraPort = cameraPort,
                cameraRtspUrl = cameraRtspUrl,
                cameraSnapshotUrl = cameraSnapshotUrl,
                cameraUsername = cameraUsername,
                cameraPassword = cameraPassword
            )
            res.fold(
                onSuccess = { saved ->
                    if (!cameraType.equals("local", ignoreCase = true)) {
                        val builtFull = DirectLanRtspEngine.buildFullRtspUrl(
                            rawRtspUrl = cameraRtspUrl,
                            ip = cameraIp,
                            port = cameraPort,
                            username = cameraUsername,
                            password = cameraPassword.takeIf { it.isNotEmpty() }
                        )
                        cacheLocalCourtRtspCredentials(
                            courtId = saved.id,
                            cameraIp = saved.cameraIp ?: cameraIp,
                            fullRtspUrl = builtFull,
                            password = cameraPassword.takeIf { it.isNotEmpty() }
                        )
                    }
                    _uiState.update { cur ->
                        val updatedList = if (cur.courts.any { it.id == saved.id }) {
                            cur.courts.map { if (it.id == saved.id) saved else it }
                        } else {
                            cur.courts + saved
                        }
                        cur.copy(courts = updatedList)
                    }
                    showToast("Court Saved", "${saved.name} configured.")
                    refreshCourts()
                    if (_uiState.value.activeCourtId == saved.id && !saved.isLocalCamera) {
                        connectRtspLiveStream(saved)
                    }
                    onSuccess()
                },
                onFailure = { err ->
                    showToast("Cannot Save Court", err.message ?: "Error saving court", true)
                }
            )
        }
    }

    fun deleteCourt(courtId: String) {
        if (_uiState.value.courts.size <= 1) {
            showToast("Cannot Delete", "At least one court is required in your account.", true)
            return
        }
        viewModelScope.launch {
            apiClient.deleteCourt(courtId).fold(
                onSuccess = {
                    showToast("Court Removed", "Court deleted from your account.")
                    refreshCourts()
                },
                onFailure = { err ->
                    showToast("Delete Error", err.message ?: "Unable to delete court", true)
                }
            )
        }
    }

    fun clearRtspProbeStatus() {
        _uiState.update { it.copy(isProbingRtsp = false, rtspProbeStatus = null, rtspProbeSuccess = null) }
    }

    /**
     * Probes the camera directly over the phone's Wi-Fi network using native RTSP DESCRIBE + ONVIF
     * and common CCTV vendor paths, returning the verified working `rtsp://` URL.
     */
    fun probeAndAutoDetectRtsp(
        courtId: String?,
        ip: String,
        port: Int,
        rawRtsp: String,
        username: String,
        password: String,
        onWorkingRtspFound: (String) -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isProbingRtsp = true,
                    rtspProbeStatus = "Probing $ip:$port directly on local network (ONVIF + RTSP paths)...",
                    rtspProbeSuccess = null
                )
            }

            val cachedPw = password.takeIf { it.isNotEmpty() }
                ?: courtId?.let { lanRtspPrefs.getString("cam_pw_$it", null) }?.takeIf { it.isNotEmpty() }
                ?: ip.trim().takeIf { it.isNotBlank() }?.let { lanRtspPrefs.getString("cam_pw_ip_$it", null) }?.takeIf { it.isNotEmpty() }
                ?: ""

            val result = RtspDirectProber.probeAndDiscoverRtsp(
                ip = ip,
                port = port,
                rawRtsp = rawRtsp,
                username = username,
                password = cachedPw,
                autoDiscoverPaths = true
            )

            if (result.success && !result.workingRtspUrl.isNullOrBlank()) {
                cacheLocalCourtRtspCredentials(
                    courtId = courtId,
                    cameraIp = ip,
                    fullRtspUrl = result.workingRtspUrl,
                    password = cachedPw.takeIf { it.isNotEmpty() }
                )
                onWorkingRtspFound(result.workingRtspUrl)
                _uiState.update {
                    it.copy(
                        isProbingRtsp = false,
                        rtspProbeStatus = "✅ ${result.message}",
                        rtspProbeSuccess = true
                    )
                }
                showToast("RTSP Stream Found!", result.message)
            } else {
                _uiState.update {
                    it.copy(
                        isProbingRtsp = false,
                        rtspProbeStatus = result.message,
                        rtspProbeSuccess = false
                    )
                }
                showToast(
                    if (result.requiresAuth) "Camera Login Required" else "RTSP Probe Failed",
                    result.message,
                    isError = true
                )
            }
        }
    }

    fun testCameraLink(court: Court) {
        viewModelScope.launch {
            if (DirectLanRtspEngine.isCourtOnPrivateLan(court.cameraIp, court.cameraRtspUrl)) {
                showToast("Testing Wi-Fi RTSP...", "Probing ${court.name} (${court.cameraIp ?: "LAN"}) directly over Wi-Fi...")
                val urlRes = resolveDirectLanRtspUrl(court)
                val directUrl = urlRes.getOrElse { err ->
                    showToast("Camera Credentials Needed", err.message ?: "Missing RTSP password", true)
                    return@launch
                }
                DirectLanRtspEngine.probeStream(directUrl, 6000).fold(
                    onSuccess = { info -> showToast("Camera Online (Wi-Fi)", info.message) },
                    onFailure = { err ->
                        showToast(
                            "Camera Unreachable on Wi-Fi",
                            "${err.message ?: "Connection failed"}. Make sure your phone is connected to the camera's Wi-Fi.",
                            true
                        )
                    }
                )
                return@launch
            }

            showToast("Testing RTSP Link...", "Probing ${court.name} (${court.cameraIp ?: "RTSP"})...")
            apiClient.testCameraConnection(
                courtId = court.id,
                ip = court.cameraIp,
                port = court.cameraPort,
                rtspUrl = court.cameraRtspUrl,
                snapshotUrl = court.cameraSnapshotUrl,
                username = court.cameraUsername,
                password = null
            ).fold(
                onSuccess = { msg -> showToast("Camera Online", msg) },
                onFailure = { err -> showToast("Camera Unreachable", err.message ?: "Probe failed", true) }
            )
        }
    }

    fun testDraftCameraLink(
        editingCourt: Court?,
        ip: String,
        port: Int,
        rtspUrl: String,
        snapshotUrl: String,
        username: String,
        password: String
    ) {
        viewModelScope.launch {
            if (DirectLanRtspEngine.isCourtOnPrivateLan(ip, rtspUrl)) {
                showToast("Testing Wi-Fi RTSP...", "Probing ${ip.ifBlank { "camera" }}:$port directly from phone...")
                val effectivePw = password.takeIf { it.isNotEmpty() }
                    ?: editingCourt?.id?.let { lanRtspPrefs.getString("cam_pw_$it", null) }
                    ?: ip.trim().takeIf { it.isNotEmpty() }?.let { lanRtspPrefs.getString("cam_pw_ip_$it", null) }

                var candidateUrl = DirectLanRtspEngine.buildFullRtspUrl(
                    rawRtspUrl = rtspUrl,
                    ip = ip,
                    port = port,
                    username = username,
                    password = effectivePw
                )
                if ((candidateUrl.isNullOrBlank() || DirectLanRtspEngine.hasMaskedPassword(candidateUrl)) && editingCourt != null) {
                    candidateUrl = resolveDirectLanRtspUrl(editingCourt, effectivePw).getOrNull()
                        ?.let { base ->
                            if (ip.isNotBlank()) RtspUrlHelper.syncRtspFromIpPort(base, ip, port.toString()) else base
                        }
                }

                if (candidateUrl.isNullOrBlank() || DirectLanRtspEngine.hasMaskedPassword(candidateUrl)) {
                    showToast("Password Required", "Enter the camera password in the Password field to test this RTSP stream.", true)
                    return@launch
                }

                DirectLanRtspEngine.probeStream(candidateUrl, 6000).fold(
                    onSuccess = { info -> showToast("Camera Online (Wi-Fi)", info.message) },
                    onFailure = { err ->
                        showToast("Wi-Fi RTSP Probe Failed", err.message ?: "Camera did not respond on Wi-Fi.", true)
                    }
                )
                return@launch
            }

            showToast("Testing RTSP Link...", "Probing ${ip.ifBlank { "RTSP camera" }}...")
            apiClient.testCameraConnection(
                courtId = editingCourt?.id,
                ip = ip,
                port = port,
                rtspUrl = rtspUrl,
                snapshotUrl = snapshotUrl,
                username = username,
                password = password.takeIf { it.isNotEmpty() }
            ).fold(
                onSuccess = { msg -> showToast("Camera Online", msg) },
                onFailure = { err -> showToast("Camera Unreachable", err.message ?: "Probe failed", true) }
            )
        }
    }

    fun scanLanCameras(forceRefresh: Boolean = true) {
        val cur = _uiState.value
        if (cur.isScanningLan) return
        if (!forceRefresh && cur.discoveredCameras.isNotEmpty()) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isScanningLan = true,
                    lanScanStatus = "Scanning court Wi-Fi via ONVIF & RTSP (port 554/8554)..."
                )
            }
            val t0 = System.currentTimeMillis()
            val localDef = async { LanCameraScanner.discoverLocalLanCameras(dinkApp) }
            val serverDef = async { apiClient.discoverServerCameras() }

            val localCams = localDef.await()
            val serverCams = serverDef.await()

            val mergedByIp = LinkedHashMap<String, DiscoveredCamera>()
            (localCams + serverCams).forEach { cam ->
                if (!mergedByIp.containsKey(cam.ip)) {
                    mergedByIp[cam.ip] = cam
                }
            }
            val combined = mergedByIp.values.toList()
            val elapsedSec = String.format("%.1fs", (System.currentTimeMillis() - t0) / 1000.0)
            val statusText = if (combined.isNotEmpty()) {
                "Found ${combined.size} CCTV camera(s) ($elapsedSec). Select one to auto-fill IP & RTSP."
            } else {
                "No ONVIF/RTSP cameras responded ($elapsedSec). You can enter the camera IP manually below."
            }

            _uiState.update {
                it.copy(
                    isScanningLan = false,
                    discoveredCameras = combined,
                    lanScanStatus = statusText
                )
            }
        }
    }

    // ================= LIBRARY, PLAYBACK, CLOUD & EMAIL =================

    fun setLibraryFilter(filter: String) {
        _uiState.update { it.copy(libraryFilter = filter) }
    }

    fun refreshRecordings() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingLibrary = true) }
            val res = apiClient.getRecordings("all", "all")
            _uiState.update { it.copy(isRefreshingLibrary = false) }
            res.onSuccess { (list, ffmpeg) ->
                _uiState.update { it.copy(recordings = list, ffmpegAvailable = ffmpeg) }
                if (list.any { it.status == "processing" }) {
                    scheduleProcessingPoll()
                }
            }
        }
    }

    fun openPlaybackForRecording(rec: RecordingItem) {
        val streamUrl = when {
            !rec.localVideoUrl.isNullOrBlank() -> apiClient.resolveUrl(rec.localVideoUrl)
            !rec.gcsUrl.isNullOrBlank() && rec.gdriveFileId.isNullOrBlank() -> rec.gcsUrl
            else -> null
        }
        val watchPortal = if (!rec.gdriveFileId.isNullOrBlank() || !rec.gdriveWebViewUrl.isNullOrBlank()) {
            apiClient.resolveUrl("/recordings/${rec.id}/watch")
        } else null

        val target = PlaybackTarget(
            title = rec.title ?: if (rec.isHighlight) "Highlight Clip" else "${rec.courtName} Match",
            subtitle = "${rec.courtName} • ${FormatUtils.formatDuration(rec.durationSeconds)}${if (!rec.gdriveFileId.isNullOrBlank()) " • Google Drive" else ""}",
            isHighlight = rec.isHighlight,
            videoUrl = streamUrl,
            gdriveFileId = if (streamUrl == null) rec.gdriveFileId else null,
            watchPortalUrl = watchPortal,
            isPhysicallyCut = rec.isPhysicallyCut || !rec.isHighlight,
            highlightStartSec = rec.highlightStartSeconds ?: 0.0,
            highlightEndSec = rec.highlightEndSeconds ?: rec.durationSeconds.toDouble()
        )
        _uiState.update { it.copy(playbackTarget = target) }
    }

    fun openPlaybackForOfflineEntity(item: PendingUploadEntity) {
        val target = PlaybackTarget(
            title = "${item.courtName} Match (Offline Copy)",
            subtitle = "${FormatUtils.formatDuration(item.durationSeconds)} • ${FormatUtils.formatFileSize(item.fileSizeBytes)}",
            localFilePath = item.localFilePath
        )
        _uiState.update { it.copy(playbackTarget = target) }
    }

    fun closePlaybackModal() {
        _uiState.update { it.copy(playbackTarget = null) }
    }

    fun uploadRecordingToDrive(recordingId: String) {
        viewModelScope.launch {
            showToast("Uploading to Google Drive...", "Streaming video in 8 MB chunks to Google Drive...")
            apiClient.uploadToGoogleDrive(recordingId).fold(
                onSuccess = { msg ->
                    showToast("Saved to Google Drive", msg)
                    refreshRecordings()
                },
                onFailure = { err ->
                    showToast("Drive Upload Failed", err.message ?: "Google Drive error", true)
                }
            )
        }
    }

    fun sendRecordingEmailLinks(recordingId: String, email: String) {
        val invalid = FormatUtils.findInvalidEmail(email)
        if (invalid != null) {
            showToast("Invalid Email", if (invalid.isEmpty()) "Enter at least one email." else "Invalid: $invalid", true)
            return
        }
        viewModelScope.launch {
            showToast("Sending Download Links...", "Preparing branded email for $email...")
            apiClient.sendRecordingEmail(recordingId, email).fold(
                onSuccess = { msg ->
                    showToast("Download Links Sent", msg)
                    refreshRecordings()
                },
                onFailure = { err ->
                    showToast("Email Delivery Failed", err.message ?: "Unable to send email", true)
                }
            )
        }
    }

    fun downloadRecordingToDevice(rec: RecordingItem) {
        runCatching {
            val url = apiClient.resolveUrl("/recordings/${rec.id}/download")
            val dm = dinkApp.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val cleanTitle = (rec.title ?: rec.courtName).replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val fileName = "DinkCam_${cleanTitle}_${rec.id.take(6)}.mp4"

            val req = DownloadManager.Request(Uri.parse(url))
                .setTitle(rec.title ?: "DinkCam Video")
                .setDescription("Downloading match video from DinkCam")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)

            // Forward session cookie if present
            Uri.parse(apiClient.baseUrl)?.let {
                val cookies = dinkApp.cookieJar.loadForRequest(
                    okhttp3.HttpUrl.Builder()
                        .scheme(it.scheme ?: "http")
                        .host(it.host ?: "localhost")
                        .apply { if (it.port > 0) port(it.port) }
                        .build()
                )
                if (cookies.isNotEmpty()) {
                    req.addRequestHeader("Cookie", cookies.joinToString("; ") { c -> "${c.name}=${c.value}" })
                }
            }

            dm.enqueue(req)
            showToast("Download Started", "Saving $fileName to Downloads...")
        }.onFailure { err ->
            showToast("Download Error", err.message ?: "Could not enqueue download", true)
        }
    }

    fun deleteRecording(recordingId: String) {
        viewModelScope.launch {
            apiClient.deleteRecording(recordingId).fold(
                onSuccess = {
                    showToast("Deleted", "Recording and highlight clips removed.")
                    refreshRecordings()
                },
                onFailure = { err ->
                    showToast("Delete Error", err.message ?: "Unable to delete recording", true)
                }
            )
        }
    }

    // ================= SETTINGS =================

    fun saveSettingsMap(updatedFields: Map<String, String>) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingSettings = true) }
            val res = apiClient.saveSettings(updatedFields)
            _uiState.update { it.copy(isSavingSettings = false) }
            res.fold(
                onSuccess = { fresh ->
                    _uiState.update { cur ->
                        val nextUser = cur.currentUser?.copy(
                            mailFromName = fresh["mail_from_name"] ?: cur.currentUser.mailFromName
                        )
                        cur.copy(settings = fresh, currentUser = nextUser)
                    }
                    val isAdmin = _uiState.value.currentUser?.isAdmin == true
                    showToast(
                        "Settings Saved",
                        if (isAdmin) "Global storage, highlight engine, and SMTP settings updated."
                        else "Email From Display Name updated for your account!"
                    )
                },
                onFailure = { err ->
                    showToast("Settings Error", err.message ?: "Could not save settings", true)
                }
            )
        }
    }

    fun sendTestEmail(toEmail: String, overrides: Map<String, String>) {
        if (FormatUtils.findInvalidEmail(toEmail) != null) {
            showToast("Invalid Email", "Enter a valid test recipient email address.", true)
            return
        }
        viewModelScope.launch {
            showToast("Sending Test Email...", "Testing delivery to $toEmail...")
            apiClient.testEmailSettings(toEmail, overrides).fold(
                onSuccess = { msg -> showToast("Email Test Succeeded", msg) },
                onFailure = { err -> showToast("Email Test Failed", err.message ?: "SMTP error", true) }
            )
        }
    }

    fun testGoogleDriveConnection(pendingSettings: Map<String, String>) {
        viewModelScope.launch {
            apiClient.saveSettings(pendingSettings)
            showToast("Testing Google Drive...", "Verifying OAuth refresh token & folder...")
            apiClient.testGoogleDrive().fold(
                onSuccess = { msg -> showToast("Google Drive Connected", msg) },
                onFailure = { err -> showToast("Drive Test Failed", err.message ?: "Not connected", true) }
            )
        }
    }

    fun disconnectGoogleDrive() {
        viewModelScope.launch {
            apiClient.disconnectGoogleDrive().fold(
                onSuccess = { fresh ->
                    _uiState.update { it.copy(settings = fresh) }
                    showToast("Disconnected", "Google Drive disconnected.")
                },
                onFailure = { err ->
                    showToast("Error", err.message ?: "Could not disconnect", true)
                }
            )
        }
    }

    fun testGcsConnection(settingsPayload: Map<String, String>) {
        viewModelScope.launch {
            showToast("Testing GCS...", "Connecting to Google Cloud Storage...")
            apiClient.testGcsSettings(settingsPayload).fold(
                onSuccess = { msg -> showToast("GCS Connected", msg) },
                onFailure = { err -> showToast("GCS Test Failed", err.message ?: "Failed", true) }
            )
        }
    }

    fun purgeExpiredVideosNow() {
        viewModelScope.launch {
            showToast("Purging Expired Videos...", "Scanning Google Drive & local storage...")
            apiClient.pruneExpiredNow().fold(
                onSuccess = { msg ->
                    showToast("Retention Cleanup Complete", msg)
                    refreshRecordings()
                },
                onFailure = { err ->
                    showToast("Cleanup Error", err.message ?: "Failed", true)
                }
            )
        }
    }

    fun changePassword(current: String, next: String, confirm: String, onCleared: () -> Unit) {
        if (next.length < 6) {
            showToast("Password Too Short", "New password must be at least 6 characters.", true)
            return
        }
        if (next != confirm) {
            showToast("Password Mismatch", "New password and confirmation do not match.", true)
            return
        }
        viewModelScope.launch {
            apiClient.updatePassword(current, next, confirm).fold(
                onSuccess = { msg ->
                    onCleared()
                    showToast("Password Updated", msg)
                },
                onFailure = { err ->
                    showToast("Update Failed", err.message ?: "Incorrect current password", true)
                }
            )
        }
    }

    // ================= SUPER ADMIN OPERATIONS =================

    fun refreshAdminDashboard() {
        if (_uiState.value.currentUser?.isAdmin != true) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingAdmin = true) }
            val res = apiClient.getAdminDashboard()
            _uiState.update { it.copy(isLoadingAdmin = false) }
            res.onSuccess { (users, stats) ->
                _uiState.update { it.copy(adminUsers = users, adminStats = stats) }
            }
        }
    }

    fun toggleAdminUserLogin(userId: Int, allow: Boolean) {
        viewModelScope.launch {
            apiClient.toggleUserLogin(userId, allow).fold(
                onSuccess = { msg ->
                    showToast(if (allow) "Login Allowed" else "Login Blocked", msg)
                    refreshAdminDashboard()
                },
                onFailure = { err ->
                    showToast("Error", err.message ?: "Could not toggle login", true)
                }
            )
        }
    }

    fun quickExtendSubscription(userId: Int, action: String) {
        viewModelScope.launch {
            apiClient.updateUserSubscription(userId = userId, action = action, enableLogin = true).fold(
                onSuccess = { msg ->
                    showToast("Subscription Updated", msg)
                    refreshAdminDashboard()
                },
                onFailure = { err ->
                    showToast("Error", err.message ?: "Failed updating subscription", true)
                }
            )
        }
    }

    fun saveCustomSubscription(
        userId: Int,
        planName: String,
        status: String,
        endsAt: String?,
        enableLogin: Boolean,
        amount: Double,
        paymentRef: String,
        notes: String,
        onSaved: () -> Unit
    ) {
        viewModelScope.launch {
            apiClient.updateUserSubscription(
                userId = userId,
                action = "custom",
                planName = planName,
                status = status,
                endsAt = endsAt,
                enableLogin = enableLogin,
                amount = amount,
                paymentReference = paymentRef,
                notes = notes
            ).fold(
                onSuccess = { msg ->
                    onSaved()
                    showToast("Subscription Saved", msg)
                    refreshAdminDashboard()
                },
                onFailure = { err ->
                    showToast("Error", err.message ?: "Could not save subscription", true)
                }
            )
        }
    }

    fun saveAdminUserAccount(
        userId: Int?,
        name: String,
        username: String?,
        email: String,
        password: String?,
        mailFromName: String?,
        role: String,
        maxCourts: Int,
        canLogin: Boolean,
        subPlan: String?,
        subStatus: String?,
        subDays: Int?,
        onSaved: () -> Unit
    ) {
        viewModelScope.launch {
            apiClient.saveAdminUser(
                userId = userId,
                name = name,
                username = username,
                email = email,
                password = password,
                mailFromName = mailFromName,
                role = role,
                maxCourts = maxCourts,
                canLogin = canLogin,
                subscriptionPlan = subPlan,
                subscriptionStatus = subStatus,
                subscriptionDays = subDays
            ).fold(
                onSuccess = { msg ->
                    onSaved()
                    showToast("Account Saved", msg)
                    refreshAdminDashboard()
                },
                onFailure = { err ->
                    showToast("Validation Error", err.message ?: "Failed saving user", true)
                }
            )
        }
    }

    fun deleteAdminUserAccount(userId: Int) {
        viewModelScope.launch {
            apiClient.deleteAdminUser(userId).fold(
                onSuccess = { msg ->
                    showToast("Account Deleted", msg)
                    refreshAdminDashboard()
                },
                onFailure = { err ->
                    showToast("Delete Error", err.message ?: "Could not delete user", true)
                }
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        audioDetector.stopIdleVisualizer()
        directLanRecorder.stopAll()
        cameraController.release()
    }
}
