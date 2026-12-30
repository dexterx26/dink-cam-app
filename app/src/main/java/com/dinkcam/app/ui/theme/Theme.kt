package com.dinkcam.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Exact DinkCam / PickleCam Dark Sports Palette
val DinkBg = Color(0xFF0B1120)
val DinkHeader = Color(0xFF0F172A)
val DinkSection = Color(0xFF131D31)
val DinkCard = Color(0xFF1E293B)
val DinkBorder = Color(0xFF334155)

val DinkCyan = Color(0xFF38BDF8)
val DinkCyanButton = Color(0xFF06B6D4)
val DinkAmber = Color(0xFFF59E0B)
val DinkAmberLight = Color(0xFFFBBF24)
val DinkEmerald = Color(0xFF10B981)
val DinkRed = Color(0xFFEF4444)
val DinkRose = Color(0xFFF43F5E)
val DinkIndigo = Color(0xFF818CF8)

val DinkTextPrimary = Color(0xFFF8FAFC)
val DinkTextSecondary = Color(0xFF94A3B8)
val DinkTextMuted = Color(0xFF64748B)
val DinkSlateDark = Color(0xFF020617)

private val DinkDarkColorScheme = darkColorScheme(
    primary = DinkCyan,
    onPrimary = DinkHeader,
    secondary = DinkAmber,
    onSecondary = DinkHeader,
    tertiary = DinkEmerald,
    background = DinkBg,
    onBackground = DinkTextPrimary,
    surface = DinkSection,
    onSurface = DinkTextPrimary,
    surfaceVariant = DinkCard,
    onSurfaceVariant = DinkTextSecondary,
    outline = DinkBorder,
    error = DinkRose,
    onError = Color.White
)

@Composable
fun DinkCamTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DinkDarkColorScheme,
        content = content
    )
}
