package com.dinkcam.app.ui.screens

import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dinkcam.app.ui.AppTab
import com.dinkcam.app.ui.MainUiState
import com.dinkcam.app.ui.MainViewModel
import com.dinkcam.app.ui.components.DinkAdaptiveRow
import com.dinkcam.app.ui.components.DinkPillBadge
import com.dinkcam.app.ui.components.DinkResponsiveContainer
import com.dinkcam.app.ui.components.DinkSectionCard
import com.dinkcam.app.ui.components.DinkTextField
import com.dinkcam.app.ui.theme.DinkAmber
import com.dinkcam.app.ui.theme.DinkBorder
import com.dinkcam.app.ui.theme.DinkCard
import com.dinkcam.app.ui.theme.DinkCyan
import com.dinkcam.app.ui.theme.DinkCyanButton
import com.dinkcam.app.ui.theme.DinkEmerald
import com.dinkcam.app.ui.theme.DinkHeader
import com.dinkcam.app.ui.theme.DinkRose
import com.dinkcam.app.ui.theme.DinkTextMuted
import com.dinkcam.app.ui.theme.DinkTextPrimary
import com.dinkcam.app.ui.theme.DinkTextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: MainUiState,
    viewModel: MainViewModel
) {
    val context = LocalContext.current
    val user = state.currentUser
    val isAdmin = user?.isAdmin == true
    val s = state.settings

    var serverUrlInput by remember(state.serverUrl) { mutableStateOf(state.serverUrl) }
    var testEmailRecipient by remember { mutableStateOf("") }

    // Password change fields
    var currPass by remember { mutableStateOf("") }
    var newPass by remember { mutableStateOf("") }
    var confPass by remember { mutableStateOf("") }

    // Shared From Display Name
    var mailFromName by remember(s, user) {
        mutableStateOf(s["mail_from_name"] ?: user?.mailFromName ?: "DinkCam")
    }

    // Super Admin Global Settings State
    var storageProvider by remember(s) { mutableStateOf(s["storage_provider"] ?: "gdrive") }
    var gdriveClientId by remember(s) { mutableStateOf(s["gdrive_client_id"].orEmpty()) }
    var gdriveClientSecret by remember(s) { mutableStateOf(s["gdrive_client_secret"].orEmpty()) }
    var gdriveFolderId by remember(s) { mutableStateOf(s["gdrive_folder_id"].orEmpty()) }
    var gdriveShareMode by remember(s) { mutableStateOf(s["gdrive_share_mode"] ?: "anyone") }
    var gdriveDeleteLocal by remember(s) { mutableStateOf((s["gdrive_delete_local_after_upload"] ?: "1") != "0") }

    var retentionVal by remember(s) {
        mutableStateOf(s["video_retention_value"] ?: s["video_retention_days"] ?: "7")
    }
    var retentionUnit by remember(s) { mutableStateOf(s["video_retention_unit"] ?: "days") }

    var gcsBucket by remember(s) { mutableStateOf(s["gcs_bucket_name"] ?: "wowowiwow") }
    var gcsProject by remember(s) { mutableStateOf(s["gcs_project_id"] ?: "paddle-field") }
    var gcsUploadMode by remember(s) { mutableStateOf(s["gcs_upload_mode"] ?: "signed_url") }
    var gcsEndpoint by remember(s) { mutableStateOf(s["gcs_signed_url_endpoint"].orEmpty()) }
    var gcsToken by remember(s) { mutableStateOf(s["gcs_api_token"].orEmpty()) }

    var clipDuration by remember(s) { mutableStateOf(s["highlight_clip_duration_seconds"] ?: "30") }
    var sensitivity by remember(s) { mutableStateOf(s["detection_sensitivity"] ?: "medium") }
    var autoHighlight by remember(s) { mutableStateOf((s["auto_highlight_enabled"] ?: "1") == "1") }
    var autoUpload by remember(s) { mutableStateOf((s["is_auto_upload_enabled"] ?: "1") == "1") }

    var mailMailer by remember(s) { mutableStateOf(s["mail_mailer"] ?: "smtp") }
    var mailHost by remember(s) { mutableStateOf(s["mail_host"] ?: "smtp.gmail.com") }
    var mailPort by remember(s) { mutableStateOf(s["mail_port"] ?: "587") }
    var mailEncryption by remember(s) { mutableStateOf(s["mail_encryption"] ?: "tls") }
    var mailUsername by remember(s) { mutableStateOf(s["mail_username"].orEmpty()) }
    var mailPassword by remember(s) { mutableStateOf(s["mail_password"].orEmpty()) }
    var mailFromAddress by remember(s) { mutableStateOf(s["mail_from_address"] ?: "noreply@dinkcam.local") }

    fun buildAdminPayload(): Map<String, String> = mapOf(
        "storage_provider" to storageProvider,
        "gdrive_client_id" to gdriveClientId.trim(),
        "gdrive_client_secret" to gdriveClientSecret.trim(),
        "gdrive_folder_id" to gdriveFolderId.trim(),
        "gdrive_share_mode" to gdriveShareMode,
        "gdrive_delete_local_after_upload" to if (gdriveDeleteLocal) "1" else "0",
        "video_retention_value" to retentionVal.trim().ifBlank { "7" },
        "video_retention_unit" to retentionUnit,
        "gcs_bucket_name" to gcsBucket.trim(),
        "gcs_project_id" to gcsProject.trim(),
        "gcs_upload_mode" to gcsUploadMode,
        "gcs_signed_url_endpoint" to gcsEndpoint.trim(),
        "gcs_api_token" to gcsToken.trim(),
        "highlight_clip_duration_seconds" to clipDuration,
        "detection_sensitivity" to sensitivity,
        "auto_highlight_enabled" to if (autoHighlight) "1" else "0",
        "is_auto_upload_enabled" to if (autoUpload) "1" else "0",
        "mail_mailer" to mailMailer,
        "mail_host" to mailHost.trim(),
        "mail_port" to mailPort.trim(),
        "mail_encryption" to mailEncryption,
        "mail_username" to mailUsername.trim(),
        "mail_password" to mailPassword,
        "mail_from_address" to mailFromAddress.trim(),
        "mail_from_name" to mailFromName.trim()
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        DinkResponsiveContainer(maxWidth = 680.dp) {
        // 1. Backend Connection Target Card
        DinkSectionCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Dns, null, tint = DinkCyan, modifier = Modifier.size(18.dp))
                Text("DinkCam Backend Server", color = DinkTextPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            }
            DinkAdaptiveRow(
                breakpoint = 400.dp,
                first = { mod ->
                    DinkTextField(
                        value = serverUrlInput,
                        onValueChange = { serverUrlInput = it },
                        label = "Server Base URL",
                        placeholder = "http://192.168.1.100:8000",
                        modifier = mod
                    )
                },
                second = { mod ->
                    Button(
                        onClick = { viewModel.updateServerUrl(serverUrlInput, reconnect = true) },
                        modifier = mod.height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = DinkCard, contentColor = DinkCyan),
                        border = BorderStroke(1.dp, DinkCyan.copy(alpha = 0.4f))
                    ) {
                        Text("Apply Server URL", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                    }
                }
            )
        }

        if (!isAdmin) {
            // ================= STANDARD SUBSCRIBER VIEW (STRICTLY FROM DISPLAY NAME + PASSWORD) =================
            DinkSectionCard {
                Text("Email Branding Settings", color = DinkTextPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Customize the sender display name shown to your players when DinkCam emails match & highlight download links.",
                    color = DinkTextSecondary,
                    fontSize = 11.sp
                )

                DinkTextField(
                    value = mailFromName,
                    onValueChange = { mailFromName = it },
                    label = "From Display Name",
                    placeholder = "e.g. Smash Pickleball Club"
                )

                val fromAddr = s["mail_from_address"] ?: "noreply@dinkcam.local"
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = DinkHeader,
                    border = BorderStroke(1.dp, DinkBorder)
                ) {
                    Text(
                        text = "Inbox Preview: ${mailFromName.ifBlank { "DinkCam" }} <$fromAddr>",
                        color = DinkCyan,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }

                HorizontalDivider(color = DinkBorder)

                DinkAdaptiveRow(
                    breakpoint = 400.dp,
                    first = { mod ->
                        DinkTextField(
                            value = testEmailRecipient,
                            onValueChange = { testEmailRecipient = it },
                            label = "Test Preview Email",
                            placeholder = "player@example.com",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = mod
                        )
                    },
                    second = { mod ->
                        OutlinedButton(
                            onClick = {
                                viewModel.sendTestEmail(
                                    toEmail = testEmailRecipient,
                                    overrides = mapOf("mail_from_name" to mailFromName.trim())
                                )
                            },
                            modifier = mod.height(52.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, DinkBorder)
                        ) {
                            Icon(Icons.Default.Send, null, tint = DinkTextPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Send Test", color = DinkTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                )

                Button(
                    onClick = { viewModel.saveSettingsMap(mapOf("mail_from_name" to mailFromName.trim())) },
                    enabled = !state.isSavingSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DinkCyanButton, contentColor = DinkHeader)
                ) {
                    Text("Save Display Name", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                }
            }
        } else {
            // ================= SUPER ADMIN GLOBAL SYSTEM SETTINGS =================
            DinkSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Global System Settings", color = DinkTextPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                            DinkPillBadge("SUPER ADMIN", DinkAmber, DinkAmber.copy(alpha = 0.16f))
                        }
                        Text(
                            "Configure central Google Drive video storage, retention, highlight engine, and SMTP delivery.",
                            color = DinkTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
                Button(
                    onClick = { viewModel.selectTab(AppTab.ADMIN) },
                    modifier = Modifier.heightIn(min = 44.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DinkAmber, contentColor = DinkHeader)
                ) {
                    Icon(Icons.Default.ManageAccounts, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Manage Users & Subscriptions", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                }
            }

            // Storage Provider & Google Drive Card
            DinkSectionCard(containerColor = DinkCard) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Cloud, null, tint = DinkEmerald, modifier = Modifier.size(18.dp))
                        Text("Video Storage & Retention", color = DinkTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    val connected = !s["gdrive_refresh_token"].isNullOrBlank()
                    DinkPillBadge(
                        text = if (connected) "Drive Connected" else "Not Connected",
                        textColor = if (connected) DinkEmerald else DinkAmber,
                        backgroundColor = if (connected) DinkEmerald.copy(alpha = 0.15f) else DinkAmber.copy(alpha = 0.15f)
                    )
                }

                OptionSelectorRow(
                    label = "Storage Destination",
                    options = listOf(
                        "gdrive" to "Google Drive",
                        "local" to "Local Only",
                        "gcs" to "Google Cloud (GCS)"
                    ),
                    selected = storageProvider,
                    onSelect = { storageProvider = it }
                )

                if (storageProvider == "gdrive") {
                    DinkTextField(
                        value = gdriveClientId,
                        onValueChange = { gdriveClientId = it },
                        label = "Google OAuth Client ID",
                        placeholder = "1234567890-xxxx.apps.googleusercontent.com"
                    )
                    DinkTextField(
                        value = gdriveClientSecret,
                        onValueChange = { gdriveClientSecret = it },
                        label = "Google OAuth Client Secret",
                        placeholder = "GOCSPX-...",
                        visualTransformation = PasswordVisualTransformation()
                    )
                    DinkTextField(
                        value = gdriveFolderId,
                        onValueChange = { gdriveFolderId = it },
                        label = "Google Drive Folder ID (Optional)",
                        placeholder = "Blank = auto-create 'DinkCam Recordings'"
                    )
                    OptionSelectorRow(
                        label = "Link Sharing Mode",
                        options = listOf(
                            "anyone" to "Anyone with Link",
                            "recipient" to "Recipient Email Only"
                        ),
                        selected = gdriveShareMode,
                        onSelect = { gdriveShareMode = it }
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { gdriveDeleteLocal = !gdriveDeleteLocal }
                    ) {
                        Checkbox(
                            checked = gdriveDeleteLocal,
                            onCheckedChange = { gdriveDeleteLocal = it },
                            colors = CheckboxDefaults.colors(checkedColor = DinkEmerald)
                        )
                        Text(
                            "Delete local server video immediately after Drive upload succeeds",
                            color = DinkTextSecondary,
                            fontSize = 12.sp
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                if (gdriveClientId.isBlank() || gdriveClientSecret.isBlank()) {
                                    viewModel.showToast("Missing Credentials", "Enter Client ID & Secret first.", true)
                                } else {
                                    viewModel.saveSettingsMap(buildAdminPayload())
                                    val authUrl = viewModel.apiClient.resolveUrl("/auth/google-drive/redirect")
                                    CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(authUrl))
                                }
                            },
                            modifier = Modifier.heightIn(min = 44.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = DinkEmerald, contentColor = DinkHeader)
                        ) {
                            Text(
                                text = if (!s["gdrive_refresh_token"].isNullOrBlank()) "Reconnect Drive" else "Connect Google Drive",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp
                            )
                        }
                        OutlinedButton(
                            onClick = { viewModel.testGoogleDriveConnection(buildAdminPayload()) },
                            modifier = Modifier.heightIn(min = 44.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, DinkBorder)
                        ) {
                            Text("Test Drive", color = DinkTextPrimary, fontSize = 12.sp)
                        }
                        if (!s["gdrive_refresh_token"].isNullOrBlank()) {
                            OutlinedButton(
                                onClick = { viewModel.disconnectGoogleDrive() },
                                modifier = Modifier.heightIn(min = 44.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, DinkRose.copy(alpha = 0.4f))
                            ) {
                                Text("Disconnect", color = DinkRose, fontSize = 12.sp)
                            }
                        }
                    }
                }

                if (storageProvider == "gcs") {
                    DinkAdaptiveRow(
                        breakpoint = 380.dp,
                        first = { mod ->
                            DinkTextField(
                                value = gcsBucket,
                                onValueChange = { gcsBucket = it },
                                label = "GCS Bucket",
                                modifier = mod
                            )
                        },
                        second = { mod ->
                            DinkTextField(
                                value = gcsProject,
                                onValueChange = { gcsProject = it },
                                label = "GCP Project ID",
                                modifier = mod
                            )
                        }
                    )
                    OptionSelectorRow(
                        label = "GCS Upload Mode",
                        options = listOf(
                            "signed_url" to "Signed URL",
                            "direct_token" to "Bearer Token",
                            "demo_mock" to "Demo Mock"
                        ),
                        selected = gcsUploadMode,
                        onSelect = { gcsUploadMode = it }
                    )
                    DinkTextField(
                        value = gcsEndpoint,
                        onValueChange = { gcsEndpoint = it },
                        label = "Signed URL Cloud Function Endpoint"
                    )
                    DinkTextField(
                        value = gcsToken,
                        onValueChange = { gcsToken = it },
                        label = "GCS Bearer Token (Optional)",
                        visualTransformation = PasswordVisualTransformation()
                    )
                    OutlinedButton(
                        onClick = { viewModel.testGcsConnection(buildAdminPayload()) },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, DinkBorder)
                    ) {
                        Text("Test GCS Connectivity", color = DinkTextPrimary, fontSize = 12.sp)
                    }
                }

                HorizontalDivider(color = DinkBorder)

                // Retention Window & Quick Presets
                Text("Auto-Delete Videos After", color = DinkTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                DinkAdaptiveRow(
                    breakpoint = 380.dp,
                    first = { mod ->
                        DinkTextField(
                            value = retentionVal,
                            onValueChange = { retentionVal = it },
                            label = "Duration",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = mod
                        )
                    },
                    second = { mod ->
                        OptionSelectorRow(
                            label = "Unit",
                            options = listOf("minutes" to "Mins", "hours" to "Hours", "days" to "Days"),
                            selected = retentionUnit,
                            onSelect = { retentionUnit = it }
                        )
                    }
                )

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        Triple("2m (Test)", "2", "minutes"),
                        Triple("30m", "30", "minutes"),
                        Triple("1h", "1", "hours"),
                        Triple("24h", "24", "hours"),
                        Triple("7 Days", "7", "days")
                    ).forEach { (lbl, v, u) ->
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    retentionVal = v
                                    retentionUnit = u
                                },
                            shape = RoundedCornerShape(10.dp),
                            color = DinkHeader,
                            border = BorderStroke(1.dp, DinkBorder)
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = lbl,
                                    color = DinkTextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = { viewModel.purgeExpiredVideosNow() },
                    modifier = Modifier.heightIn(min = 44.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, DinkAmber.copy(alpha = 0.4f))
                ) {
                    Icon(Icons.Default.CleaningServices, null, tint = DinkAmber, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Purge Expired Videos Now", color = DinkAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            // Highlight Detection Engine Preferences
            DinkSectionCard(containerColor = DinkCard) {
                Text("Highlight Detection Preferences", color = DinkTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                OptionSelectorRow(
                    label = "Highlight Clip Duration",
                    options = listOf("15" to "15s", "30" to "30s", "45" to "45s", "60" to "60s"),
                    selected = clipDuration,
                    onSelect = { clipDuration = it }
                )
                OptionSelectorRow(
                    label = "Smart Audio Rally Sensitivity",
                    options = listOf("high" to "High", "medium" to "Medium", "low" to "Low"),
                    selected = sensitivity,
                    onSelect = { sensitivity = it }
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { autoHighlight = !autoHighlight }
                ) {
                    Checkbox(
                        checked = autoHighlight,
                        onCheckedChange = { autoHighlight = it },
                        colors = CheckboxDefaults.colors(checkedColor = DinkCyanButton)
                    )
                    Text("Enable Smart Auto-Highlight Detection during matches", color = DinkTextSecondary, fontSize = 12.sp)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { autoUpload = !autoUpload }
                ) {
                    Checkbox(
                        checked = autoUpload,
                        onCheckedChange = { autoUpload = it },
                        colors = CheckboxDefaults.colors(checkedColor = DinkCyanButton)
                    )
                    Text("Automatically upload match & highlights to Cloud upon finish", color = DinkTextSecondary, fontSize = 12.sp)
                }
            }

            // Email Delivery (SMTP) Card
            DinkSectionCard(containerColor = DinkCard) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Email, null, tint = DinkCyan, modifier = Modifier.size(18.dp))
                    Text("Email Delivery (SMTP)", color = DinkTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                }
                OptionSelectorRow(
                    label = "Mail Driver",
                    options = listOf("smtp" to "SMTP (Live)", "log" to "Log Only"),
                    selected = mailMailer,
                    onSelect = { mailMailer = it }
                )
                DinkAdaptiveRow(
                    breakpoint = 380.dp,
                    first = { mod ->
                        DinkTextField(
                            value = mailHost,
                            onValueChange = { mailHost = it },
                            label = "SMTP Host",
                            modifier = mod
                        )
                    },
                    second = { mod ->
                        DinkTextField(
                            value = mailPort,
                            onValueChange = { mailPort = it },
                            label = "Port",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = mod
                        )
                    }
                )
                OptionSelectorRow(
                    label = "Encryption",
                    options = listOf("tls" to "TLS", "ssl" to "SSL", "none" to "None"),
                    selected = mailEncryption,
                    onSelect = { mailEncryption = it }
                )
                DinkAdaptiveRow(
                    breakpoint = 380.dp,
                    first = { mod ->
                        DinkTextField(
                            value = mailUsername,
                            onValueChange = { mailUsername = it },
                            label = "SMTP Username",
                            modifier = mod
                        )
                    },
                    second = { mod ->
                        DinkTextField(
                            value = mailPassword,
                            onValueChange = { mailPassword = it },
                            label = "SMTP Password",
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = mod
                        )
                    }
                )
                DinkAdaptiveRow(
                    breakpoint = 380.dp,
                    first = { mod ->
                        DinkTextField(
                            value = mailFromAddress,
                            onValueChange = { mailFromAddress = it },
                            label = "From Email",
                            modifier = mod
                        )
                    },
                    second = { mod ->
                        DinkTextField(
                            value = mailFromName,
                            onValueChange = { mailFromName = it },
                            label = "From Display Name",
                            modifier = mod
                        )
                    }
                )

                DinkAdaptiveRow(
                    breakpoint = 400.dp,
                    first = { mod ->
                        DinkTextField(
                            value = testEmailRecipient,
                            onValueChange = { testEmailRecipient = it },
                            label = "Test Email Recipient",
                            placeholder = "test@example.com",
                            modifier = mod
                        )
                    },
                    second = { mod ->
                        OutlinedButton(
                            onClick = { viewModel.sendTestEmail(testEmailRecipient, buildAdminPayload()) },
                            modifier = mod.height(52.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, DinkBorder)
                        ) {
                            Text("Send Test", color = DinkTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                )

                HorizontalDivider(color = DinkBorder)

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Server FFmpeg Engine: ${if (state.ffmpegAvailable) "Installed & Active" else "Cloud Fallback"}",
                        color = if (state.ffmpegAvailable) DinkEmerald else DinkAmber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Button(
                        onClick = { viewModel.saveSettingsMap(buildAdminPayload()) },
                        enabled = !state.isSavingSettings,
                        modifier = Modifier.height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = DinkCyanButton, contentColor = DinkHeader)
                    ) {
                        Text("Save Global Settings", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                    }
                }
            }
        }

        // Account Overview & Change Password Card (Both Roles)
        if (user != null) {
            DinkSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Account & Password", color = DinkTextPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                        Text(user.email, color = DinkTextSecondary, fontSize = 11.sp)
                    }
                    DinkPillBadge(
                        text = if (user.isAdmin) "SUPER ADMIN" else (user.subscriptionPlan ?: "ACTIVE SUBSCRIBER").uppercase(),
                        textColor = if (user.isAdmin) DinkAmber else DinkEmerald,
                        backgroundColor = if (user.isAdmin) DinkAmber.copy(alpha = 0.16f) else DinkEmerald.copy(alpha = 0.16f)
                    )
                }

                HorizontalDivider(color = DinkBorder)

                DinkTextField(
                    value = currPass,
                    onValueChange = { currPass = it },
                    label = "Current Password",
                    visualTransformation = PasswordVisualTransformation()
                )
                DinkAdaptiveRow(
                    breakpoint = 380.dp,
                    first = { mod ->
                        DinkTextField(
                            value = newPass,
                            onValueChange = { newPass = it },
                            label = "New Password",
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = mod
                        )
                    },
                    second = { mod ->
                        DinkTextField(
                            value = confPass,
                            onValueChange = { confPass = it },
                            label = "Confirm Password",
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = mod
                        )
                    }
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            viewModel.changePassword(currPass, newPass, confPass) {
                                currPass = ""
                                newPass = ""
                                confPass = ""
                            }
                        },
                        modifier = Modifier.heightIn(min = 44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, DinkBorder)
                    ) {
                        Text("Update Password", color = DinkTextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    OutlinedButton(
                        onClick = { viewModel.signOut() },
                        modifier = Modifier.heightIn(min = 44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, DinkRose.copy(alpha = 0.45f))
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, null, tint = DinkRose, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sign Out", color = DinkRose, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun OptionSelectorRow(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = DinkTextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { (key, title) ->
                val active = selected == key
                Surface(
                    modifier = Modifier
                        .heightIn(min = 42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelect(key) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (active) DinkCyan.copy(alpha = 0.18f) else DinkHeader,
                    border = BorderStroke(1.dp, if (active) DinkCyan else DinkBorder)
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = title,
                            color = if (active) DinkCyan else DinkTextMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}
