package com.dinkcam.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dinkcam.app.model.Court
import com.dinkcam.app.ui.AppTab
import com.dinkcam.app.ui.AuthUiState
import com.dinkcam.app.ui.MainUiState
import com.dinkcam.app.ui.MainViewModel
import com.dinkcam.app.ui.components.DinkLogoBadge
import com.dinkcam.app.ui.components.DinkToastBanner
import com.dinkcam.app.ui.screens.AddEditCourtDialog
import com.dinkcam.app.ui.screens.AdminUsersScreen
import com.dinkcam.app.ui.screens.AuthScreen
import com.dinkcam.app.ui.screens.CourtsScreen
import com.dinkcam.app.ui.screens.LibraryScreen
import com.dinkcam.app.ui.screens.RecordScreen
import com.dinkcam.app.ui.screens.SettingsScreen
import com.dinkcam.app.ui.screens.SubscriptionStatusScreen
import com.dinkcam.app.ui.screens.VideoPlayerDialog
import com.dinkcam.app.ui.theme.DinkAmber
import com.dinkcam.app.ui.theme.DinkBg
import com.dinkcam.app.ui.theme.DinkBorder
import com.dinkcam.app.ui.theme.DinkCamTheme
import com.dinkcam.app.ui.theme.DinkCard
import com.dinkcam.app.ui.theme.DinkCyan
import com.dinkcam.app.ui.theme.DinkEmerald
import com.dinkcam.app.ui.theme.DinkHeader
import com.dinkcam.app.ui.theme.DinkRose
import com.dinkcam.app.ui.theme.DinkTextMuted
import com.dinkcam.app.ui.theme.DinkTextPrimary
import com.dinkcam.app.ui.theme.DinkTextSecondary

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DinkCamTheme {
                val mainViewModel: MainViewModel = viewModel()
                val state by mainViewModel.uiState.collectAsState()

                // Keep screen awake during active court match recordings
                val isAnyCourtRecording = state.activeRecordingsCount > 0
                DisposableEffect(isAnyCourtRecording) {
                    if (isAnyCourtRecording) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                    onDispose {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }

                DinkCamRootApp(state = state, viewModel = mainViewModel)
            }
        }
    }
}

