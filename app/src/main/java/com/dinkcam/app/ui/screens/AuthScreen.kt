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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dinkcam.app.model.SubscriptionNoticeInfo
import com.dinkcam.app.ui.components.DinkLogoBadge
import com.dinkcam.app.ui.components.DinkPillBadge
import com.dinkcam.app.ui.components.DinkResponsiveContainer
import com.dinkcam.app.ui.components.DinkResponsiveFormDialog
import com.dinkcam.app.ui.components.DinkSectionCard
import com.dinkcam.app.ui.components.DinkTextField
import com.dinkcam.app.ui.theme.DinkAmber
import com.dinkcam.app.ui.theme.DinkBg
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

@Composable
fun AuthScreen(
    serverUrl: String,
    isSubmitting: Boolean,
    errorMessage: String?,
    infoMessage: String?,
    onSignIn: (identifier: String, password: String, remember: Boolean) -> Unit,
    onRegister: (name: String, username: String, email: String, fromName: String, pass: String, confirm: String) -> Unit,
    onUpdateServerUrl: (String) -> Unit
) {
    var isRegisterMode by rememberSaveable { mutableStateOf(false) }
    var showServerDialog by remember { mutableStateOf(false) }

    // Sign In fields
    var loginId by rememberSaveable { mutableStateOf("") }
    var loginPassword by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var rememberMe by rememberSaveable { mutableStateOf(true) }

    // Register / Request Subscription fields
    var regName by rememberSaveable { mutableStateOf("") }
    var regUsername by rememberSaveable { mutableStateOf("") }
    var regEmail by rememberSaveable { mutableStateOf("") }
    var regFromName by rememberSaveable { mutableStateOf("") }
    var regPassword by rememberSaveable { mutableStateOf("") }
    var regConfirm by rememberSaveable { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DinkBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        DinkResponsiveContainer(maxWidth = 480.dp) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
        // Brand Header
        DinkLogoBadge(sizeDp = 58, fontSizeSp = 28)
        Spacer(Modifier.height(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Dink",
                color = DinkTextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = "Cam",
                color = DinkAmber,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold
            )
            DinkPillBadge(
                text = "ANDROID",
                textColor = DinkCyan,
                backgroundColor = DinkCyan.copy(alpha = 0.12f)
            )
        }
        Text(
            text = "Multi-Court Match Recording & Automated Highlight Splicer",
            color = DinkTextSecondary,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
        )

        // Server Target Pill
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable { showServerDialog = true },
            shape = RoundedCornerShape(14.dp),
            color = DinkCard,
            border = BorderStroke(1.dp, DinkBorder)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Dns, contentDescription = null, tint = DinkCyan, modifier = Modifier.size(16.dp))
                Text(
                    text = serverUrl,
                    color = DinkTextSecondary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "Change",
                    color = DinkCyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        DinkSectionCard {
            // Mode Switch Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(DinkHeader)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val loginActive = !isRegisterMode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (loginActive) DinkCyanButton else Color.Transparent)
                        .clickable { isRegisterMode = false }
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Sign In",
                        color = if (loginActive) DinkHeader else DinkTextSecondary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isRegisterMode) DinkAmber else Color.Transparent)
                        .clickable { isRegisterMode = true }
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Request Access",
                        color = if (isRegisterMode) DinkHeader else DinkTextSecondary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!infoMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = DinkEmerald.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, DinkEmerald.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.CheckCircle, null, tint = DinkEmerald, modifier = Modifier.size(18.dp))
                        Text(infoMessage, color = DinkEmerald, fontSize = 12.sp, lineHeight = 16.sp)
                    }
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = DinkRose.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, DinkRose.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.ErrorOutline, null, tint = DinkRose, modifier = Modifier.size(18.dp))
                        Text(errorMessage, color = Color(0xFFFDA4AF), fontSize = 12.sp, lineHeight = 16.sp)
                    }
                }
            }

            if (!isRegisterMode) {
                DinkTextField(
                    value = loginId,
                    onValueChange = { loginId = it },
                    label = "Username or Email",
                    placeholder = "Username or email address"
                )

                DinkTextField(
                    value = loginPassword,
                    onValueChange = { loginPassword = it },
                    label = "Password",
                    placeholder = "••••••••",
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = "Toggle password",
                                tint = DinkTextSecondary
                            )
                        }
                    }
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { rememberMe = !rememberMe }
                ) {
                    Checkbox(
                        checked = rememberMe,
                        onCheckedChange = { rememberMe = it },
                        colors = CheckboxDefaults.colors(checkedColor = DinkCyanButton)
                    )
                    Text("Keep me signed in", color = DinkTextSecondary, fontSize = 12.sp)
                }

                Button(
                    onClick = { onSignIn(loginId, loginPassword, rememberMe) },
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DinkCyanButton,
                        contentColor = DinkHeader
                    )
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = DinkHeader, strokeWidth = 2.dp)
                    } else {
                        Text("Sign In to DinkCam", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = DinkAmber.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, DinkAmber.copy(alpha = 0.3f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Shield, null, tint = DinkAmber, modifier = Modifier.size(16.dp))
                        Text(
                            text = "New accounts require an active subscription and administrator approval before login is enabled.",
                            color = Color(0xFFFDE68A),
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                }

                DinkTextField(
                    value = regName,
                    onValueChange = { regName = it },
                    label = "Club / Account Name *",
                    placeholder = "e.g. Smash Pickleball"
                )
                DinkTextField(
                    value = regUsername,
                    onValueChange = { regUsername = it },
                    label = "Username (Optional)",
                    placeholder = "e.g. smashclub"
                )
                DinkTextField(
                    value = regEmail,
                    onValueChange = { regEmail = it },
                    label = "Email Address *",
                    placeholder = "owner@pickleballclub.com",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
                )
                DinkTextField(
                    value = regFromName,
                    onValueChange = { regFromName = it },
                    label = "Email From Display Name (Shown to players)",
                    placeholder = "e.g. Smash Pickleball Club"
                )
                DinkTextField(
                    value = regPassword,
                    onValueChange = { regPassword = it },
                    label = "Password *",
                    placeholder = "Min 6 characters",
                    visualTransformation = PasswordVisualTransformation()
                )
                DinkTextField(
                    value = regConfirm,
                    onValueChange = { regConfirm = it },
                    label = "Confirm Password *",
                    placeholder = "Repeat password",
                    visualTransformation = PasswordVisualTransformation()
                )

                Button(
                    onClick = {
                        onRegister(regName, regUsername, regEmail, regFromName, regPassword, regConfirm)
                    },
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DinkAmber,
                        contentColor = DinkHeader
                    )
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = DinkHeader, strokeWidth = 2.dp)
                    } else {
                        Text("Submit Subscription Request", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(
            text = "Dedicated Court & Library Isolation per Account",
            color = DinkTextMuted,
            fontSize = 11.sp,
            textAlign = TextAlign.Center
        )
            }
        }
    }

    if (showServerDialog) {
        ServerUrlDialog(
            currentUrl = serverUrl,
            onDismiss = { showServerDialog = false },
            onSave = {
                onUpdateServerUrl(it)
                showServerDialog = false
            }
        )
    }
}

