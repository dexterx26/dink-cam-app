package com.dinkcam.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dinkcam.app.media.RtspDirectProber
import com.dinkcam.app.media.RtspUrlHelper
import com.dinkcam.app.model.Court
import com.dinkcam.app.ui.AppTab
import com.dinkcam.app.ui.MainUiState
import com.dinkcam.app.ui.MainViewModel
import com.dinkcam.app.ui.components.DinkAdaptiveRow
import com.dinkcam.app.ui.components.DinkPillBadge
import com.dinkcam.app.ui.components.DinkResponsiveContainer
import com.dinkcam.app.ui.components.DinkResponsiveFormDialog
import com.dinkcam.app.ui.components.DinkSectionCard
import com.dinkcam.app.ui.components.DinkTextField
import com.dinkcam.app.ui.theme.DinkAmber
import com.dinkcam.app.ui.theme.DinkBorder
import com.dinkcam.app.ui.theme.DinkCard
import com.dinkcam.app.ui.theme.DinkCyan
import com.dinkcam.app.ui.theme.DinkCyanButton
import com.dinkcam.app.ui.theme.DinkEmerald
import com.dinkcam.app.ui.theme.DinkHeader
import com.dinkcam.app.ui.theme.DinkRed
import com.dinkcam.app.ui.theme.DinkRose
import com.dinkcam.app.ui.theme.DinkTextMuted
import com.dinkcam.app.ui.theme.DinkTextPrimary
import com.dinkcam.app.ui.theme.DinkTextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CourtsScreen(
    state: MainUiState,
    viewModel: MainViewModel,
    onOpenAddCourt: () -> Unit,
    onOpenEditCourt: (Court) -> Unit
) {
    var courtPendingDelete by remember { mutableStateOf<Court?>(null) }
    val user = state.currentUser

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        DinkResponsiveContainer(maxWidth = 760.dp) {
        // Header Card
        DinkSectionCard {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Court & Camera Setup",
                            color = DinkTextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        if (user != null && !user.isAdmin) {
                            DinkPillBadge(
                                text = "${state.courts.size} / ${user.maxCourts.coerceAtLeast(1)} Courts",
                                textColor = DinkCyan,
                                backgroundColor = DinkCyan.copy(alpha = 0.14f)
                            )
                        }
                    }
                    Text(
                        text = "Configure multi-court pickleball venues with phone cameras or RTSP network cameras.",
                        color = DinkTextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                Button(
                    onClick = onOpenAddCourt,
                    modifier = Modifier.heightIn(min = 44.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DinkCyanButton, contentColor = DinkHeader)
                ) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add Court", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                }
            }
        }

        // Court Cards
        state.courts.forEach { court ->
            val isRec = state.sessions[court.id]?.isRecording == true
            DinkSectionCard(
                containerColor = DinkCard,
                borderColor = if (isRec) DinkRed.copy(alpha = 0.65f) else DinkBorder
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(if (isRec) DinkRed else DinkEmerald)
                        )
                        Text(
                            text = court.name,
                            color = DinkTextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        if (isRec) {
                            DinkPillBadge(
                                text = "REC",
                                textColor = DinkRed,
                                backgroundColor = DinkRed.copy(alpha = 0.18f)
                            )
                        }
                    }

                    DinkPillBadge(
                        text = if (court.isLocalCamera) "PHONE CAMERA" else "RTSP NETWORK CAM",
                        textColor = if (court.isLocalCamera) DinkCyan else DinkAmber,
                        backgroundColor = if (court.isLocalCamera) DinkCyan.copy(alpha = 0.16f) else DinkAmber.copy(alpha = 0.16f)
                    )
                }

                HorizontalDivider(color = DinkBorder)

                Text(
                    text = court.description?.takeIf { it.isNotBlank() } ?: "Pickleball Court Camera",
                    color = DinkTextSecondary,
                    fontSize = 12.sp
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = DinkHeader,
                    border = BorderStroke(1.dp, DinkBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Camera Source:", color = DinkTextMuted, fontSize = 12.sp)
                            Text(
                                text = court.cameraName ?: if (court.isLocalCamera) "Phone CameraX" else "RTSP Cam",
                                color = DinkTextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (!court.isLocalCamera) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("IP & Port:", color = DinkTextMuted, fontSize = 12.sp)
                                Text(
                                    text = "${court.cameraIp ?: "—"}:${court.cameraPort}",
                                    color = DinkCyan,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("RTSP Stream:", color = DinkTextMuted, fontSize = 12.sp)
                                Text(
                                    text = RtspUrlHelper.maskRtspUrl(court.cameraRtspUrl ?: "/live/ch0"),
                                    color = DinkTextSecondary,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 12.dp)
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = DinkBorder)

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                viewModel.selectCourt(court.id)
                                viewModel.selectTab(AppTab.RECORD)
                            },
                            modifier = Modifier.heightIn(min = 44.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isRec) DinkRed else DinkCyanButton,
                                contentColor = if (isRec) Color.White else DinkHeader
                            )
                        ) {
                            Text(
                                text = if (isRec) "View Recording" else "Record Here",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp
                            )
                        }

                        if (!court.isLocalCamera) {
                            OutlinedButton(
                                onClick = { viewModel.testCameraLink(court) },
                                modifier = Modifier.heightIn(min = 44.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, DinkCyan.copy(alpha = 0.35f))
                            ) {
                                Icon(Icons.Default.Link, null, tint = DinkCyan, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Test Link", color = DinkCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = { onOpenEditCourt(court) },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit", tint = DinkTextSecondary)
                        }
                        IconButton(
                            onClick = { courtPendingDelete = court },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = DinkRose)
                        }
                    }
                }
            }
        }
        }
    }

    if (courtPendingDelete != null) {
        val target = courtPendingDelete!!
        AlertDialog(
            onDismissRequest = { courtPendingDelete = null },
            containerColor = DinkCard,
            title = {
                Text("Delete ${target.name}?", color = DinkTextPrimary, fontWeight = FontWeight.ExtraBold)
            },
            text = {
                Text(
                    "Are you sure you want to remove ${target.name} from your account?",
                    color = DinkTextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteCourt(target.id)
                        courtPendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DinkRed, contentColor = Color.White)
                ) {
                    Text("Yes, Delete", fontWeight = FontWeight.ExtraBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { courtPendingDelete = null }) {
                    Text("Cancel", color = DinkTextSecondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddEditCourtDialog(
    editingCourt: Court?,
    state: MainUiState,
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    val isEdit = editingCourt != null
    var name by remember(editingCourt) {
        mutableStateOf(editingCourt?.name ?: "Court ${state.courts.size + 1}")
    }
    var description by remember(editingCourt) {
        mutableStateOf(editingCourt?.description ?: "Pickleball Court Camera")
    }
    var cameraType by remember(editingCourt) {
        mutableStateOf(if (editingCourt?.isLocalCamera == false) "network" else "local")
    }
    var ip by remember(editingCourt) {
        mutableStateOf(editingCourt?.cameraIp ?: "192.168.0.")
    }
    var portStr by remember(editingCourt) {
        mutableStateOf((editingCourt?.cameraPort?.takeIf { it > 0 } ?: 554).toString())
    }
    var rtspUrl by remember(editingCourt) {
        mutableStateOf(editingCourt?.cameraRtspUrl ?: "/live/ch0")
    }
    var snapshotUrl by remember(editingCourt) {
        mutableStateOf(editingCourt?.cameraSnapshotUrl.orEmpty())
    }
    var username by remember(editingCourt) {
        mutableStateOf(editingCourt?.cameraUsername.orEmpty())
    }
    var password by remember(editingCourt) {
        mutableStateOf("")
    }

    var discoveredMenuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(editingCourt) {
        viewModel.clearRtspProbeStatus()
    }

    LaunchedEffect(cameraType) {
        if (cameraType == "network") {
            viewModel.scanLanCameras(forceRefresh = false)
        }
    }

    DinkResponsiveFormDialog(
        title = if (isEdit) "Edit ${editingCourt?.name}" else "Add New Pickleball Court",
        subtitle = "Configure local phone camera or direct Wi-Fi RTSP camera",
        onDismiss = onDismiss,
        actions = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 44.dp)
            ) {
                Text("Cancel", color = DinkTextSecondary, fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = {
                    if (name.isBlank()) {
                        viewModel.showToast("Name Required", "Please enter a court name.", true)
                        return@Button
                    }
                    viewModel.saveCourt(
                        courtId = editingCourt?.id,
                        name = name,
                        description = description,
                        cameraType = cameraType,
                        cameraIp = ip,
                        cameraPort = portStr.toIntOrNull() ?: 554,
                        cameraRtspUrl = rtspUrl,
                        cameraSnapshotUrl = snapshotUrl,
                        cameraUsername = username,
                        cameraPassword = password,
                        onSuccess = onDismiss
                    )
                },
                modifier = Modifier.heightIn(min = 44.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DinkCyanButton, contentColor = DinkHeader)
            ) {
                Text("Save Court", fontWeight = FontWeight.ExtraBold)
            }
        }
    ) {
        DinkTextField(
            value = name,
            onValueChange = { name = it },
            label = "Court Name *",
            placeholder = "e.g. Court 1, Championship Court"
        )
        DinkTextField(
            value = description,
            onValueChange = { description = it },
            label = "Description",
            placeholder = "e.g. North Side Court"
        )

        // Camera Type Segmented Selector
        Text("Camera Type", color = DinkTextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "local" to "Phone Camera",
                "network" to "RTSP Network Cam"
            ).forEach { (id, label) ->
                val active = cameraType == id
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { cameraType = id },
                    shape = RoundedCornerShape(12.dp),
                    color = if (active) DinkCyan.copy(alpha = 0.16f) else DinkHeader,
                    border = BorderStroke(1.5.dp, if (active) DinkCyan else DinkBorder)
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (active) DinkCyan else DinkTextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (cameraType == "network") {
            HorizontalDivider(color = DinkBorder)

            // Auto-Detected Wi-Fi LAN CCTV Cameras Card
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = DinkHeader,
                border = BorderStroke(1.dp, DinkCyan.copy(alpha = 0.3f))
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.Radar, null, tint = DinkCyan, modifier = Modifier.size(16.dp))
                            Text(
                                "Detected CCTV Cameras (LAN)",
                                color = DinkCyan,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }

                        OutlinedButton(
                            onClick = { viewModel.scanLanCameras(forceRefresh = true) },
                            enabled = !state.isScanningLan,
                            modifier = Modifier.heightIn(min = 40.dp),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, DinkCyan.copy(alpha = 0.35f))
                        ) {
                            if (state.isScanningLan) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    color = DinkCyan,
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Scanning...", color = DinkCyan, fontSize = 11.sp)
                            } else {
                                Icon(Icons.Default.Refresh, null, tint = DinkCyan, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Scan LAN", color = DinkCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Box {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = state.discoveredCameras.isNotEmpty()) {
                                    discoveredMenuOpen = true
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = DinkCard,
                            border = BorderStroke(1.dp, DinkBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (state.discoveredCameras.isEmpty()) {
                                        "Tap 'Scan LAN' to auto-detect cameras..."
                                    } else {
                                        "Select a detected camera (${state.discoveredCameras.size} found)..."
                                    },
                                    color = DinkTextPrimary,
                                    fontSize = 12.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(Icons.Default.ArrowDropDown, null, tint = DinkTextSecondary)
                            }
                        }

                        DropdownMenu(
                            expanded = discoveredMenuOpen,
                            onDismissRequest = { discoveredMenuOpen = false },
                            modifier = Modifier.background(DinkCard)
                        ) {
                            state.discoveredCameras.forEach { cam ->
                                DropdownMenuItem(
                                    text = {
                                        Text(cam.label, color = DinkTextPrimary, fontSize = 13.sp)
                                    },
                                    onClick = {
                                        ip = cam.ip
                                        portStr = cam.port.toString()
                                        rtspUrl = RtspDirectProber.buildFullRtspUrl(
                                            rawRtsp = rtspUrl,
                                            ip = cam.ip,
                                            port = cam.port,
                                            username = username,
                                            password = password
                                        ) ?: "rtsp://${cam.ip}:${cam.port}/live/ch0"
                                        discoveredMenuOpen = false
                                        viewModel.probeAndAutoDetectRtsp(
                                            courtId = editingCourt?.id,
                                            ip = cam.ip,
                                            port = cam.port,
                                            rawRtsp = rtspUrl,
                                            username = username,
                                            password = password,
                                            onWorkingRtspFound = { foundUrl -> rtspUrl = foundUrl }
                                        )
                                    }
                                )
                            }
                        }
                    }

                    Text(state.lanScanStatus, color = DinkTextMuted, fontSize = 11.sp, lineHeight = 15.sp)
                }
            }

            DinkAdaptiveRow(
                breakpoint = 360.dp,
                first = { mod ->
                    DinkTextField(
                        value = ip,
                        onValueChange = {
                            ip = it
                            rtspUrl = RtspUrlHelper.syncRtspFromIpPort(rtspUrl, it, portStr)
                        },
                        label = "Camera IP",
                        placeholder = "192.168.0.108",
                        modifier = mod
                    )
                },
                second = { mod ->
                    DinkTextField(
                        value = portStr,
                        onValueChange = {
                            portStr = it
                            rtspUrl = RtspUrlHelper.syncRtspFromIpPort(rtspUrl, ip, it)
                        },
                        label = "RTSP Port",
                        placeholder = "554",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = mod
                    )
                }
            )

            DinkTextField(
                value = rtspUrl,
                onValueChange = {
                    rtspUrl = it
                    val (parsedIp, parsedPort) = RtspUrlHelper.parseIpAndPortFromRtsp(it)
                    if (parsedIp != null) ip = parsedIp
                    if (parsedPort != null) portStr = parsedPort
                },
                label = "RTSP Stream URL or Path",
                placeholder = "rtsp://admin:pass@192.168.0.108:554/cam/realmonitor?channel=1&subtype=0"
            )

            DinkTextField(
                value = snapshotUrl,
                onValueChange = { snapshotUrl = it },
                label = "Snapshot HTTP URL (Optional Fallback)",
                placeholder = "http://192.168.0.108/cgi-bin/snapshot.cgi"
            )

            DinkAdaptiveRow(
                breakpoint = 360.dp,
                first = { mod ->
                    DinkTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = "Username",
                        placeholder = "admin",
                        modifier = mod
                    )
                },
                second = { mod ->
                    DinkTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = if (isEdit && editingCourt?.hasCameraPassword == true) "Password (Saved)" else "Password",
                        placeholder = if (isEdit) "Leave blank to keep" else "••••••",
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = mod
                    )
                }
            )

            // Direct On-Device RTSP Probe & Auto-Detect Button
            Button(
                onClick = {
                    viewModel.probeAndAutoDetectRtsp(
                        courtId = editingCourt?.id,
                        ip = ip,
                        port = portStr.toIntOrNull() ?: 554,
                        rawRtsp = rtspUrl,
                        username = username,
                        password = password,
                        onWorkingRtspFound = { foundUrl -> rtspUrl = foundUrl }
                    )
                },
                enabled = !state.isProbingRtsp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = DinkEmerald.copy(alpha = 0.18f),
                    contentColor = DinkEmerald
                ),
                border = BorderStroke(1.dp, DinkEmerald.copy(alpha = 0.45f))
            ) {
                if (state.isProbingRtsp) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = DinkEmerald,
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Probing Camera RTSP...", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                } else {
                    Icon(Icons.Default.Link, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Probe & Auto-Detect RTSP URL", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                }
            }

            if (!state.rtspProbeStatus.isNullOrBlank()) {
                val statusColor = when (state.rtspProbeSuccess) {
                    true -> DinkEmerald
                    false -> DinkAmber
                    null -> DinkCyan
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = statusColor.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = state.rtspProbeStatus,
                        color = statusColor,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    viewModel.testDraftCameraLink(
                        editingCourt = editingCourt,
                        ip = ip,
                        port = portStr.toIntOrNull() ?: 554,
                        rtspUrl = rtspUrl,
                        snapshotUrl = snapshotUrl,
                        username = username,
                        password = password
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, DinkCyan.copy(alpha = 0.4f))
            ) {
                Icon(Icons.Default.Link, null, tint = DinkCyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Test RTSP Camera Over Wi-Fi", color = DinkCyan, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}
