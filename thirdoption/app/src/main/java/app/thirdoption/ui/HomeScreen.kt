package app.thirdoption.ui

import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.thirdoption.data.CALLS
import app.thirdoption.data.GENERIC
import app.thirdoption.data.PHYSICAL
import app.thirdoption.data.Phase
import app.thirdoption.data.TECH
import app.thirdoption.data.TIME
import app.thirdoption.data.ThirdCard
import app.thirdoption.data.YOURS
import app.thirdoption.data.builtInCards
import app.thirdoption.data.genericCards
import app.thirdoption.data.phaseOf
import kotlinx.coroutines.delay

private sealed interface Cell
private data class Header(val text: String) : Cell
private data class CardCell(val card: ThirdCard) : Cell
private data object TrianCell : Cell
private data object WorldCell : Cell

@Composable
fun HomeScreen(
    custom: List<ThirdCard>,
    onOpen: (ThirdCard) -> Unit,
    onAdd: () -> Unit,
    onTrian: () -> Unit,
    onWorld: () -> Unit,
) {
    val now = rememberNow()
    val trianTime = phaseOf(now.hour) == Phase.TRIAN

    val cells = buildList<Cell> {
        add(WorldCell)
        if (trianTime) add(TrianCell)
        val all = builtInCards + genericCards + custom
        listOf(TIME, CALLS, PHYSICAL, TECH, GENERIC, YOURS).forEach { section ->
            val inSection = all.filter { it.section == section }
            if (inSection.isNotEmpty()) {
                add(Header(section))
                inSection.forEach { add(CardCell(it)) }
            }
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("third option") }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAdd,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("add your own") },
            )
        },
    ) { inner ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(160.dp),
            modifier = Modifier.fillMaxSize().padding(inner),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp, 4.dp, 12.dp, 96.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(cells, span = { if (it is CardCell) GridItemSpan(1) else GridItemSpan(maxLineSpan) }) { cell ->
                when (cell) {
                    is Header -> Text(
                        cell.text,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 12.dp, start = 4.dp),
                    )
                    is CardCell -> if (cell.card.id == "dirf") DirfCard(cell.card) { onOpen(cell.card) }
                    else ThirdCardView(cell.card) { onOpen(cell.card) }
                    TrianCell -> TrianEggCard(onTrian)
                    WorldCell -> WorldCard(onWorld)
                }
            }
        }
    }
}

@Composable
private fun ThirdCardView(card: ThirdCard, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth().height(120.dp)) {
        Column(Modifier.padding(14.dp).fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Text(
                card.normals.joinToString(" / "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
            // the third one sits a degree off and a little faded, like it does not quite belong
            Text(
                card.third,
                style = MaterialTheme.typography.headlineSmall,
                fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.rotate(-1.5f).alpha(0.88f),
            )
        }
    }
}

// dirf can never be explained: a blurry shape and text that never finishes loading
@Composable
private fun DirfCard(card: ThirdCard, onClick: () -> Unit) {
    val full = "dirf is a kind of animal that lives between the fox and the wolf and is mostly"
    var shown by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            // load almost all of it, then lose it again
            while (shown < full.length - 7) { shown++; delay(70) }
            delay(900)
            while (shown > 4) { shown -= 3; delay(25) }
            delay(400)
        }
    }
    val pulse by rememberInfiniteTransition(label = "dirf").animateFloat(
        0.4f, 0.9f, infiniteRepeatable(tween(1700, easing = LinearEasing), RepeatMode.Reverse), label = "p",
    )
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth().height(120.dp)) {
        Row(Modifier.padding(14.dp).fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            val shape = Modifier.size(52.dp).alpha(pulse)
                .let { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) it.blur(14.dp) else it }
                .background(
                    Brush.radialGradient(listOf(Color(0xFF8A7F6A), Color(0x00000000))),
                    CircleShape,
                )
            Box(shape)
            Column(Modifier.padding(start = 10.dp)) {
                Text(
                    card.normals.joinToString(" / "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    full.take(shown) + "_",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    maxLines = 3,
                )
            }
        }
    }
}

@Composable
private fun TrianEggCard(onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1F3A1C)),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("it is trian right now", color = Color(0xFF9CFF8A), style = MaterialTheme.typography.labelLarge)
            Text(
                "the unexplained ones finally make sense",
                color = Color(0xFFE5FFE0),
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

// the big one: you live in a world made of third options
@Composable
private fun WorldCard(onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Column(Modifier.padding(18.dp)) {
            Text(
                "tripl# world",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Text(
                "live as a human in a world where every choice has a third option. explain twelve of them. find the dirf.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        }
    }
}
