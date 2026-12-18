package app.rmc.ui

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

object RmcColors {
    val Bg = Color(0xFF12092E)
    val Blue = Color(0xFF3B82F6)
    val Cyan = Color(0xFF22D3EE)
    val Purple = Color(0xFF3B2A7A)
}

private val brand = darkColorScheme(
    primary = RmcColors.Blue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF1E3A8A),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = RmcColors.Cyan,
    onSecondary = Color(0xFF062A33),
    secondaryContainer = Color(0xFF0E4F5E),
    onSecondaryContainer = Color(0xFFCFFAFE),
    tertiary = Color(0xFFA78BFA),
    tertiaryContainer = RmcColors.Purple,
    onTertiaryContainer = Color(0xFFEDE9FE),
    background = RmcColors.Bg,
    onBackground = Color(0xFFE9E5FF),
    surface = RmcColors.Bg,
    onSurface = Color(0xFFE9E5FF),
    surfaceVariant = Color(0xFF2A1E5C),
    onSurfaceVariant = Color(0xFFC9C1EE),
    surfaceContainerLowest = Color(0xFF0D0622),
    surfaceContainerLow = Color(0xFF190E3B),
    surfaceContainer = Color(0xFF1E1245),
    surfaceContainerHigh = Color(0xFF26185A),
    surfaceContainerHighest = RmcColors.Purple,
    outline = Color(0xFF6F62A8),
    outlineVariant = Color(0xFF3B2A7A),
    error = Color(0xFFF87171),
)

/** rmc's own dark palette, or the wallpaper's (material you) if the user turns that on */
@Composable
fun RmcTheme(dynamic: Boolean, content: @Composable () -> Unit) {
    val scheme = if (dynamic && Build.VERSION.SDK_INT >= 31) {
        dynamicDarkColorScheme(LocalContext.current).copy(background = RmcColors.Bg, surface = RmcColors.Bg)
    } else brand
    MaterialTheme(colorScheme = scheme, content = content)
}
