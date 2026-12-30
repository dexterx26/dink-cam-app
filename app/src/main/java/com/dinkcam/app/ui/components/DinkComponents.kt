package com.dinkcam.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dinkcam.app.ui.theme.DinkAmber
import com.dinkcam.app.ui.theme.DinkAmberLight
import com.dinkcam.app.ui.theme.DinkBorder
import com.dinkcam.app.ui.theme.DinkCard
import com.dinkcam.app.ui.theme.DinkCyan
import com.dinkcam.app.ui.theme.DinkHeader
import com.dinkcam.app.ui.theme.DinkRose
import com.dinkcam.app.ui.theme.DinkSection
import com.dinkcam.app.ui.theme.DinkTextMuted
import com.dinkcam.app.ui.theme.DinkTextPrimary
import com.dinkcam.app.ui.theme.DinkTextSecondary
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil

data class ToastMessage(
    val id: Long = System.currentTimeMillis(),
    val title: String,
    val message: String,
    val isError: Boolean = false
)

@Composable
fun DinkLogoBadge(sizeDp: Int = 40, fontSizeSp: Int = 18) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.linearGradient(
                    listOf(DinkAmber, DinkAmberLight, Color(0xFFFDE047))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(text = "🏓", fontSize = fontSizeSp.sp)
    }
}

/**
 * Centers content on large phones/tablets with a clean max width while filling mobile screens edge-to-edge.
 */
@Composable
fun DinkResponsiveContainer(
    modifier: Modifier = Modifier,
    maxWidth: Dp = 720.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = maxWidth),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content
        )
    }
}

/**
 * Renders two form fields side-by-side on wider screens (>= breakpoint) and stacks them vertically on compact phones
 * so inputs never get squished to unusable widths.
 */
@Composable
fun DinkAdaptiveRow(
    modifier: Modifier = Modifier,
    breakpoint: Dp = 390.dp,
    spacing: Dp = 10.dp,
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        if (maxWidth >= breakpoint) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing),
                verticalAlignment = Alignment.Bottom
            ) {
                first(Modifier.weight(1f))
                second(Modifier.weight(1f))
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing)
            ) {
                first(Modifier.fillMaxWidth())
                second(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
fun DinkSectionCard(
    modifier: Modifier = Modifier,
    containerColor: Color = DinkSection,
    borderColor: Color = DinkBorder,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@Composable
fun DinkPillBadge(
    text: String,
    textColor: Color,
    backgroundColor: Color,
    borderColor: Color = textColor.copy(alpha = 0.3f),
    dotColor: Color? = null
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(backgroundColor)
            .border(1.dp, borderColor, RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }
        Text(
            text = text,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun DinkTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String = "",
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    enabled: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    trailingIcon: @Composable (() -> Unit)? = null
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label.isNotBlank()) {
            Text(
                text = label,
                color = DinkTextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp),
            enabled = enabled,
            singleLine = singleLine,
            textStyle = LocalTextStyle.current.copy(
                fontSize = 14.sp,
                color = DinkTextPrimary
            ),
            placeholder = if (placeholder.isNotBlank()) {
                {
                    Text(
                        text = placeholder,
                        color = DinkTextMuted,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else null,
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            trailingIcon = trailingIcon,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = DinkHeader,
                unfocusedContainerColor = DinkHeader,
                disabledContainerColor = DinkHeader.copy(alpha = 0.6f),
                focusedBorderColor = DinkCyan,
                unfocusedBorderColor = DinkBorder,
                focusedTextColor = DinkTextPrimary,
                unfocusedTextColor = DinkTextPrimary,
                cursorColor = DinkCyan
            )
        )
    }
}

/**
 * Full-width mobile-friendly form dialog with `imePadding()`, smooth scrolling, and wrapping action bar
 * so forms never get cramped inside narrow default AlertDialog margins.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DinkResponsiveFormDialog(
    title: String,
    subtitle: String? = null,
    onDismiss: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 14.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp),
                shape = RoundedCornerShape(22.dp),
                color = DinkCard,
                border = BorderStroke(1.dp, DinkBorder),
                shadowElevation = 16.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 10.dp, top = 14.dp, bottom = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                color = DinkTextPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 17.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!subtitle.isNullOrBlank()) {
                                Text(
                                    text = subtitle,
                                    color = DinkTextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = DinkTextSecondary)
                        }
                    }

                    HorizontalDivider(color = DinkBorder)

                    // Scrollable Body
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 500.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        content = content
                    )

                    HorizontalDivider(color = DinkBorder)

                    // Action Bar
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            content = actions
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DinkToastBanner(
    toast: ToastMessage,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = if (toast.isError) DinkRose else DinkCyan
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 560.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        shape = RoundedCornerShape(16.dp),
        color = DinkCard,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
        shadowElevation = 12.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (toast.isError) Icons.Default.Error else Icons.Default.CheckCircle,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = toast.title,
                    color = DinkTextPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 13.sp
                )
                Text(
                    text = toast.message,
                    color = DinkTextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss",
                    tint = DinkTextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

object FormatUtils {
    private val emailRegex = Regex("""^[^\s@]+@[^\s@]+\.[^\s@]+$""")
    private val displayFormatter = DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.US)

    fun formatDuration(totalSeconds: Int): String {
        val safe = totalSeconds.coerceAtLeast(0)
        val mins = safe / 60
        val secs = safe % 60
        return String.format(Locale.US, "%d:%02d", mins, secs)
    }

    fun formatFileSize(bytes: Long?): String {
        if (bytes == null || bytes <= 0L) return ""
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", mb)
    }

    fun formatIsoDate(iso: String?): String {
        if (iso.isNullOrBlank()) return ""
        return runCatching {
            val inst = Instant.parse(iso)
            displayFormatter.format(inst.atZone(ZoneId.systemDefault()))
        }.getOrElse { iso.take(16).replace('T', ' ') }
    }

    /**
     * Returns `(label, severity)` where severity is: 0 = normal, 1 = warning (<24h), 2 = expired/imminent.
     */
    fun formatExpiryCountdown(expiresAtIso: String?): Pair<String, Int>? {
        if (expiresAtIso.isNullOrBlank()) return null
        val expMs = runCatching { Instant.parse(expiresAtIso).toEpochMilli() }.getOrNull() ?: return null
        val diffMs = expMs - System.currentTimeMillis()
        if (diffMs <= 0L) return "Expired" to 2

        val secs = ceil(diffMs / 1000.0).toLong()
        if (secs < 60) return "Expires in ${secs}s" to 2

        val mins = ceil(diffMs / 60_000.0).toLong()
        if (mins < 60) return "Expires in ${mins}m" to 1

        val hours = ceil(diffMs / 3_600_000.0).toLong()
        if (hours <= 24) return "Expires in ${hours}h" to 1

        val days = ceil(hours / 24.0).toLong()
        return "${days}d left" to 0
    }

    /**
     * Returns null if valid (one or more comma/semicolon/space separated emails), or the first invalid token.
     */
    fun findInvalidEmail(raw: String): String? {
        val parts = raw.trim().split(Regex("""[,;\s]+""")).filter { it.isNotBlank() }
        if (parts.isEmpty()) return ""
        return parts.firstOrNull { !emailRegex.matches(it) }
    }
}