@Composable
fun ServerUrlDialog(
    currentUrl: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var input by remember(currentUrl) { mutableStateOf(currentUrl) }

    DinkResponsiveFormDialog(
        title = "DinkCam Backend Server URL",
        subtitle = "Switch between Laravel Cloud and local court server",
        onDismiss = onDismiss,
        actions = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 44.dp)
            ) {
                Text("Cancel", color = DinkTextSecondary, fontSize = 13.sp)
            }
            Button(
                onClick = { onSave(input) },
                modifier = Modifier.heightIn(min = 46.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DinkCyanButton, contentColor = DinkHeader)
            ) {
                Text("Save URL", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
            }
        }
    ) {
        Text(
            text = "Point to your PickleCam Laravel server (e.g. https://your-app.laravel.cloud, http://192.168.1.x:8000 on court Wi-Fi, or http://10.0.2.2:8000 on Android Emulator).",
            color = DinkTextSecondary,
            fontSize = 12.sp,
            lineHeight = 17.sp
        )
        DinkTextField(
            value = input,
            onValueChange = { input = it },
            label = "Server Base URL",
            placeholder = "https://your-app.laravel.cloud"
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubscriptionStatusScreen(
    info: SubscriptionNoticeInfo,
    onRefresh: () -> Unit,
    onSignOut: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DinkBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        DinkResponsiveContainer(maxWidth = 480.dp) {
            DinkSectionCard {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        modifier = Modifier.size(64.dp),
                        shape = RoundedCornerShape(18.dp),
                        color = DinkAmber.copy(alpha = 0.15f),
                        border = BorderStroke(1.dp, DinkAmber.copy(alpha = 0.35f))
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.WorkspacePremium,
                                contentDescription = null,
                                tint = DinkAmber,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }

                    DinkPillBadge(
                        text = "SUBSCRIPTION STATUS: ${info.status.uppercase()}",
                        textColor = DinkAmber,
                        backgroundColor = DinkAmber.copy(alpha = 0.15f)
                    )

                    Text(
                        text = "Active Subscription Required",
                        color = DinkTextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = info.reason,
                        color = DinkTextSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 18.sp
                    )

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = DinkHeader,
                        border = BorderStroke(1.dp, DinkBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            InfoRow("Account Name:", info.accountName.ifBlank { "—" }, DinkTextPrimary)
                            InfoRow("Account Email:", info.accountEmail.ifBlank { "—" }, DinkCyan)
                            InfoRow("Current Plan:", info.currentPlan, DinkTextPrimary)
                            if (!info.expiredOn.isNullOrBlank()) {
                                InfoRow("Expired On:", info.expiredOn, DinkRose)
                            }
                        }
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onRefresh,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = DinkCyanButton, contentColor = DinkHeader)
                        ) {
                            Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Refresh Status", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                        }
                        OutlinedButton(
                            onClick = onSignOut,
                            modifier = Modifier.heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, DinkBorder)
                        ) {
                            Icon(Icons.Default.Logout, null, tint = DinkTextSecondary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sign Out", color = DinkTextPrimary, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = DinkTextSecondary, fontSize = 12.sp)
        Text(value, color = valueColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}
