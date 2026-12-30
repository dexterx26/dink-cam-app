package com.dinkcam.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.view.PreviewView
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.dinkcam.app.media.DirectLanRtspEngine
import com.dinkcam.app.model.Court
import com.dinkcam.app.model.CourtRecordingSession
import com.dinkcam.app.model.MatchPreset
import com.dinkcam.app.model.RecordingPhase
import com.dinkcam.app.ui.MainUiState
import com.dinkcam.app.ui.MainViewModel
import com.dinkcam.app.ui.components.DinkPillBadge
import com.dinkcam.app.ui.components.DinkResponsiveContainer
import com.dinkcam.app.ui.components.DinkResponsiveFormDialog
import com.dinkcam.app.ui.components.DinkSectionCard
import com.dinkcam.app.ui.components.DinkTextField
import com.dinkcam.app.ui.components.FormatUtils
import com.dinkcam.app.ui.theme.DinkAmber
import com.dinkcam.app.ui.theme.DinkBorder
import com.dinkcam.app.ui.theme.DinkCard
import com.dinkcam.app.ui.theme.DinkCyan
import com.dinkcam.app.ui.theme.DinkCyanButton
import com.dinkcam.app.ui.theme.DinkEmerald
import com.dinkcam.app.ui.theme.DinkHeader
import com.dinkcam.app.ui.theme.DinkRed
import com.dinkcam.app.ui.theme.DinkRose
import com.dinkcam.app.ui.theme.DinkSlateDark
import com.dinkcam.app.ui.theme.DinkTextMuted
import com.dinkcam.app.ui.theme.DinkTextPrimary
import com.dinkcam.app.ui.theme.DinkTextSecondary
import kotlinx.coroutines.delay

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecordScreen(
    state: MainUiState,
    viewModel: MainViewModel,
    onOpenAddCourt: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activeCourt = state.activeCourt
    val session = state.activeSession ?: CourtRecordingSession(courtId = activeCourt?.id.orEmpty())

    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val previewViewRef = remember { mutableStateOf<PreviewView?>(null) }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val camGranted = grants[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        hasCameraPerm = camGranted
        if (camGranted) {
            previewViewRef.value?.let { pv ->
                viewModel.bindLocalCameraPreview(lifecycleOwner, pv)
            }
        }
    }

    // Golden flash animation on highlight detection
    var flashActive by remember { mutableStateOf(false) }
    LaunchedEffect(state.highlightFlashEpochMs) {
        if (state.highlightFlashEpochMs > 0L) {
            flashActive = true
            delay(650)
            flashActive = false
        }
    }
    val flashOverlayColor by animateColorAsState(
        targetValue = if (flashActive) DinkAmber.copy(alpha = 0.35f) else Color.Transparent,
        animationSpec = tween(350),
        label = "highlightFlash"
    )

    val pulseTransition = rememberInfiniteTransition(label = "recPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.45f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "pulseAlpha"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 14.dp)
    ) {
        DinkResponsiveContainer(maxWidth = 760.dp) {
            // 1. Court Selection Carousel
            DinkSectionCard {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.Place, null, tint = DinkCyan, modifier = Modifier.size(16.dp))
                            Text(
                                text = "SELECT COURT TO RECORD",
                                color = DinkTextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        if (state.activeRecordingsCount > 0) {
                            DinkPillBadge(
                                text = "${state.activeRecordingsCount} ${if (state.activeRecordingsCount == 1) "Court" else "Courts"} Recording",
                                textColor = DinkRed,
                                backgroundColor = DinkRed.copy(alpha = 0.16f),
                                dotColor = DinkRed
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onOpenAddCourt() },
                        shape = RoundedCornerShape(10.dp),
                        color = DinkCyan.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, DinkCyan.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Default.AddCircleOutline, null, tint = DinkCyan, modifier = Modifier.size(15.dp))
                            Text("Add Court", color = DinkCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                state.courts.forEach { court ->
                    val isSelected = activeCourt?.id == court.id
                    val courtSess = state.sessions[court.id]
                    val isRec = courtSess?.isRecording == true
                    CourtCarouselPill(
                        court = court,
                        isSelected = isSelected,
                        isRecording = isRec,
                        elapsedSeconds = courtSess?.elapsedSeconds ?: 0,
                        pulseAlpha = pulseAlpha,
                        onClick = { viewModel.selectCourt(court.id) }
                    )
                }
            }
        }

        // 2. 16:9 Live Court Viewfinder Frame
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(22.dp))
                .background(DinkSlateDark)
                .border(1.5.dp, DinkBorder, RoundedCornerShape(22.dp))
        ) {
            if (activeCourt == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Add a court to begin recording", color = DinkTextSecondary, fontSize = 13.sp)
                }
            } else if (activeCourt.isLocalCamera) {
                if (hasCameraPerm) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            PreviewView(ctx).apply {
                                scaleType = PreviewView.ScaleType.FILL_CENTER
                                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                                previewViewRef.value = this
                                viewModel.bindLocalCameraPreview(lifecycleOwner, this)
                            }
                        }
                    )
                } else {
                    // Camera Standby Permission Prompt
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Surface(
                            modifier = Modifier.size(54.dp),
                            shape = RoundedCornerShape(16.dp),
                            color = DinkCard,
                            border = BorderStroke(1.dp, DinkBorder)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.VideocamOff, null, tint = DinkTextMuted, modifier = Modifier.size(26.dp))
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "${activeCourt.name} Camera Standby",
                            color = DinkTextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "Tap below to grant Camera & Microphone access for court recording and smart paddle rally detection.",
                            color = DinkTextSecondary,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                        )
                        Button(
                            onClick = {
                                permLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.CAMERA,
                                        Manifest.permission.RECORD_AUDIO
                                    )
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = DinkCyanButton, contentColor = DinkHeader)
                        ) {
                            Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Enable Court Camera", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                        }
                    }
                }
            } else {
                // RTSP / Network CCTV Live HLS Stream Viewfinder
                RtspLiveStreamViewfinder(
                    court = activeCourt,
                    state = state,
                    viewModel = viewModel
                )
            }

            // Golden Highlight Flash Overlay
            if (flashOverlayColor != Color.Transparent) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(flashOverlayColor)
                )
            }

            // Top-Left Live Recording Phase & Timer Overlay
            if (session.isRecording) {
                val phase = RecordingPhase.resolve(session.elapsedSeconds, session.selectedPreset)
                val phaseColor = when (phase) {
                    RecordingPhase.WARM_UP_BUFFER -> DinkAmber
                    RecordingPhase.COOLDOWN_BUFFER -> DinkCyan
                    RecordingPhase.MATCH_ACTIVE -> DinkEmerald
                }
                val dotColor = when (phase) {
                    RecordingPhase.WARM_UP_BUFFER -> DinkAmber
                    RecordingPhase.COOLDOWN_BUFFER -> DinkCyan
                    RecordingPhase.MATCH_ACTIVE -> DinkRed
                }

                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = DinkHeader.copy(alpha = 0.9f),
                    border = BorderStroke(1.dp, DinkBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .alpha(pulseAlpha)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Column {
                            Text(
                                text = phase.label.uppercase(),
                                color = phaseColor,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black
                            )
                            Text(
                                text = FormatUtils.formatDuration(session.elapsedSeconds),
                                color = DinkTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }

            // Top-Right Highlight Counter Pill
            if (session.isRecording || session.highlights.isNotEmpty()) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = DinkAmber.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, Color(0xFFFCD34D))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.Bolt, null, tint = DinkHeader, modifier = Modifier.size(14.dp))
                        Text(
                            text = "${session.highlights.size} ${if (session.highlights.size == 1) "Highlight" else "Highlights"}",
                            color = DinkHeader,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            // Bottom Live Audio Visualizer Bar
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(5.dp)
                    .background(DinkHeader.copy(alpha = 0.65f))
            ) {
                val fraction = (state.audioLevelPercent / 100f).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fraction)
                        .background(Brush.horizontalGradient(listOf(DinkCyan, DinkAmber)))
                )
            }
        }

        // 3. Camera Source & Microphone Bar (for Phone Camera Courts)
        if (activeCourt?.isLocalCamera == true) {
            DinkSectionCard {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Camera: ${if (state.useFrontCamera) "Front Lens" else "Rear Court Lens"}",
                        color = DinkTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { viewModel.switchPhoneCameraLens() },
                            modifier = Modifier.heightIn(min = 44.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, DinkBorder)
                        ) {
                            Icon(Icons.Default.Cameraswitch, null, tint = DinkCyan, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Flip", color = DinkTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = { viewModel.toggleMicrophone() },
                            modifier = Modifier.heightIn(min = 44.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, if (state.isMicEnabled) DinkBorder else DinkRose.copy(alpha = 0.5f))
                        ) {
                            Icon(
                                imageVector = if (state.isMicEnabled) Icons.Default.Mic else Icons.Default.MicOff,
                                contentDescription = null,
                                tint = if (state.isMicEnabled) DinkEmerald else DinkRose,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (state.isMicEnabled) "Mic Active" else "Muted",
                                color = if (state.isMicEnabled) DinkTextPrimary else DinkRose,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // 4. Match Duration Presets (2x2 Grid)
        DinkSectionCard {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "MATCH DURATION PRESET",
                    color = DinkTextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.Shield, null, tint = DinkAmber, modifier = Modifier.size(13.dp))
                    Text(
                        text = "+30s Start & 30s End Buffer",
                        color = DinkAmber,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            val presets = MatchPreset.entries
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.chunked(2).forEach { rowPresets ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowPresets.forEach { preset ->
                            val isSelected = session.selectedPreset == preset
                            PresetCard(
                                preset = preset,
                                isSelected = isSelected,
                                modifier = Modifier.weight(1f),
                                onClick = { viewModel.selectPreset(preset) }
                            )
                        }
                    }
                }
            }
        }

        // 5. Per-Recording Recipient Email Card
        DinkSectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Email, null, tint = DinkCyan, modifier = Modifier.size(15.dp))
                    Text(
                        text = "SEND DOWNLOAD LINKS AFTER RECORDING",
                        color = DinkTextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Text(
                    text = activeCourt?.name ?: "Court 1",
                    color = DinkCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            DinkTextField(
                value = session.recipientEmail,
                onValueChange = { viewModel.updateRecipientEmail(it) },
                label = "",
                placeholder = "player@example.com (comma-separate multiple emails)",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
            )
            Text(
                text = "When this court's recording stops, download links for the full match and all spliced highlight clips will be emailed automatically.",
                color = DinkTextSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }

        // 6. Primary START / LOCKED / STOP Action Bar + Manual Highlight Bookmark Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val courtUpper = (activeCourt?.name ?: "MATCH").uppercase()
            val btnColor = when {
                session.isStarting -> DinkBorder
                session.isRecording && session.isLocked -> DinkAmber.copy(alpha = 0.7f)
                session.isRecording -> DinkCard
                else -> DinkRed
            }

            Button(
                onClick = {
                    if (activeCourt?.isLocalCamera == true && !hasCameraPerm) {
                        permLauncher.launch(
                            arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                        )
                    } else {
                        viewModel.onToggleRecordingClicked()
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .height(56.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = btnColor,
                    contentColor = Color.White
                ),
                border = if (session.isRecording && !session.isLocked) BorderStroke(1.5.dp, DinkRose) else null
            ) {
                when {
                    session.isStarting -> {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = DinkCyan, strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("STARTING ($courtUpper)...", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                    }
                    session.isRecording && session.isLocked -> {
                        Icon(Icons.Default.Lock, null, tint = Color(0xFFFDE68A), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "LOCKED (${FormatUtils.formatDuration(session.selectedPreset.totalSec)})",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp
                        )
                    }
                    session.isRecording -> {
                        Icon(Icons.Default.Stop, null, tint = DinkRose, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("STOP ($courtUpper)", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                    }
                    else -> {
                        Icon(Icons.Default.FiberManualRecord, null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("START RECORDING ($courtUpper)", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                    }
                }
            }

            if (session.isRecording) {
                Button(
                    onClick = { viewModel.bookmarkHighlightManually() },
                    modifier = Modifier.height(56.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DinkAmber,
                        contentColor = DinkHeader
                    )
                ) {
                    Icon(Icons.Default.Bolt, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Clip", fontWeight = FontWeight.Black, fontSize = 13.sp)
                }
            }
        }

        // 7. Live Upload Progress Banner
        if (state.uploadBannerVisible) {
            DinkSectionCard(
                containerColor = DinkCard,
                borderColor = DinkCyan.copy(alpha = 0.45f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = state.uploadBannerText,
                        color = DinkCyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${state.uploadBannerPercent}%",
                        color = DinkTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                LinearProgressIndicator(
                    progress = { (state.uploadBannerPercent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = DinkCyan,
                    trackColor = DinkHeader
                )
            }
        }

        // 8. Live Match Highlights Reel Card
        DinkSectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.AutoAwesome, null, tint = DinkAmber, modifier = Modifier.size(16.dp))
                    Text(
                        text = "MATCH HIGHLIGHTS",
                        color = DinkTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                DinkPillBadge(
                    text = "${session.highlights.size} Bookmarked",
                    textColor = DinkAmber,
                    backgroundColor = DinkAmber.copy(alpha = 0.12f)
                )
            }

            HorizontalDivider(color = DinkBorder)

            if (session.highlights.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.AutoAwesome, null, tint = DinkTextMuted, modifier = Modifier.size(28.dp))
                    Text("No highlights detected yet", color = DinkTextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Smart audio rally peaks and manual Clip taps appear here during recording.",
                        color = DinkTextMuted,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                Column(
                    modifier = Modifier.heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    session.highlights.forEach { hl ->
                        val isSmart = hl.detectedBy == "auto_smart"
                        val accent = if (isSmart) DinkAmber else DinkCyan
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = DinkCard,
                            border = BorderStroke(1.dp, DinkBorder)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(accent.copy(alpha = 0.18f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isSmart) Icons.Default.Bolt else Icons.Default.Star,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Column {
                                        Text(hl.title, color = DinkTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        val clipSec = (hl.endSeconds - hl.startSeconds).toInt()
                                        Text(
                                            "${FormatUtils.formatDuration(hl.startSeconds.toInt())} - ${FormatUtils.formatDuration(hl.endSeconds.toInt())} (${clipSec}s clip)",
                                            color = DinkTextSecondary,
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                                DinkPillBadge(
                                    text = if (isSmart) "SMART" else "MANUAL",
                                    textColor = accent,
                                    backgroundColor = DinkHeader
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = DinkBorder)

            val autoOn = state.settings["auto_highlight_enabled"] != "0"
            val clipDur = state.settings["highlight_clip_duration_seconds"] ?: "30"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Auto-Detector: ${if (autoOn) "Active" else "Disabled"}",
                    color = if (autoOn) DinkEmerald else DinkTextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Clip Duration: ${clipDur}s",
                    color = DinkTextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // 9. Match Phase Breakdown Card
        DinkSectionCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Default.Info, null, tint = DinkCyan, modifier = Modifier.size(15.dp))
                Text("Match Phase Breakdown", color = DinkTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            PhaseLegendRow(DinkAmber, "00:00 - 00:30:", "30s Warm-Up Pre-rally Buffer")
            PhaseLegendRow(DinkEmerald, "Active Match:", "Official pickleball game time")
            PhaseLegendRow(DinkCyan, "Final 30s:", "Post-game handshake & cooldown buffer")
        }
        }
    }

    // Pre-Start Recipient Email Dialog (mobile-friendly full-width modal)
    if (state.emailPromptCourtId != null) {
        val promptCourtName = state.courts.firstOrNull { it.id == state.emailPromptCourtId }?.name ?: "this court"
        var modalEmail by remember { mutableStateOf("") }

        DinkResponsiveFormDialog(
            title = "No Email Entered",
            subtitle = "Send download links after recording $promptCourtName",
            onDismiss = { viewModel.dismissEmailPrompt() },
            actions = {
                TextButton(
                    onClick = { viewModel.dismissEmailPrompt() },
                    modifier = Modifier.heightIn(min = 44.dp)
                ) {
                    Text("Cancel", color = DinkTextMuted, fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = { viewModel.confirmEmailPromptAndStart(null) },
                    modifier = Modifier.heightIn(min = 44.dp),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, DinkBorder)
                ) {
                    Text("No Email", color = DinkTextPrimary, fontSize = 12.sp)
                }
                Button(
                    onClick = {
                        if (modalEmail.isBlank()) {
                            viewModel.showToast("Email Required", "Enter an email or tap 'No Email'.", true)
                        } else {
                            viewModel.confirmEmailPromptAndStart(modalEmail)
                        }
                    },
                    modifier = Modifier.heightIn(min = 44.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DinkCyanButton, contentColor = DinkHeader)
                ) {
                    Text("Save & Start", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                }
            }
        ) {
            Text(
                text = "Enter an email below to receive download links for $promptCourtName after recording, or start without an email.",
                color = DinkTextSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
            DinkTextField(
                value = modalEmail,
                onValueChange = { modalEmail = it },
                label = "Player Email(s)",
                placeholder = "player@example.com (comma-separate multiple)",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
            )
        }
    }
}

@Composable
private fun CourtCarouselPill(
    court: Court,
    isSelected: Boolean,
    isRecording: Boolean,
    elapsedSeconds: Int,
    pulseAlpha: Float,
    onClick: () -> Unit
) {
    val bgColor = when {
        isSelected -> DinkCyan.copy(alpha = 0.14f)
        isRecording -> DinkRed.copy(alpha = 0.14f)
        else -> DinkCard
    }
    val borderColor = when {
        isSelected -> DinkCyan
        isRecording -> DinkRed.copy(alpha = 0.65f)
        else -> DinkBorder
    }
    val dotColor = when {
        isRecording -> DinkRed
        isSelected -> DinkCyan
        else -> DinkTextMuted
    }

    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = BorderStroke(1.5.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .alpha(if (isRecording) pulseAlpha else 1f)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = court.name,
                        color = DinkTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (isRecording) {
                        Text(
                            text = "REC ${FormatUtils.formatDuration(elapsedSeconds)}",
                            color = DinkRed,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(DinkRed.copy(alpha = 0.18f))
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = if (court.isLocalCamera) "Phone Camera" else (court.cameraIp ?: "RTSP Camera"),
                    color = DinkTextSecondary,
                    fontSize = 10.sp
                )
            }
        }
    }
}

@Composable
private fun PresetCard(
    preset: MatchPreset,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .heightIn(min = 96.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) DinkCyan.copy(alpha = 0.12f) else DinkCard,
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) DinkCyan else DinkBorder
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = preset.label,
                    color = DinkTextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                if (preset.isLocked) {
                    Icon(Icons.Default.Lock, null, tint = DinkAmber, modifier = Modifier.size(13.dp))
                }
            }
            Text(preset.subtitle, color = DinkTextSecondary, fontSize = 10.sp)
            Text(
                text = preset.badgeText,
                color = if (preset.isLocked) DinkAmber else DinkCyan,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun PhaseLegendRow(dotColor: Color, boldPrefix: String, desc: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = "$boldPrefix $desc",
            color = DinkTextSecondary,
            fontSize = 11.sp
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun RtspLiveStreamViewfinder(
    court: Court,
    state: MainUiState,
    viewModel: MainViewModel
) {
    val context = LocalContext.current
    val streamInfo = state.rtspStreamInfo
    val directRtspUrl = streamInfo?.directRtspUrl?.takeIf { it.isNotBlank() }
    val hlsUrl = streamInfo?.hlsUrl?.takeIf { it.isNotBlank() }?.let { viewModel.apiClient.resolveUrl(it) }
    val playbackKey = directRtspUrl ?: hlsUrl
    val isPrivateLanCourt = DirectLanRtspEngine.isCourtOnPrivateLan(court.cameraIp, court.cameraRtspUrl)

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            playbackKey != null && state.rtspStreamCourtId == court.id -> {
                val exoPlayer = remember(playbackKey) {
                    val mediaSource = if (directRtspUrl != null) {
                        RtspMediaSource.Factory()
                            .setForceUseRtpTcp(true)
                            .setTimeoutMs(8_000L)
                            .createMediaSource(MediaItem.fromUri(directRtspUrl))
                    } else {
                        val dataSourceFactory = OkHttpDataSource.Factory(viewModel.apiClient.okHttpClient)
                        HlsMediaSource.Factory(dataSourceFactory)
                            .setAllowChunklessPreparation(true)
                            .createMediaSource(MediaItem.fromUri(hlsUrl!!))
                    }

                    // Filter out unstable emulator goldfish HEVC/H264 hardware decoders (which throw CodecException 0xe on live RTSP)
                    // and enable automatic software decoder fallback (c2.android.hevc.decoder / c2.android.avc.decoder).
                    val safeCodecSelector = MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
                        val all = MediaCodecUtil.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
                        val nonGoldfish = all.filterNot { it.name.contains("goldfish", ignoreCase = true) }
                        if (nonGoldfish.isNotEmpty()) nonGoldfish else all
                    }
                    val renderersFactory = DefaultRenderersFactory(context)
                        .setEnableDecoderFallback(true)
                        .setMediaCodecSelector(safeCodecSelector)

                    // Disable audio track decoding on the muted live court viewfinder so unsupported CCTV audio codecs never fail playback
                    val trackSelector = DefaultTrackSelector(context).apply {
                        setParameters(
                            buildUponParameters()
                                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                        )
                    }

                    ExoPlayer.Builder(context, renderersFactory)
                        .setTrackSelector(trackSelector)
                        .build()
                        .apply {
                            setMediaSource(mediaSource)
                            volume = 0f
                            playWhenReady = true
                            addListener(object : Player.Listener {
                                override fun onPlayerError(error: PlaybackException) {
                                    viewModel.onDirectExoPlayerError(
                                        courtId = court.id,
                                        message = "RTSP stream interrupted (${error.errorCodeName}). Tap Reconnect to resume."
                                    )
                                }
                            })
                            prepare()
                        }
                }

                DisposableEffect(playbackKey) {
                    onDispose {
                        exoPlayer.release()
                    }
                }

                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            player = exoPlayer
                        }
                    },
                    update = { pv ->
                        if (pv.player !== exoPlayer) pv.player = exoPlayer
                    }
                )
            }

            state.rtspStreamError != null && !court.cameraSnapshotUrl.isNullOrBlank() &&
                court.cameraSnapshotUrl.startsWith("http", ignoreCase = true) -> {
                // Automatic HTTP Snapshot Fallback (refreshes every 2 seconds)
                var tick by remember { mutableStateOf(0L) }
                LaunchedEffect(court.cameraSnapshotUrl) {
                    while (true) {
                        tick = System.currentTimeMillis()
                        delay(2000)
                    }
                }
                AsyncImage(
                    model = "${court.cameraSnapshotUrl}?t=$tick",
                    contentDescription = "${court.name} Snapshot",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            else -> {
                // Connecting / Error Overlay
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    if (state.rtspStreamLoading) {
                        CircularProgressIndicator(color = DinkCyan, strokeWidth = 2.5.dp)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Connecting to ${court.name}...",
                            color = DinkTextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp
                        )
                        Text(
                            text = if (isPrivateLanCourt) {
                                "Connecting directly to ${court.cameraIp ?: "CCTV"} over Court Wi-Fi..."
                            } else {
                                "Starting server-side RTSP to HLS stream relay..."
                            },
                            color = DinkTextSecondary,
                            fontSize = 11.sp
                        )
                    } else {
                        Icon(Icons.Default.Warning, null, tint = DinkRose, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Unable to Stream ${court.name}",
                            color = DinkTextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp
                        )
                        Text(
                            text = state.rtspStreamError ?: "RTSP camera offline",
                            color = DinkTextSecondary,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 6.dp)
                        )
                        Button(
                            onClick = { viewModel.retryRtspStream() },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = DinkCyanButton, contentColor = DinkHeader)
                        ) {
                            Icon(Icons.Default.Refresh, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Reconnect RTSP Stream", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Bottom-Right Live RTSP Codec/Resolution Pill
        if (streamInfo != null) {
            val resTxt = if (streamInfo.width != null && streamInfo.height != null) {
                "${streamInfo.width}x${streamInfo.height}"
            } else "Live"
            val codecTxt = (streamInfo.videoCodec ?: "RTSP").uppercase()
            val modePrefix = if (streamInfo.isDirectLan) "Wi-Fi RTSP Live" else "RTSP Live"

            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { viewModel.retryRtspStream() },
                    shape = RoundedCornerShape(10.dp),
                    color = DinkHeader.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, DinkBorder)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Reconnect",
                        tint = DinkTextPrimary,
                        modifier = Modifier
                            .padding(6.dp)
                            .size(15.dp)
                    )
                }
                DinkPillBadge(
                    text = "$modePrefix • $resTxt ($codecTxt)",
                    textColor = DinkTextPrimary,
                    backgroundColor = DinkHeader.copy(alpha = 0.85f),
                    borderColor = DinkBorder,
                    dotColor = DinkEmerald
                )
            }
        }
    }
}
