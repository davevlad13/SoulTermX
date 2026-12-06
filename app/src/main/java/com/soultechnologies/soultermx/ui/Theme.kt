package com.soultechnologies.soultermx.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp

val Ink = Color(0xFF0B1020)
val Panel = Color(0xFF141B31)
val PanelHi = Color(0xFF1C2542)
val Mint = Color(0xFF38E1B0)
val Violet = Color(0xFF7C8BFF)
val Amber = Color(0xFFFFC46B)
val Danger = Color(0xFFFF6B7A)
val Dim = Color(0xFF9AA6C4)

private val scheme = darkColorScheme(
    primary = Mint,
    onPrimary = Ink,
    secondary = Violet,
    onSecondary = Color.White,
    background = Ink,
    onBackground = Color(0xFFE8EDF9),
    surface = Panel,
    onSurface = Color(0xFFE8EDF9),
    surfaceVariant = PanelHi,
    onSurfaceVariant = Dim,
    error = Danger,
)

private val type = Typography(
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 24.sp),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 15.sp),
)

@Composable
fun SoulTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = type, content = content)
}
