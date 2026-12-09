package app.thirdoption.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.time.LocalDateTime

// the frame every simulation sits in: a title, a back arrow, and room for the silliness
@Composable
fun SimScaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "back")
                    }
                },
            )
        },
    ) { inner ->
        Column(
            Modifier.fillMaxSize().padding(inner).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

// a row of chips; the last one is the third option, so it is drawn a little off
@Composable
fun OptionChips(
    options: List<String>,
    selected: String?,
    third: String,
    onSelect: (String) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (options + third).forEach { o ->
            val isThird = o == third
            FilterChip(
                selected = o == selected,
                onClick = { onSelect(o) },
                label = {
                    Text(o, fontStyle = if (isThird) FontStyle.Italic else FontStyle.Normal)
                },
                colors = if (isThird) FilterChipDefaults.filterChipColors(
                    labelColor = MaterialTheme.colorScheme.tertiary,
                    selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                ) else FilterChipDefaults.filterChipColors(),
            )
        }
    }
}

// haptics without any permission: the view does it for us
@Composable
fun rememberBuzz(): (Int) -> Unit {
    val view = LocalView.current
    return remember(view) { { kind: Int -> view.performHapticFeedback(kind) } }
}

object Buzz {
    const val TICK = HapticFeedbackConstants.CLOCK_TICK
    const val TAP = HapticFeedbackConstants.VIRTUAL_KEY
    const val HEAVY = HapticFeedbackConstants.LONG_PRESS
}

// the current local time, refreshed every second
@Composable
fun rememberNow(): LocalDateTime {
    val now by produceState(LocalDateTime.now()) {
        while (true) {
            value = LocalDateTime.now()
            delay(1000)
        }
    }
    return now
}

@Composable
fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
