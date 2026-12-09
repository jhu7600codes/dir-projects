package app.thirdoption.sims

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import app.thirdoption.ui.Hint
import app.thirdoption.ui.SimScaffold
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun MonthsSim(onBack: () -> Unit) {
    val today = remember { LocalDate.now() }
    val names = Month.entries.map { it.getDisplayName(TextStyle.FULL, Locale.ENGLISH).lowercase() }
        .toMutableList().apply { add(9, "wertember") }
    var note by remember { mutableStateOf("${today.year} has 13 months. one of them is wertember.") }

    SimScaffold("12 months / a year / wertember", onBack) {
        Text("${today.year}, year view", style = MaterialTheme.typography.titleMedium)
        LazyVerticalGrid(
            GridCells.Fixed(3),
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(names) { i, name ->
                val wert = name == "wertember"
                val realIndex = if (i > 9) i - 1 else i
                val isNow = !wert && realIndex == today.monthValue - 1
                val days = if (wert) "?? days" else "${Month.of(realIndex + 1).length(today.isLeapYear)} days"
                Column(
                    Modifier.fillMaxWidth().height(86.dp).clip(RoundedCornerShape(14.dp))
                        .background(
                            when {
                                isNow -> MaterialTheme.colorScheme.primaryContainer
                                wert -> Color(0xFF26331F)
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            },
                        )
                        .clickable {
                            note = if (wert) listOf(
                                "wertember has as many days as you did not notice.",
                                "wertember is between september and october. you walked past it.",
                                "it is wertember right now somewhere slightly to the left.",
                                "wertember does not start. it is already halfway.",
                            ).random() else "$name. normal. $days."
                        }
                        .padding(10.dp)
                        .then(if (wert) Modifier.rotate(-2f) else Modifier),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        name,
                        fontStyle = if (wert) FontStyle.Italic else FontStyle.Normal,
                        color = if (wert) Color(0xFF9CFF8A) else MaterialTheme.colorScheme.onSurface,
                    )
                    Text("${i + 1} / 13", style = MaterialTheme.typography.labelSmall)
                    Hint(days)
                }
            }
        }
        Text(note, color = MaterialTheme.colorScheme.tertiary)
    }
}