@Composable
private fun DinkCamRootApp(
    state: MainUiState,
    viewModel: MainViewModel
) {
    var showCourtModal by remember { mutableStateOf(false) }
    var editingCourt by remember { mutableStateOf<Court?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DinkBg)
    ) {
        when (val auth = state.authState) {
            is AuthUiState.Loading -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    DinkLogoBadge(sizeDp = 56, fontSizeSp = 26)
                    Spacer(Modifier.size(16.dp))
                    CircularProgressIndicator(color = DinkCyan, strokeWidth = 2.5.dp)
                    Spacer(Modifier.size(10.dp))
                    Text("Connecting to DinkCam...", color = DinkTextSecondary, fontSize = 13.sp)
                }
            }

            is AuthUiState.Unauthenticated -> {
                AuthScreen(
                    serverUrl = state.serverUrl,
                    isSubmitting = state.isAuthSubmitting,
                    errorMessage = auth.errorMessage,
                    infoMessage = auth.infoMessage,
                    onSignIn = { id, pass, rem -> viewModel.signIn(id, pass, rem) },
                    onRegister = { name, user, email, from, pass, conf ->
                        viewModel.registerAccount(name, user, email, from, pass, conf)
                    },
                    onUpdateServerUrl = { url -> viewModel.updateServerUrl(url, reconnect = true) }
                )
            }

            is AuthUiState.SubscriptionRequired -> {
                SubscriptionStatusScreen(
                    info = auth.info,
                    onRefresh = { viewModel.checkExistingSession() },
                    onSignOut = { viewModel.signOut() }
                )
            }

            is AuthUiState.Authenticated -> {
                val isAdmin = state.currentUser?.isAdmin == true
                val tabs = remember(isAdmin) {
                    if (isAdmin) {
                        listOf(AppTab.RECORD, AppTab.COURTS, AppTab.LIBRARY, AppTab.SETTINGS, AppTab.ADMIN)
                    } else {
                        listOf(AppTab.RECORD, AppTab.COURTS, AppTab.LIBRARY, AppTab.SETTINGS)
                    }
                }

                Scaffold(
                    containerColor = DinkBg,
                    topBar = {
                        DinkTopHeaderBar(
                            state = state,
                            onSignOut = { viewModel.signOut() }
                        )
                    },
                    bottomBar = {
                        Column {
                            HorizontalDivider(color = DinkBorder)
                            NavigationBar(
                                containerColor = DinkHeader,
                                tonalElevation = 0.dp
                            ) {
                                tabs.forEach { tab ->
                                    val selected = state.selectedTab == tab
                                    val icon = when (tab) {
                                        AppTab.RECORD -> Icons.Default.Videocam
                                        AppTab.COURTS -> Icons.Default.CameraAlt
                                        AppTab.LIBRARY -> Icons.Default.Cloud
                                        AppTab.SETTINGS -> Icons.Default.Settings
                                        AppTab.ADMIN -> Icons.Default.ManageAccounts
                                    }
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { viewModel.selectTab(tab) },
                                        icon = {
                                            if (tab == AppTab.LIBRARY && state.pendingUploads.isNotEmpty()) {
                                                BadgedBox(
                                                    badge = {
                                                        Badge(containerColor = DinkAmber, contentColor = DinkHeader) {
                                                            Text(state.pendingUploads.size.toString(), fontWeight = FontWeight.Bold)
                                                        }
                                                    }
                                                ) {
                                                    Icon(icon, contentDescription = tab.title)
                                                }
                                            } else {
                                                Icon(icon, contentDescription = tab.title)
                                            }
                                        },
                                        label = {
                                            Text(
                                                text = tab.title,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = DinkHeader,
                                            selectedTextColor = if (tab == AppTab.ADMIN) DinkAmber else DinkCyan,
                                            indicatorColor = if (tab == AppTab.ADMIN) DinkAmber else DinkCyan,
                                            unselectedIconColor = DinkTextMuted,
                                            unselectedTextColor = DinkTextMuted
                                        )
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .imePadding()
                    ) {
                        when (state.selectedTab) {
                            AppTab.RECORD -> RecordScreen(
                                state = state,
                                viewModel = viewModel,
                                onOpenAddCourt = {
                                    val user = state.currentUser
                                    if (user != null && !user.isAdmin && state.courts.size >= user.maxCourts.coerceAtLeast(1)) {
                                        viewModel.showToast(
                                            "Court Limit Reached",
                                            "Your subscription allows up to ${user.maxCourts} courts. Contact the administrator to upgrade.",
                                            isError = true
                                        )
                                    } else {
                                        editingCourt = null
                                        showCourtModal = true
                                    }
                                }
                            )

                            AppTab.COURTS -> CourtsScreen(
                                state = state,
                                viewModel = viewModel,
                                onOpenAddCourt = {
                                    val user = state.currentUser
                                    if (user != null && !user.isAdmin && state.courts.size >= user.maxCourts.coerceAtLeast(1)) {
                                        viewModel.showToast(
                                            "Court Limit Reached",
                                            "Your subscription allows up to ${user.maxCourts} courts.",
                                            isError = true
                                        )
                                    } else {
                                        editingCourt = null
                                        showCourtModal = true
                                    }
                                },
                                onOpenEditCourt = { court ->
                                    editingCourt = court
                                    showCourtModal = true
                                }
                            )

                            AppTab.LIBRARY -> LibraryScreen(
                                state = state,
                                viewModel = viewModel
                            )

                            AppTab.SETTINGS -> SettingsScreen(
                                state = state,
                                viewModel = viewModel
                            )

                            AppTab.ADMIN -> AdminUsersScreen(
                                state = state,
                                viewModel = viewModel
                            )
                        }
                    }
                }
            }
        }

        // Add / Edit Court Modal
        if (showCourtModal) {
            AddEditCourtDialog(
                editingCourt = editingCourt,
                state = state,
                viewModel = viewModel,
                onDismiss = {
                    showCourtModal = false
                    editingCourt = null
                }
            )
        }

        // Video Playback Modal (ExoPlayer + Highlight Loop + Google Drive Embed)
        if (state.playbackTarget != null) {
            VideoPlayerDialog(
                target = state.playbackTarget,
                viewModel = viewModel,
                onDismiss = { viewModel.closePlaybackModal() }
            )
        }

        // Global Toast Overlay
        if (state.toast != null) {
            DinkToastBanner(
                toast = state.toast,
                onDismiss = { viewModel.dismissToast() },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
            )
        }
    }
}

@Composable
private fun DinkTopHeaderBar(
    state: MainUiState,
    onSignOut: () -> Unit
) {
    val activeCourt = state.activeCourt
    val user = state.currentUser

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(DinkHeader)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Brand Logo
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DinkLogoBadge(sizeDp = 38, fontSizeSp = 17)
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Dink", color = DinkTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Cam", color = DinkAmber, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    val hostLabel = remember(state.serverUrl) {
                        runCatching { android.net.Uri.parse(state.serverUrl).host ?: state.serverUrl }
                            .getOrDefault(state.serverUrl)
                    }
                    Text(
                        text = "${if (user?.isAdmin == true) "Admin" else (user?.name ?: "User")} • $hostLabel",
                        color = if (user?.isAdmin == true) DinkAmber else DinkTextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Active Court Pill + Logout
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (activeCourt != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = DinkCard,
                        border = BorderStroke(1.dp, DinkBorder)
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .widthIn(max = 110.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(DinkEmerald)
                            )
                            Text(
                                text = activeCourt.name,
                                color = DinkTextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = DinkCard,
                    border = BorderStroke(1.dp, DinkBorder)
                ) {
                    IconButton(
                        onClick = onSignOut,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Logout,
                            contentDescription = "Sign Out",
                            tint = DinkRose,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = DinkBorder)
    }
}
