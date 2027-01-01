package app.ruslavsky.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** the flag's colors. the whole theme is made from these three, on every phone (no dynamic color) */
val FlagRed = Color(0xFF8C1C24)
val FlagCream = Color(0xFFF2E8CF)
val FlagGold = Color(0xFFE5B33D)

private val Ink = Color(0xFF2B1512)

private val Light = lightColorScheme(
    primary = FlagRed, onPrimary = FlagCream,
    primaryContainer = Color(0xFFF1CDB9), onPrimaryContainer = Color(0xFF4A0C11),
    inversePrimary = FlagGold,
    secondary = Color(0xFF7A5A12), onSecondary = FlagCream,
    secondaryContainer = Color(0xFFF2DDA4), onSecondaryContainer = Color(0xFF3D2C00),
    tertiary = FlagGold, onTertiary = Ink,
    tertiaryContainer = Color(0xFFF2DDA4), onTertiaryContainer = Color(0xFF3D2C00),
    background = FlagCream, onBackground = Ink,
    surface = FlagCream, onSurface = Ink,
    surfaceVariant = Color(0xFFE6D8B8), onSurfaceVariant = Color(0xFF65493B),
    surfaceTint = FlagRed,
    surfaceBright = Color(0xFFFBF5E6), surfaceDim = Color(0xFFE0D3B3),
    surfaceContainerLowest = Color(0xFFFFFBF0), surfaceContainerLow = Color(0xFFF8F0DC),
    surfaceContainer = Color(0xFFECE0C3), surfaceContainerHigh = Color(0xFFFAF3E1), surfaceContainerHighest = Color(0xFFE6D8B8),
    outline = Color(0xFF92725F), outlineVariant = Color(0xFFCDB896),
    error = Color(0xFFA83A00), onError = Color.White,
    errorContainer = Color(0xFFFFD3B8), onErrorContainer = Color(0xFF3F1300),
)

private val Dark = darkColorScheme(
    primary = FlagGold, onPrimary = Ink,
    primaryContainer = FlagRed, onPrimaryContainer = FlagCream,
    inversePrimary = FlagRed,
    secondary = Color(0xFFE0C98F), onSecondary = Ink,
    secondaryContainer = Color(0xFF59301F), onSecondaryContainer = FlagCream,
    tertiary = FlagCream, onTertiary = Ink,
    tertiaryContainer = Color(0xFF5E4410), onTertiaryContainer = FlagCream,
    background = Color(0xFF1C0D0C), onBackground = FlagCream,
    surface = Color(0xFF1C0D0C), onSurface = FlagCream,
    surfaceVariant = Color(0xFF45272A), onSurfaceVariant = Color(0xFFD3BFA0),
    surfaceTint = FlagGold,
    surfaceBright = Color(0xFF4A2A28), surfaceDim = Color(0xFF1C0D0C),
    surfaceContainerLowest = Color(0xFF140807), surfaceContainerLow = Color(0xFF241211),
    surfaceContainer = Color(0xFF2A1514), surfaceContainerHigh = Color(0xFF361C1B), surfaceContainerHighest = Color(0xFF432524),
    outline = Color(0xFFA48B70), outlineVariant = Color(0xFF5E403A),
    error = Color(0xFFFF9D6B), onError = Color(0xFF4A1800),
    errorContainer = Color(0xFF713000), onErrorContainer = Color(0xFFFFDBC7),
)

@Composable
fun RuslavskyTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
}
