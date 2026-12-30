package app.romorse.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import app.romorse.CodeBook
import app.romorse.DASH
import app.romorse.DOT
import app.romorse.SLASH
import app.romorse.Signal
import app.romorse.Spot
import app.romorse.Store
import app.romorse.Tree
import app.romorse.treeOf

/** the chart you tap your way through. it lights up the branch you're on as you go. */
@Composable
fun Trainer(store: Store, signal: Signal, back: () -> Unit) {
    val book = store.book
    val tree = treeOf(book)
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    // the finished letter stays lit until the next press
    var last by remember { mutableStateOf("") }
    val key = rememberTapKey(
        signal, book, store.unit,
        onLetter = { last = it; message += book.decode(it) ?: '?' },
        onWord = { message += " " },
    )
    DisposableEffect(Unit) { onDispose { signal.stop() } }

    val code = when {
        key.held != null || key.code.isNotEmpty() -> key.code
        signal.at >= 0 -> signal.sent
        else -> last
    }
    val lost = tree.reach(code) != code

    val status = @Composable {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when {
                lost -> Text("off the tree, start again", color = Bad)
                message.isEmpty() && code.isEmpty() ->
                    Text("tap to move along a branch. stop on a letter to pick it.", color = Soft)
                else -> {
                    Text(message.takeLast(12), Modifier.weight(1f, fill = false).testTag("message"), maxLines = 1,
                        style = MaterialTheme.typography.headlineSmall)
                    Glyphs(code, height = 18.dp, color = Lamp)
                }
            }
        }
    }
    val chart = @Composable { modifier: Modifier ->
        Chart(book, tree, code, key.held, modifier) { picked ->
            key.reset()
            last = picked
            signal.play(scope, listOf(book.decode(picked).toString()))
        }
    }

    Column(Modifier.fillMaxSize().padding(bottom = 12.dp)) {
        TopBar("trainer", back, if (message.isEmpty() && last.isEmpty()) null else "clear") {
            key.reset()
            signal.stop()
            message = ""
            last = ""
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            if (maxWidth > maxHeight) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    chart(Modifier.weight(1.4f).fillMaxSize())
                    Column(Modifier.weight(1f)) {
                        status()
                        TapPad(key, book)
                    }
                }
            } else {
                Column {
                    status()
                    chart(Modifier.weight(1f).fillMaxWidth())
                    Gap(12.dp)
                    TapPad(key, book, height = 132.dp)
                }
            }
        }
    }
}

/** turns grid spots into places on the canvas */
private class Grid(private val tree: Tree, w: Float, h: Float) {
    val cellW = w / tree.columns
    val cellH = minOf(h / tree.rows, cellW * 1.5f)
    val node = minOf(cellW * 0.8f, cellH * 0.8f)
    private val top = (h - cellH * tree.rows) / 2
    fun at(s: Spot) = Offset((s.x - tree.left + 0.5f) * cellW, top + (s.y + 0.5f) * cellH)
}

@Composable
private fun Chart(
    book: CodeBook, tree: Tree, code: String, held: Char?, modifier: Modifier, onPick: (String) -> Unit,
) {
    val measurer = rememberTextMeasurer(cacheSize = 80)
    val here = tree.reach(code)
    // where letting go right now would take you
    val next = if (held != null && here == code) (code + held).takeIf { it in tree.spots } else null

    Canvas(
        modifier
            .testTag("tree")
            .semantics {
                contentDescription = "code tree"
                stateDescription = if (here.isEmpty()) "start" else "${book.decode(here) ?: "nothing here"}"
            }
            .pointerInput(book) {
                detectTapGestures { p ->
                    val g = Grid(tree, size.width.toFloat(), size.height.toFloat())
                    tree.spots.filterKeys { book.decode(it) != null }
                        .minBy { (_, s) -> (g.at(s) - p).getDistance() }
                        .takeIf { (_, s) -> (g.at(s) - p).getDistance() < maxOf(g.cellW, g.cellH) * 0.7f }
                        ?.let { onPick(it.key) }
                }
            },
    ) {
        val g = Grid(tree, size.width, size.height)
        // a lit line has to end up on top of the dark ones that share its trunk
        val edges = tree.spots.filterKeys { it.isNotEmpty() }.toList().sortedBy { (c, _) -> here.startsWith(c) || c == next }
        edges.forEach { (c, spot) ->
            val a = g.at(tree.spots.getValue(c.dropLast(1)))
            val b = g.at(spot)
            val on = here.startsWith(c)
            val color = if (on) Lamp else if (c == next) Lamp.copy(alpha = 0.5f) else Edge
            val width = (if (on) 4.dp else 2.dp).toPx()
            if (spot.elbow) {
                val corner = Offset(a.x, b.y)
                drawLine(color, a, corner, width)
                drawLine(color, corner, b, width)
            } else drawLine(color, a, b, width)
        }
        tree.spots.forEach { (c, spot) ->
            val center = g.at(spot)
            val on = here.startsWith(c)
            val fill = if (on && (c.isNotEmpty() || code.isNotEmpty())) Lamp else Raised
            if (c.isEmpty()) {
                drawCircle(Ground, g.node * 0.5f, center)
                drawCircle(Lamp, g.node * 0.42f, center, style = Stroke(g.node * 0.12f))
                drawCircle(Lamp, g.node * 0.14f, center)
                return@forEach
            }
            node(c.last(), center, g.node, Ground, 1.16f)
            node(c.last(), center, g.node, fill, 1f)
            if (c == next) node(c.last(), center, g.node, Lamp, 1f, Stroke(2.dp.toPx()))
            val letter = book.decode(c)?.toString() ?: return@forEach
            val text = measurer.measure(
                letter,
                TextStyle(
                    color = if (fill == Lamp) OnLamp else Ink,
                    fontSize = (g.node * 0.56f).toSp(), fontWeight = FontWeight.Bold,
                ),
            )
            val s: IntSize = text.size
            drawText(text, topLeft = center - Offset(s.width / 2f, s.height / 2f))
        }
    }
}

/** the shape says how you got there: a circle for dot, a bar for dash, a leaning bar for slash */
private fun DrawScope.node(symbol: Char, c: Offset, size: Float, color: Color, grow: Float, stroke: Stroke? = null) {
    val style = stroke ?: androidx.compose.ui.graphics.drawscope.Fill
    when (symbol) {
        DOT -> drawCircle(color, size * 0.44f * grow, c, style = style)
        DASH -> {
            val box = Size(size * 0.92f, size * 0.68f) * grow
            drawRoundRect(color, c - Offset(box.width / 2, box.height / 2), box, CornerRadius(size * 0.12f), style)
        }
        SLASH -> {
            val w = size * 0.4f * grow
            val h = size * 0.46f * grow
            val lean = size * 0.2f
            drawPath(Path().apply {
                moveTo(c.x - w + lean, c.y - h)
                lineTo(c.x + w + lean, c.y - h)
                lineTo(c.x + w - lean, c.y + h)
                lineTo(c.x - w - lean, c.y + h)
                close()
            }, color, style = style)
        }
    }
}
