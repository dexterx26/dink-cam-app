package com.dinkcam.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dinkcam.app.model.AdminUserAccount
import com.dinkcam.app.ui.MainUiState
import com.dinkcam.app.ui.MainViewModel
import com.dinkcam.app.ui.components.DinkAdaptiveRow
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
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.ceil

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminUsersScreen(
    state: MainUiState,
    viewModel: MainViewModel
) {
    val currentAdminId = state.currentUser?.id ?: -1
    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("all") }

    var showCreateUserModal by remember { mutableStateOf(false) }
    var editingUser by remember { mutableStateOf<AdminUserAccount?>(null) }
    var managingSubUser by remember { mutableStateOf<AdminUserAccount?>(null) }
    var deletingUser by remember { mutableStateOf<AdminUserAccount?>(null) }

    val filteredUsers = remember(state.adminUsers, searchQuery, statusFilter) {
        val q = searchQuery.trim().lowercase()
        state.adminUsers.filter { u ->
            val matchesQuery = q.isBlank() ||
                "${u.name} ${u.username.orEmpty()} ${u.email} ${u.mailFromName.orEmpty()}".lowercase().contains(q)
            if (!matchesQuery) return@filter false

            when (statusFilter) {
                "admin" -> u.role == "admin"
                "active" -> u.role != "admin" && u.canLogin && isSubscriptionActive(u)
                "pending_login" -> u.role != "admin" && !u.canLogin
                "expired_sub" -> u.role != "admin" && !isSubscriptionActive(u)
                else -> true
            }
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
        // 1. 6 KPI Summary Cards (2x3 on compact phones, 3x2 on wide phones/tablets)
        val stats = state.adminStats
        val kpis = listOf(
            Triple("TOTAL ACCOUNTS", stats.totalUsers.toString(), DinkTextPrimary),
            Triple("ACTIVE SUBS", stats.activeSubscribers.toString(), DinkEmerald),
            Triple("LOGIN BLOCKED", stats.pendingOrBlocked.toString(), DinkAmber),
            Triple("EXPIRED / INACTIVE", stats.expiredSubscriptions.toString(), DinkRose),
            Triple("TOTAL COURTS", stats.totalCourts.toString(), DinkCyan),
            Triple("TOTAL VIDEOS", stats.totalRecordings.toString(), DinkIndigo)
        )
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val cols = if (maxWidth < 460.dp) 2 else 3
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                kpis.chunked(cols).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { (label, valStr, accent) ->
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                                color = DinkCard,
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.25f))
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(label, color = DinkTextSecondary, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                    Text(valStr, color = accent, fontSize = 22.sp, fontWeight = FontWeight.Black)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Toolbar: Search, Filter & Add User
        DinkSectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("User & Subscription Control", color = DinkTextPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "Toggle Allow Login to grant/revoke sessions instantly & manage subscriptions.",
                        color = DinkTextSecondary,
                        fontSize = 12.sp
                    )
                }
                IconButton(
                    onClick = { viewModel.refreshAdminDashboard() },
                    modifier = Modifier.size(44.dp)
                ) {
                    if (state.isLoadingAdmin) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = DinkCyan, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = DinkTextPrimary)
                    }
                }
            }

            DinkAdaptiveRow(
                breakpoint = 420.dp,
                first = { mod ->
                    DinkTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = "",
                        placeholder = "Search name, @username, email...",
                        modifier = mod
                    )
                },
                second = { mod ->
                    Button(
                        onClick = { showCreateUserModal = true },
                        modifier = mod.height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = DinkCyanButton, contentColor = DinkHeader)
                    ) {
                        Icon(Icons.Default.PersonAdd, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add User", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                    }
                }
            )

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "all" to "All (${state.adminUsers.size})",
                    "active" to "Active & Allowed",
                    "pending_login" to "Login Disabled",
                    "expired_sub" to "Expired Sub",
                    "admin" to "Admins"
                ).forEach { (id, lbl) ->
                    val sel = statusFilter == id
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { statusFilter = id },
                        shape = RoundedCornerShape(10.dp),
                        color = if (sel) DinkCyanButton else DinkCard,
                        border = BorderStroke(1.dp, if (sel) DinkCyan else DinkBorder)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = lbl,
                                color = if (sel) DinkHeader else DinkTextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        }

        // 3. User Cards List
        filteredUsers.forEach { u ->
            val isSelf = u.id == currentAdminId
            val isUserAdmin = u.role == "admin"
            val subActive = isSubscriptionActive(u)
            val totalVids = u.masterRecordingsCount + u.highlightClipsCount

            DinkSectionCard(containerColor = DinkCard) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isUserAdmin) DinkAmber.copy(alpha = 0.2f) else DinkCyan.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = u.name.take(1).uppercase().ifBlank { "U" },
                                color = if (isUserAdmin) DinkAmber else DinkCyan,
                                fontWeight = FontWeight.Black,
                                fontSize = 15.sp
                            )
                        }
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(u.name, color = DinkTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                                if (isUserAdmin) DinkPillBadge("ADMIN", DinkAmber, DinkAmber.copy(alpha = 0.18f))
                                if (isSelf) DinkPillBadge("YOU", DinkCyan, DinkCyan.copy(alpha = 0.18f))
                            }
                            Text(
                                text = buildString {
                                    if (!u.username.isNullOrBlank()) append("@${u.username} • ")
                                    append(u.email)
                                },
                                color = DinkTextSecondary,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = "Sender: ${u.mailFromName ?: u.name} • Last login: ${FormatUtils.formatIsoDate(u.lastLoginAt).ifBlank { "Never" }}",
                                color = DinkTextMuted,
                                fontSize = 10.sp
                            )
                        }
                    }

                    Row {
                        IconButton(onClick = { editingUser = u }, modifier = Modifier.size(44.dp)) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit", tint = DinkTextSecondary, modifier = Modifier.size(20.dp))
                        }
                        if (!isSelf) {
                            IconButton(onClick = { deletingUser = u }, modifier = Modifier.size(44.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = DinkRose, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }

                HorizontalDivider(color = DinkBorder)

                // Subscription & Quota Badges Row
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isUserAdmin) {
                        DinkPillBadge("ADMIN UNLIMITED", DinkIndigo, DinkIndigo.copy(alpha = 0.16f))
                    } else if (subActive) {
                        val daysTxt = formatDaysRemaining(u.subscriptionEndsAt)
                        DinkPillBadge(
                            text = "ACTIVE • ${u.subscriptionPlan ?: "Subscribed"} ($daysTxt)",
                            textColor = DinkEmerald,
                            backgroundColor = DinkEmerald.copy(alpha = 0.15f),
                            dotColor = DinkEmerald
                        )
                    } else {
                        DinkPillBadge(
                            text = (u.subscriptionStatus ?: "PENDING").uppercase(),
                            textColor = DinkRose,
                            backgroundColor = DinkRose.copy(alpha = 0.15f)
                        )
                    }

                    DinkPillBadge(
                        text = "Courts: ${u.courtsCount}${if (!isUserAdmin) "/${u.maxCourts}" else ""}",
                        textColor = DinkCyan,
                        backgroundColor = DinkHeader
                    )
                    DinkPillBadge(
                        text = "Videos: $totalVids",
                        textColor = DinkIndigo,
                        backgroundColor = DinkHeader
                    )
                }

                // Allow Login Toggle + Quick Subscription Extend Row
                if (!isSelf && !isUserAdmin) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Allow Login Switch Button
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { viewModel.toggleAdminUserLogin(u.id, !u.canLogin) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (u.canLogin) DinkEmerald.copy(alpha = 0.16f) else DinkHeader,
                            border = BorderStroke(1.dp, if (u.canLogin) DinkEmerald.copy(alpha = 0.4f) else DinkBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (u.canLogin) Icons.Default.CheckCircle else Icons.Default.Block,
                                    contentDescription = null,
                                    tint = if (u.canLogin) DinkEmerald else DinkTextMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (u.canLogin) "Login Allowed" else "Login Blocked",
                                    color = if (u.canLogin) DinkEmerald else DinkTextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }

                        // Quick Extend Pills
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                "+7d" to "extend_7d",
                                "+30d" to "extend_30d",
                                "+1yr" to "extend_365d"
                            ).forEach { (lbl, act) ->
                                Surface(
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { viewModel.quickExtendSubscription(u.id, act) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = DinkHeader,
                                    border = BorderStroke(1.dp, DinkBorder)
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = lbl,
                                            color = DinkTextPrimary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                            }
                            Surface(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { managingSubUser = u },
                                shape = RoundedCornerShape(10.dp),
                                color = DinkAmber.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, DinkAmber.copy(alpha = 0.4f))
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.WorkspacePremium,
                                        contentDescription = "Manage Subscription",
                                        tint = DinkAmber,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }

    // Create / Edit User Account Modal
    if (showCreateUserModal || editingUser != null) {
        CreateEditUserModal(
            existing = editingUser,
            viewModel = viewModel,
            onDismiss = {
                showCreateUserModal = false
                editingUser = null
            }
        )
    }

    // Custom Subscription & Billing History Modal
    if (managingSubUser != null) {
        ManageSubscriptionModal(
            user = managingSubUser!!,
            viewModel = viewModel,
            onDismiss = { managingSubUser = null }
        )
    }

    // Delete User Account Confirmation
    if (deletingUser != null) {
        val target = deletingUser!!
        AlertDialog(
            onDismissRequest = { deletingUser = null },
            containerColor = DinkCard,
            title = {
                Text("Delete ${target.name}?", color = DinkTextPrimary, fontWeight = FontWeight.ExtraBold)
            },
            text = {
                Text(
                    "Permanently delete ${target.email}, their configured courts, and all associated recordings?",
                    color = DinkTextSecondary,
                    fontSize = 12.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteAdminUserAccount(target.id)
                        deletingUser = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DinkRed, contentColor = Color.White)
                ) {
                    Text("Yes, Delete Account", fontWeight = FontWeight.ExtraBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingUser = null }) {
                    Text("Cancel", color = DinkTextSecondary)
                }
            }
        )
    }
}

