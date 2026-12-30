package app.romorse.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.romorse.CodeBook
import app.romorse.DASH
import app.romorse.DOT
import app.romorse.SLASH
import app.romorse.Signal
import app.romorse.TapKey

fun spoken(code: String) = code.map {
    when (it) {
        DOT -> "dot"
        DASH -> "dash"
        else -> "slash"
    }
}.joinToString(" ")

/** code drawn as shapes, so a dot, a dash and a slash can't be mixed up at any size */
@Composable
fun Glyphs(code: String, modifier: Modifier = Modifier, height: Dp = 16.dp, color: Color = Ink) {
    fun w(c: Char) = when (c) {
        DOT -> 0.32f
        DASH -> 1f
        else -> 0.72f
    }
    val gap = 0.3f
    val total = code.sumOf { w(it).toDouble() }.toFloat() + gap * (code.length - 1).coerceAtLeast(0)
    Canvas(modifier.size(height * total, height).semantics { contentDescription = spoken(code) }) {
        val h = size.height
        val stroke = h * 0.3f
        val r = stroke / 2
        var x = 0f
        code.forEach { c ->
            val width = w(c) * h
            when (c) {
                DOT -> drawCircle(color, width / 2, Offset(x + width / 2, h / 2))
                DASH -> drawLine(color, Offset(x + r, h / 2), Offset(x + width - r, h / 2), stroke, StrokeCap.Round)
                SLASH -> drawLine(color, Offset(x + r, h - r), Offset(x + width - r, r), stroke, StrokeCap.Round)
            }
            x += width + gap * h
        }
    }
}

@Composable
fun TopBar(title: String, onBack: () -> Unit, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack) { Text("back", color = Soft) }
        Text(
            title,
            Modifier.weight(1f).padding(start = 4.dp).semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
        )
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

/** stays small on purpose: a full screen flash this fast isn't nice for eyes */
@Composable
fun LampLight(on: Boolean, modifier: Modifier = Modifier) {
    Box(modifier.size(28.dp).clip(CircleShape).background(if (on) Lamp else Raised))
}

@Composable
fun rememberTapKey(
    signal: Signal,
    book: CodeBook,
    unit: Int,
    onLetter: (String) -> Unit,
    onWord: () -> Unit = {},
): TapKey {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val dot by rememberUpdatedState(unit)
    val letter by rememberUpdatedState(onLetter)
    val word by rememberUpdatedState(onWord)
    val key = remember(signal, book) {
        TapKey(
            scope, signal, book, { dot },
            { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
            { letter(it) }, { word() },
        )
    }
    DisposableEffect(key) { onDispose { key.reset() } }
    return key
}

/** press and hold. shows which symbol you're on, and works with the spacebar too. */
@Composable
fun TapPad(key: TapKey, book: CodeBook, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val focus = remember { FocusRequester() }
    var spaceDown by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val down = key.held != null
    Column(
        modifier
            .fillMaxWidth()
            .height(if (LocalConfiguration.current.screenHeightDp < 480) 110.dp else 200.dp)
            .testTag("pad")
            .clip(RoundedCornerShape(28.dp))
            .background(if (down) Lamp else if (enabled) Raised else Panel)
            .semantics { contentDescription = "tap pad, press and hold" }
            .focusRequester(focus)
            .onKeyEvent {
                if (it.key != Key.Spacebar) return@onKeyEvent false
                val at = it.nativeKeyEvent.eventTime
                if (it.type == KeyEventType.KeyDown) {
                    if (enabled && it.nativeKeyEvent.repeatCount == 0) {
                        spaceDown = at
                        key.down()
                    }
                } else key.up(at - spaceDown)
                true
            }
            .focusable()
            .pointerInput(key, enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val first = awaitFirstDown()
                    first.consume()
                    var last = first.uptimeMillis
                    key.down()
                    try {
                        // sliding off the pad still counts as holding
                        while (true) {
                            val event = awaitPointerEvent()
                            val mine = event.changes.firstOrNull { it.id == first.id } ?: break
                            mine.consume()
                            last = mine.uptimeMillis
                            if (!mine.pressed) break
                        }
                    } finally {
                        key.up(last - first.uptimeMillis)
                    }
                }
            },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val symbols = if (book.hasSlash) listOf(DOT, DASH, SLASH) else listOf(DOT, DASH)
        Row(horizontalArrangement = Arrangement.spacedBy(36.dp), verticalAlignment = Alignment.CenterVertically) {
            symbols.forEach { s ->
                Glyphs(
                    s.toString(),
                    height = 34.dp,
                    color = when {
                        !down -> if (enabled) Soft else Edge
                        key.held == s -> OnLamp
                        else -> OnLamp.copy(alpha = 0.25f)
                    },
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        Text(
            if (book.hasSlash) "tap, hold, hold longer" else "tap or hold",
            color = if (down) OnLamp else Soft,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
fun Gap(size: Dp) = Spacer(Modifier.height(size).width(size))
