package com.dinkcam.app.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.dinkcam.app.data.local.PendingUploadEntity
import com.dinkcam.app.model.RecordingItem
import com.dinkcam.app.ui.MainUiState
import com.dinkcam.app.ui.MainViewModel
import com.dinkcam.app.ui.PlaybackTarget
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
import com.dinkcam.app.ui.theme.DinkIndigo
import com.dinkcam.app.ui.theme.DinkRed
import com.dinkcam.app.ui.theme.DinkRose
import com.dinkcam.app.ui.theme.DinkTextMuted
import com.dinkcam.app.ui.theme.DinkTextPrimary
import com.dinkcam.app.ui.theme.DinkTextSecondary
import kotlinx.coroutines.delay
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(
    state: MainUiState,
    viewModel: MainViewModel
) {
    val context = LocalContext.current
    val expandedDrawers = remember { mutableStateMapOf<String, Boolean>() }
    var emailModalTarget by remember { mutableStateOf<RecordingItem?>(null) }
    var deleteConfirmTarget by remember { mutableStateOf<RecordingItem?>(null) }

    val filteredList = remember(state.recordings, state.libraryFilter) {
        when (state.libraryFilter) {
            "highlights" -> state.recordings.filter { it.isHighlight }
            "matches" -> state.recordings.filter { !it.isHighlight }
            else -> state.recordings
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        DinkResponsiveContainer(maxWidth = 760.dp) {
        // 1. Offline Upload Queue Banner (Room + WorkManager)
        if (state.pendingUploads.isNotEmpty()) {
            DinkSectionCard(
                containerColor = DinkCard,
                borderColor = DinkAmber.copy(alpha = 0.55f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.CloudUpload, null, tint = DinkAmber, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Offline Upload Queue (${state.pendingUploads.size})",
                            color = DinkTextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    DinkPillBadge(
                        text = "AUTO-SYNC",
                        textColor = DinkAmber,
                        backgroundColor = DinkAmber.copy(alpha = 0.14f)
                    )
                }

                state.pendingUploads.forEach { item ->
                    OfflineQueueItemCard(
                        item = item,
                        onPlay = { viewModel.openPlaybackForOfflineEntity(item) },
                        onRetry = { viewModel.retryOfflineUploadNow(item) },
                        onDelete = { viewModel.deleteOfflineUpload(item) }
                    )
                }
            }
        }

        // 2. Library Header & Filter Bar
        DinkSectionCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Recorded Library",
                            color = DinkTextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Full match recordings and physically spliced highlight clips.",
                            color = DinkTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    IconButton(
                        onClick = { viewModel.refreshRecordings() },
                        modifier = Modifier.size(44.dp)
                    ) {
                        if (state.isRefreshingLibrary) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = DinkCyan, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = DinkTextPrimary)
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "all" to "All",
                        "highlights" to "Highlights Only",
                        "matches" to "Matches Only"
                    ).forEach { (key, label) ->
                        val active = state.libraryFilter == key
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { viewModel.setLibraryFilter(key) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) DinkCyanButton else DinkCard,
                            border = BorderStroke(1.dp, if (active) DinkCyan else DinkBorder)
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    color = if (active) DinkHeader else DinkTextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Recordings List
        if (filteredList.isEmpty()) {
            DinkSectionCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.FolderOpen, null, tint = DinkTextMuted, modifier = Modifier.size(38.dp))
                    Text("No recordings found", color = DinkTextSecondary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Record a match to build your court video library and spliced highlights.",
                        color = DinkTextMuted,
                        fontSize = 12.sp
                    )
                }
            }
        } else {
            filteredList.forEach { rec ->
                if (rec.isHighlight) {
                    HighlightClipCard(
                        item = rec,
                        onPlay = { viewModel.openPlaybackForRecording(rec) },
                        onSaveToDrive = { viewModel.uploadRecordingToDrive(rec.id) },
                        onDownload = { viewModel.downloadRecordingToDevice(rec) },
                        onDelete = { deleteConfirmTarget = rec }
                    )
                } else {
                    FullMatchCard(
                        item = rec,
                        isReelExpanded = expandedDrawers[rec.id] == true,
                        onToggleReel = { expandedDrawers[rec.id] = !(expandedDrawers[rec.id] ?: false) },
                        onPlay = { viewModel.openPlaybackForRecording(rec) },
                        onShareDownloadsPortal = {
                            val portalUrl = viewModel.apiClient.resolveUrl("/recordings/${rec.id}/downloads")
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "${rec.courtName} Match Videos — DinkCam")
                                putExtra(Intent.EXTRA_TEXT, "Watch & download your ${rec.courtName} pickleball match & highlights: $portalUrl")
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "Share Match Videos Portal"))
                        },
                        onOpenDrive = {
                            val watchUrl = viewModel.apiClient.resolveUrl("/recordings/${rec.id}/watch")
                            CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(watchUrl))
                        },
                        onSaveToDrive = { viewModel.uploadRecordingToDrive(rec.id) },
                        onEmail = { emailModalTarget = rec },
                        onDownload = { viewModel.downloadRecordingToDevice(rec) },
                        onDelete = { deleteConfirmTarget = rec }
                    )
                }
            }
        }
        }
    }

    // Send Download Links Email Modal
    if (emailModalTarget != null) {
        val rec = emailModalTarget!!
        var emailInput by remember(rec) { mutableStateOf(rec.recipientEmail.orEmpty()) }

        DinkResponsiveFormDialog(
            title = "Send Video Download Links",
            subtitle = rec.courtName,
            onDismiss = { emailModalTarget = null },
            actions = {
                TextButton(
                    onClick = { emailModalTarget = null },
                    modifier = Modifier.heightIn(min = 44.dp)
                ) {
                    Text("Cancel", color = DinkTextSecondary, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = {
                        viewModel.sendRecordingEmailLinks(rec.id, emailInput)
                        emailModalTarget = null
                    },
                    modifier = Modifier.heightIn(min = 44.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DinkCyanButton, contentColor = DinkHeader)
                ) {
                    Text("Send Links", fontWeight = FontWeight.ExtraBold)
                }
            }
        ) {
            Text(
                "Enter email address(es) to receive download links for ${rec.courtName} and all spliced highlight clips:",
                color = DinkTextSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp
            )
            DinkTextField(
                value = emailInput,
                onValueChange = { emailInput = it },
                label = "Recipient Email(s)",
                placeholder = "player@example.com (comma-separate multiple)",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
            )
        }
    }

    // Delete Recording Confirmation Modal
    if (deleteConfirmTarget != null) {
        val rec = deleteConfirmTarget!!
        AlertDialog(
            onDismissRequest = { deleteConfirmTarget = null },
            containerColor = DinkCard,
            title = {
                Text("Delete Recording?", color = DinkTextPrimary, fontWeight = FontWeight.ExtraBold)
            },
            text = {
                Text(
                    "Permanently delete '${rec.title ?: rec.courtName}' and any associated highlight clips from Google Drive and storage?",
                    color = DinkTextSecondary,
                    fontSize = 12.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteRecording(rec.id)
                        deleteConfirmTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DinkRed, contentColor = Color.White)
                ) {
                    Text("Yes, Delete", fontWeight = FontWeight.ExtraBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmTarget = null }) {
                    Text("Cancel", color = DinkTextSecondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OfflineQueueItemCard(
    item: PendingUploadEntity,
    onPlay: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = DinkHeader,
        border = BorderStroke(1.dp, DinkBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${item.courtName} Match (${FormatUtils.formatDuration(item.durationSeconds)})",
                        color = DinkTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "${FormatUtils.formatFileSize(item.fileSizeBytes)} • ${item.statusMessage}",
                        color = if (item.status == PendingUploadEntity.STATUS_FAILED) DinkRose else DinkTextSecondary,
                        fontSize = 11.sp
                    )
                }
                DinkPillBadge(
                    text = item.status,
                    textColor = if (item.status == PendingUploadEntity.STATUS_FAILED) DinkRose else DinkAmber,
                    backgroundColor = DinkCard
                )
            }

            if (item.status == PendingUploadEntity.STATUS_UPLOADING) {
                LinearProgressIndicator(
                    progress = { (item.progressPercent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = DinkCyan,
                    trackColor = DinkCard
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onPlay,
                    modifier = Modifier.heightIn(min = 44.dp),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, DinkBorder)
                ) {
                    Icon(Icons.Default.PlayArrow, null, tint = DinkCyan, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Play Local", color = DinkTextPrimary, fontSize = 12.sp)
                }
                if (item.status != PendingUploadEntity.STATUS_UPLOADING) {
                    Button(
                        onClick = onRetry,
                        modifier = Modifier.heightIn(min = 44.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = DinkAmber, contentColor = DinkHeader)
                    ) {
                        Icon(Icons.Default.CloudUpload, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Sync Now", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = DinkRose)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HighlightClipCard(
    item: RecordingItem,
    onPlay: () -> Unit,
    onSaveToDrive: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit
) {
    DinkSectionCard(
        containerColor = DinkCard,
        borderColor = DinkAmber.copy(alpha = 0.45f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(Icons.Default.Bolt, null, tint = DinkAmber, modifier = Modifier.size(15.dp))
                Text(
                    text = "MATCH HIGHLIGHT CLIP",
                    color = DinkAmber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black
                )
            }
            DinkPillBadge(
                text = if (item.isPhysicallyCut) "✂️ SPLICED (${item.durationSeconds}s)"
                else "${FormatUtils.formatDuration((item.highlightStartSeconds ?: 0.0).toInt())} - ${FormatUtils.formatDuration((item.highlightEndSeconds ?: item.durationSeconds.toDouble()).toInt())}",
                textColor = if (item.isPhysicallyCut) DinkEmerald else DinkAmber,
                backgroundColor = if (item.isPhysicallyCut) DinkEmerald.copy(alpha = 0.16f) else DinkAmber.copy(alpha = 0.14f)
            )
        }

        HorizontalDivider(color = DinkBorder)

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = item.title ?: "Highlight Rally",
                color = DinkTextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = "${item.courtName} • ${FormatUtils.formatIsoDate(item.createdAt)}",
                color = DinkTextSecondary,
                fontSize = 11.sp
            )
        }

        StorageAndMetaBadges(item)

        HorizontalDivider(color = DinkBorder)

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onPlay,
                modifier = Modifier.heightIn(min = 44.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DinkAmber, contentColor = DinkHeader)
            ) {
                Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Play Clip", fontWeight = FontWeight.Black, fontSize = 12.sp)
            }

            if (item.gdriveFileId.isNullOrBlank() && !item.localVideoPath.isNullOrBlank()) {
                OutlinedButton(
                    onClick = onSaveToDrive,
                    modifier = Modifier.heightIn(min = 44.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, DinkEmerald.copy(alpha = 0.4f))
                ) {
                    Icon(Icons.Default.CloudUpload, null, tint = DinkEmerald, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("To Drive", color = DinkEmerald, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            IconButton(onClick = onDownload, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Default.Download, contentDescription = "Download", tint = DinkTextSecondary)
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = DinkRose)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FullMatchCard(
    item: RecordingItem,
    isReelExpanded: Boolean,
    onToggleReel: () -> Unit,
    onPlay: () -> Unit,
    onShareDownloadsPortal: () -> Unit,
    onOpenDrive: () -> Unit,
    onSaveToDrive: () -> Unit,
    onEmail: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit
) {
    DinkSectionCard(
        containerColor = DinkCard,
        borderColor = DinkBorder
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Default.Movie, null, tint = DinkCyan, modifier = Modifier.size(16.dp))
                Text(item.courtName, color = DinkTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            DinkPillBadge(
                text = FormatUtils.formatDuration(item.durationSeconds),
                textColor = DinkTextSecondary,
                backgroundColor = DinkHeader
            )
        }

        HorizontalDivider(color = DinkBorder)

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = item.title ?: "Match Recording",
                color = DinkTextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = "${FormatUtils.formatIsoDate(item.createdAt)} • ${item.presetType.uppercase()} Preset",
                color = DinkTextSecondary,
                fontSize = 11.sp
            )
        }

        if (item.highlights.isNotEmpty()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onToggleReel() },
                shape = RoundedCornerShape(10.dp),
                color = DinkAmber.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, DinkAmber.copy(alpha = 0.25f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.AutoAwesome, null, tint = DinkAmber, modifier = Modifier.size(15.dp))
                        Text(
                            text = "${item.highlights.size} Highlights Bookmarked",
                            color = DinkAmber,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Text(
                        text = if (isReelExpanded) "Hide Reel" else "View Reel",
                        color = DinkCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (isReelExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    item.highlights.forEach { h ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = DinkHeader
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(h.title, color = DinkTextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "${FormatUtils.formatDuration(h.startSeconds.toInt())} - ${FormatUtils.formatDuration(h.endSeconds.toInt())}",
                                    color = DinkTextSecondary,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        StorageAndMetaBadges(item)

        HorizontalDivider(color = DinkBorder)

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onPlay,
                modifier = Modifier.heightIn(min = 44.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DinkCyanButton, contentColor = DinkHeader)
            ) {
                Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Play Match", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
            }

            OutlinedButton(
                onClick = onShareDownloadsPortal,
                modifier = Modifier.heightIn(min = 44.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, DinkAmber.copy(alpha = 0.4f))
            ) {
                Icon(Icons.Default.Share, null, tint = DinkAmber, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("All Videos", color = DinkAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
                onClick = onEmail,
                modifier = Modifier.heightIn(min = 44.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, DinkIndigo.copy(alpha = 0.4f))
            ) {
                Icon(Icons.Default.Email, null, tint = DinkIndigo, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Email", color = DinkIndigo, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }

            if (!item.gdriveWebViewUrl.isNullOrBlank() || !item.gdriveFileId.isNullOrBlank()) {
                OutlinedButton(
                    onClick = onOpenDrive,
                    modifier = Modifier.heightIn(min = 44.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, DinkEmerald.copy(alpha = 0.4f))
                ) {
                    Icon(Icons.Default.OpenInNew, null, tint = DinkEmerald, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Drive", color = DinkEmerald, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            } else if (!item.localVideoPath.isNullOrBlank()) {
                OutlinedButton(
                    onClick = onSaveToDrive,
                    modifier = Modifier.heightIn(min = 44.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, DinkEmerald.copy(alpha = 0.4f))
                ) {
                    Icon(Icons.Default.CloudUpload, null, tint = DinkEmerald, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("To Drive", color = DinkEmerald, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            IconButton(onClick = onDownload, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Default.Download, contentDescription = "Download", tint = DinkTextSecondary)
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = DinkRose)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StorageAndMetaBadges(item: RecordingItem) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        when {
            item.status == "processing" -> {
                DinkPillBadge(
                    text = "Processing & Syncing...",
                    textColor = DinkCyan,
                    backgroundColor = DinkCyan.copy(alpha = 0.14f)
                )
            }
            !item.gdriveFileId.isNullOrBlank() -> {
                DinkPillBadge(
                    text = "Google Drive",
                    textColor = DinkEmerald,
                    backgroundColor = DinkEmerald.copy(alpha = 0.15f)
                )
            }
            item.status == "uploaded" -> {
                DinkPillBadge(
                    text = "Uploaded to Cloud",
                    textColor = DinkEmerald,
                    backgroundColor = DinkEmerald.copy(alpha = 0.15f)
                )
            }
            else -> {
                DinkPillBadge(
                    text = "Saved Locally",
                    textColor = DinkTextSecondary,
                    backgroundColor = DinkHeader
                )
            }
        }

        if (!item.recipientEmail.isNullOrBlank()) {
            DinkPillBadge(
                text = "✉ ${item.recipientEmail.take(24)}",
                textColor = DinkCyan,
                backgroundColor = DinkCyan.copy(alpha = 0.14f)
            )
        }

        FormatUtils.formatExpiryCountdown(item.expiresAt)?.let { (label, sev) ->
            val col = when (sev) {
                2 -> DinkRose
                1 -> DinkAmber
                else -> DinkTextSecondary
            }
            DinkPillBadge(
                text = "⏳ $label",
                textColor = col,
                backgroundColor = if (sev == 0) DinkHeader else col.copy(alpha = 0.15f)
            )
        }

        val sizeTxt = FormatUtils.formatFileSize(item.fileSizeBytes)
        if (sizeTxt.isNotBlank()) {
            Text(
                text = sizeTxt,
                color = DinkTextMuted,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 3.dp)
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VideoPlayerDialog(
    target: PlaybackTarget,
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .widthIn(max = 720.dp),
            shape = RoundedCornerShape(22.dp),
            color = DinkCard,
            border = BorderStroke(1.dp, DinkBorder)
        ) {
            Column {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = target.title,
                            color = DinkTextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = target.subtitle,
                            color = DinkTextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (!target.watchPortalUrl.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = {
                                    CustomTabsIntent.Builder().build()
                                        .launchUrl(context, Uri.parse(target.watchPortalUrl))
                                },
                                modifier = Modifier.heightIn(min = 40.dp),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, DinkEmerald.copy(alpha = 0.4f))
                            ) {
                                Text("Drive", color = DinkEmerald, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(44.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = DinkTextPrimary)
                        }
                    }
                }

                HorizontalDivider(color = DinkBorder)

                // Video Area
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    val mediaUri = when {
                        !target.localFilePath.isNullOrBlank() -> Uri.fromFile(File(target.localFilePath))
                        !target.videoUrl.isNullOrBlank() -> Uri.parse(target.videoUrl)
                        else -> null
                    }

                    if (mediaUri != null) {
                        val exoPlayer = remember(mediaUri) {
                            val okFactory = OkHttpDataSource.Factory(viewModel.apiClient.okHttpClient)
                            val dsFactory = DefaultDataSource.Factory(context, okFactory)
                            ExoPlayer.Builder(context)
                                .setMediaSourceFactory(DefaultMediaSourceFactory(dsFactory))
                                .build()
                                .apply {
                                    setMediaItem(MediaItem.fromUri(mediaUri))
                                    prepare()
                                    if (!target.isPhysicallyCut && target.highlightStartSec > 0.0) {
                                        seekTo((target.highlightStartSec * 1000).toLong())
                                    }
                                    playWhenReady = true
                                }
                        }

                        // Enforce highlight window loop when playing an unspliced master bookmark
                        if (!target.isPhysicallyCut && target.highlightEndSec > target.highlightStartSec) {
                            LaunchedEffect(exoPlayer) {
                                val startMs = (target.highlightStartSec * 1000).toLong()
                                val endMs = (target.highlightEndSec * 1000).toLong()
                                while (true) {
                                    if (exoPlayer.currentPosition >= endMs) {
                                        exoPlayer.seekTo(startMs)
                                        exoPlayer.play()
                                    }
                                    delay(250)
                                }
                            }
                        }

                        DisposableEffect(mediaUri) {
                            onDispose {
                                exoPlayer.release()
                            }
                        }

                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    useController = true
                                    player = exoPlayer
                                }
                            }
                        )
                    } else if (!target.gdriveFileId.isNullOrBlank()) {
                        // Google Drive Embed Preview (matches picklecam.js modalDriveFrame)
                        val previewUrl = "https://drive.google.com/file/d/${target.gdriveFileId}/preview"
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.mediaPlaybackRequiresUserGesture = false
                                    webViewClient = WebViewClient()
                                    webChromeClient = WebChromeClient()
                                    loadUrl(previewUrl)
                                }
                            }
                        )
                    } else {
                        Text("Video stream unavailable.", color = DinkTextSecondary, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