@Composable
private fun CreateEditUserModal(
    existing: AdminUserAccount?,
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    val isEdit = existing != null
    var name by remember(existing) { mutableStateOf(existing?.name.orEmpty()) }
    var username by remember(existing) { mutableStateOf(existing?.username.orEmpty()) }
    var email by remember(existing) { mutableStateOf(existing?.email.orEmpty()) }
    var password by remember(existing) { mutableStateOf("") }
    var fromName by remember(existing) { mutableStateOf(existing?.mailFromName.orEmpty()) }
    var role by remember(existing) { mutableStateOf(existing?.role ?: "user") }
    var maxCourts by remember(existing) { mutableStateOf((existing?.maxCourts ?: 6).toString()) }
    var canLogin by remember(existing) { mutableStateOf(existing?.canLogin ?: true) }
    var subPlan by remember { mutableStateOf("Monthly Plan") }
    var subStatus by remember { mutableStateOf("active") }
    var subDays by remember { mutableStateOf("30") }

    DinkResponsiveFormDialog(
        title = if (isEdit) "Edit Account — ${existing?.name}" else "Create User Account",
        subtitle = "Manage login credentials, role, and court quota",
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
                    viewModel.saveAdminUserAccount(
                        userId = existing?.id,
                        name = name,
                        username = username.takeIf { it.isNotBlank() },
                        email = email,
                        password = password.takeIf { it.isNotBlank() },
                        mailFromName = fromName,
                        role = role,
                        maxCourts = maxCourts.toIntOrNull() ?: 6,
                        canLogin = canLogin,
                        subPlan = subPlan,
                        subStatus = subStatus,
                        subDays = subDays.toIntOrNull() ?: 30,
                        onSaved = onDismiss
                    )
                },
                modifier = Modifier.heightIn(min = 44.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DinkCyanButton, contentColor = DinkHeader)
            ) {
                Text("Save Account", fontWeight = FontWeight.ExtraBold)
            }
        }
    ) {
        DinkTextField(value = name, onValueChange = { name = it }, label = "Account / Club Name *")
        DinkTextField(value = username, onValueChange = { username = it }, label = "Username (Optional)")
        DinkTextField(
            value = email,
            onValueChange = { email = it },
            label = "Login Email *",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
        )
        DinkTextField(
            value = password,
            onValueChange = { password = it },
            label = if (isEdit) "Reset Password (blank = keep)" else "Password *",
            visualTransformation = PasswordVisualTransformation()
        )
        DinkTextField(value = fromName, onValueChange = { fromName = it }, label = "Email From Display Name")

        DinkAdaptiveRow(
            breakpoint = 360.dp,
            first = { mod ->
                Column(modifier = mod, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Role", color = DinkTextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("user" to "Subscriber", "admin" to "Admin").forEach { (r, lbl) ->
                            val active = role == r
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { role = r },
                                shape = RoundedCornerShape(12.dp),
                                color = if (active) DinkCyan.copy(alpha = 0.18f) else DinkHeader,
                                border = BorderStroke(1.dp, if (active) DinkCyan else DinkBorder)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = lbl,
                                        color = if (active) DinkCyan else DinkTextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            },
            second = { mod ->
                DinkTextField(
                    value = maxCourts,
                    onValueChange = { maxCourts = it },
                    label = "Max Courts",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = mod
                )
            }
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable { canLogin = !canLogin }
        ) {
            Checkbox(
                checked = canLogin,
                onCheckedChange = { canLogin = it },
                colors = CheckboxDefaults.colors(checkedColor = DinkEmerald)
            )
            Text("Allow Login", color = DinkEmerald, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }

        if (!isEdit && role != "admin") {
            HorizontalDivider(color = DinkBorder)
            Text("Initial Subscription", color = DinkAmber, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
            DinkAdaptiveRow(
                breakpoint = 360.dp,
                first = { mod ->
                    DinkTextField(
                        value = subPlan,
                        onValueChange = { subPlan = it },
                        label = "Plan Name",
                        modifier = mod
                    )
                },
                second = { mod ->
                    DinkTextField(
                        value = subDays,
                        onValueChange = { subDays = it },
                        label = "Days (0=∞)",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = mod
                    )
                }
            )
        }
    }
}

@Composable
private fun ManageSubscriptionModal(
    user: AdminUserAccount,
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    var planName by remember(user) { mutableStateOf(user.subscriptionPlan ?: "Monthly Subscription") }
    var status by remember(user) { mutableStateOf(user.subscriptionStatus ?: "active") }
    var endsAtDate by remember(user) {
        val defaultDate = user.subscriptionEndsAt?.take(10)
            ?: LocalDate.now().plusDays(30).toString()
        mutableStateOf(defaultDate)
    }
    var enableLogin by remember { mutableStateOf(true) }
    var amountStr by remember { mutableStateOf("0") }
    var paymentRef by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    DinkResponsiveFormDialog(
        title = "Subscription — ${user.name}",
        subtitle = user.email,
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
                    viewModel.saveCustomSubscription(
                        userId = user.id,
                        planName = planName,
                        status = status,
                        endsAt = endsAtDate.takeIf { it.isNotBlank() },
                        enableLogin = enableLogin,
                        amount = amountStr.toDoubleOrNull() ?: 0.0,
                        paymentRef = paymentRef,
                        notes = notes,
                        onSaved = onDismiss
                    )
                },
                modifier = Modifier.heightIn(min = 44.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DinkAmber, contentColor = DinkHeader)
            ) {
                Text("Update Subscription", fontWeight = FontWeight.ExtraBold)
            }
        }
    ) {
        DinkTextField(value = planName, onValueChange = { planName = it }, label = "Plan Name")

        Text("Status", color = DinkTextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("active", "pending", "expired", "suspended").forEach { st ->
                val active = status == st
                Surface(
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { status = st },
                    shape = RoundedCornerShape(10.dp),
                    color = if (active) DinkAmber.copy(alpha = 0.2f) else DinkHeader,
                    border = BorderStroke(1.dp, if (active) DinkAmber else DinkBorder)
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = st.uppercase(),
                            color = if (active) DinkAmber else DinkTextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }

        DinkTextField(
            value = endsAtDate,
            onValueChange = { endsAtDate = it },
            label = "Expiration Date (YYYY-MM-DD, blank = Unlimited)",
            placeholder = "2027-01-31"
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable { enableLogin = !enableLogin }
        ) {
            Checkbox(
                checked = enableLogin,
                onCheckedChange = { enableLogin = it },
                colors = CheckboxDefaults.colors(checkedColor = DinkEmerald)
            )
            Text("Also Enable 'Allow Login'", color = DinkEmerald, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }

        DinkAdaptiveRow(
            breakpoint = 360.dp,
            first = { mod ->
                DinkTextField(
                    value = amountStr,
                    onValueChange = { amountStr = it },
                    label = "Amount Paid (PHP)",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = mod
                )
            },
            second = { mod ->
                DinkTextField(
                    value = paymentRef,
                    onValueChange = { paymentRef = it },
                    label = "Payment Ref #",
                    placeholder = "GCash / Bank",
                    modifier = mod
                )
            }
        )

        DinkTextField(value = notes, onValueChange = { notes = it }, label = "Admin Billing Notes")

        if (user.subscriptions.isNotEmpty()) {
            HorizontalDivider(color = DinkBorder)
            Text("RECENT BILLING HISTORY", color = DinkTextSecondary, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
            user.subscriptions.take(5).forEach { entry ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = DinkHeader,
                    border = BorderStroke(1.dp, DinkBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${entry.planName} (${entry.status})",
                            color = DinkTextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = entry.endsAt?.take(10) ?: "Unlimited",
                            color = DinkTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}

private fun isSubscriptionActive(u: AdminUserAccount): Boolean {
    if (u.role == "admin") return true
    if (u.subscriptionStatus != "active") return false
    val ends = u.subscriptionEndsAt ?: return true
    val ms = runCatching { Instant.parse(ends).toEpochMilli() }.getOrNull() ?: return true
    return ms > System.currentTimeMillis()
}

private fun formatDaysRemaining(endsIso: String?): String {
    if (endsIso.isNullOrBlank()) return "No Expiry"
    val ms = runCatching { Instant.parse(endsIso).toEpochMilli() }.getOrNull() ?: return endsIso.take(10)
    val days = ceil((ms - System.currentTimeMillis()) / 86_400_000.0).toLong()
    val dateStr = runCatching {
        Instant.parse(endsIso).atZone(ZoneId.systemDefault()).toLocalDate().toString()
    }.getOrDefault(endsIso.take(10))
    return "$dateStr (${days}d left)"
}
