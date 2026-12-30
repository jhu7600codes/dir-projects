package app.romorse.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// tyrian purple, the roman one, with a signal lamp for anything that's on
val Ground = Color(0xFF1A0B17)
val Panel = Color(0xFF2A1425)
val Raised = Color(0xFF3D1F36)
val Edge = Color(0xFF6B4260)
val Ink = Color(0xFFF5EBF1)
val Soft = Color(0xFFC7ACBE)
val Lamp = Color(0xFFFFC24B)
val OnLamp = Color(0xFF2A1700)
val Good = Color(0xFF8FD6A8)
val Bad = Color(0xFFFF9384)

private val scheme = darkColorScheme(
    primary = Lamp,
    onPrimary = OnLamp,
    primaryContainer = Raised,
    onPrimaryContainer = Ink,
    secondary = Lamp,
    onSecondary = OnLamp,
    secondaryContainer = Raised,
    onSecondaryContainer = Ink,
    background = Ground,
    onBackground = Ink,
    surface = Ground,
    onSurface = Ink,
    surfaceVariant = Panel,
    onSurfaceVariant = Soft,
    surfaceContainerHigh = Panel,
    surfaceContainerHighest = Raised,
    outline = Edge,
    outlineVariant = Raised,
    error = Bad,
)

@Composable
fun RomorseTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = scheme,
    shapes = Shapes(
        small = RoundedCornerShape(8.dp),
        medium = RoundedCornerShape(14.dp),
        large = RoundedCornerShape(20.dp),
    ),
    content = content,
)
