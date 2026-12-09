package app.subhop

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Pink = Color(0xFFFF3D6E)
val Cyan = Color(0xFF34E0E8)
val Ink = Color(0xFF0B0B10)

private val scheme = darkColorScheme(
    primary = Pink,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3A1422),
    onPrimaryContainer = Color(0xFFFFD9E1),
    secondary = Cyan,
    onSecondary = Ink,
    secondaryContainer = Color(0xFF0F3436),
    onSecondaryContainer = Color(0xFFC9FBFD),
    background = Ink,
    onBackground = Color(0xFFEDEDF2),
    surface = Ink,
    onSurface = Color(0xFFEDEDF2),
    surfaceVariant = Color(0xFF1E1E27),
    onSurfaceVariant = Color(0xFFA9A9B8),
    surfaceContainer = Color(0xFF16161D),
    surfaceContainerHigh = Color(0xFF1C1C25),
    surfaceContainerHighest = Color(0xFF24242E),
    surfaceContainerLow = Color(0xFF121218),
    outline = Color(0xFF3A3A47),
    outlineVariant = Color(0xFF2A2A34),
)

@Composable
fun SubhopTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = scheme, content = content)
