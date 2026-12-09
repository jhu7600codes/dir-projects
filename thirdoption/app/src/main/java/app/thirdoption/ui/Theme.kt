package app.thirdoption.ui

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val fallback = darkColorScheme(
    primary = Color(0xFF9FC3FF),
    secondary = Color(0xFFF2C14E),
    tertiary = Color(0xFF7CE36B),
    background = Color(0xFF121214),
    surface = Color(0xFF121214),
)

// always dark. material you colors on android 12+, a calm fallback below that.
@Composable
fun ThirdTheme(content: @Composable () -> Unit) {
    val scheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicDarkColorScheme(LocalContext.current)
    } else fallback
    MaterialTheme(colorScheme = scheme, content = content)
}
