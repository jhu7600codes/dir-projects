package app.thirdoption.sims

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import app.thirdoption.ui.Hint
import app.thirdoption.ui.SimScaffold
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private val weekNames = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun", "cen")

@Composable
fun WeekSim(onBack: () -> Unit) {
    val today = remember { LocalDate.now() }
    val todayIdx = today.dayOfWeek.value - 1
    var note by remember { mutableStateOf("tap centeday") }

    // the month in 8 columns. day 32 sits after the last real day, before next month's 1st.
    val first = today.withDayOfMonth(1)
    val lead = first.dayOfWeek.value - 1
    val days = today.lengthOfMonth()

    SimScaffold("week / weekend / centeday", onBack) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            weekNames.forEachIndexed { i, n ->
                val cen = i == 7
                Box(
                    Modifier.weight(1f).aspectRatio(0.8f).clip(RoundedCornerShape(10.dp))
                        .background(
                            when {
                                i == todayIdx -> MaterialTheme.colorScheme.primary
                                cen -> Color(0xFF2B2440)
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            },
                        )
                        .clickable(enabled = cen) { note = "centeday happens on alpha centauri. 4.37 light years. you are not invited." },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        n,
                        color = if (i == todayIdx) MaterialTheme.colorScheme.onPrimary else if (cen) Color(0xFFB9A8FF) else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontStyle = if (cen) FontStyle.Italic else FontStyle.Normal,
                    )
                }
            }
        }
        Hint("an 8 day week. mon to fri, sat, sun, then centeday. today is never centeday.")
        Text(
            today.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH).lowercase() + " " + today.year,
            style = MaterialTheme.typography.titleMedium,
        )
        LazyVerticalGrid(
            GridCells.Fixed(8),
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(weekNames) { Text(it, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(4.dp)) }
            // 7 real days per row, then the centeday column, which stays empty. day 32 comes after the last day.
            val slots = buildList<Int?> {
                repeat(lead) { add(null) }
                (1..days).forEach { add(it) }
                add(32)
            }
            val rows = slots.chunked(7).flatMap { it + List(7 - it.size) { null } + listOf(-1) }
            items(rows) { d ->
                when (d) {
                    null -> Box(Modifier.aspectRatio(1f))
                    -1 -> Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(8.dp)).background(Color(0x332B2440)))
                    32 -> DayCell("32", false, true) { note = "centeday. the 32nd. between the end of the month and the 1st. it was yesterday, technically." }
                    else -> DayCell(d.toString(), today.dayOfMonth == d, false) {}
                }
            }
        }
        Text(note, color = MaterialTheme.colorScheme.tertiary)
    }
}

@Composable
private fun DayCell(text: String, today: Boolean, cen: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.aspectRatio(1f).clip(RoundedCornerShape(8.dp))
            .background(if (today) MaterialTheme.colorScheme.primary else if (cen) Color(0xFF2B2440) else Color.Transparent)
            .then(if (cen) Modifier.border(1.dp, Color(0xFFB9A8FF), RoundedCornerShape(8.dp)) else Modifier)
            .clickable(onClick = onClick)
            .alpha(if (cen) 0.75f else 1f),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = if (today) MaterialTheme.colorScheme.onPrimary else if (cen) Color(0xFFB9A8FF) else MaterialTheme.colorScheme.onSurface,
            fontStyle = if (cen) FontStyle.Italic else FontStyle.Normal,
        )
    }
}
