package com.fluffball.sim.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Bg = Color(0xFF15121D)

private val scheme = darkColorScheme(
    primary = Color(0xFFF48FB1),
    onPrimary = Color(0xFF3B0A22),
    primaryContainer = Color(0xFF5C2440),
    onPrimaryContainer = Color(0xFFFFD9E4),
    secondary = Color(0xFFB39DDB),
    onSecondary = Color(0xFF241248),
    secondaryContainer = Color(0xFF3A2C5C),
    onSecondaryContainer = Color(0xFFE8DDFF),
    tertiary = Color(0xFF80CBC4),
    onTertiary = Color(0xFF00332F),
    background = Bg,
    onBackground = Color(0xFFEDE4F0),
    surface = Bg,
    onSurface = Color(0xFFEDE4F0),
    surfaceVariant = Color(0xFF2A2436),
    onSurfaceVariant = Color(0xFFCFC4D6),
    surfaceContainerLowest = Color(0xFF110E17),
    surfaceContainerLow = Color(0xFF1B1724),
    surfaceContainer = Color(0xFF211C2B),
    surfaceContainerHigh = Color(0xFF2A2436),
    surfaceContainerHighest = Color(0xFF342D41),
    outline = Color(0xFF8E8299),
    outlineVariant = Color(0xFF453D50),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
)

@Composable
fun FluffTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, content = content)
}
