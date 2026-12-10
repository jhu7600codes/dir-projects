package app.thewind.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

val TrianGreen = Color(0xFF3FBF4A)

private val darkFallback = darkColorScheme(
    primary = Color(0xFF8FCBEF), onPrimary = Color(0xFF00344B),
    primaryContainer = Color(0xFF1C4C66), onPrimaryContainer = Color(0xFFC6E7FF),
    secondary = Color(0xFFB5C9D7), tertiary = Color(0xFFCBC1E9),
    background = Color(0xFF0F1417), surface = Color(0xFF0F1417),
    surfaceContainer = Color(0xFF1B2125), surfaceContainerHigh = Color(0xFF252B2F),
)
private val lightFallback = lightColorScheme(
    primary = Color(0xFF266687), primaryContainer = Color(0xFFC6E7FF),
    secondary = Color(0xFF4E616D), tertiary = Color(0xFF625B7D),
)

@Composable
fun WindTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkFallback
        else -> lightFallback
    }
    MaterialTheme(colorScheme = scheme) {
        // so text that isn't inside a card or surface still follows dark/light instead of plain black
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides scheme.onBackground, content = content,
        )
    }
}

/** pages float on a dimmed sky, so they always use the dark scheme, with see-through containers */
@Composable
fun GlassTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val base = if (Build.VERSION.SDK_INT >= 31) dynamicDarkColorScheme(ctx) else darkFallback
    val scheme = base.copy(
        background = Color.Transparent, surface = Color.Transparent,
        surfaceContainer = Color(0xFF0D1524).copy(alpha = 0.62f),
        surfaceContainerHigh = Color(0xFF16213A).copy(alpha = 0.8f),
        surfaceContainerHighest = Color(0xFF1C2944).copy(alpha = 0.85f),
        primaryContainer = base.primaryContainer.copy(alpha = 0.75f),
        onSurface = Color.White, onBackground = Color.White,
        onSurfaceVariant = Color.White.copy(alpha = 0.72f),
    )
    MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides Color.White, content = content,
        )
    }
}
