package app.thirdoption.sims

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import app.thirdoption.ui.Hint
import app.thirdoption.ui.OptionChips
import app.thirdoption.ui.SimScaffold
import kotlin.random.Random

private const val PX = 0.2f      // player x, fraction of width
private const val PW = 0.07f     // player width, fraction of width
private const val SW = 0.05f     // spike width
private const val SH = 0.1f      // spike height, fraction of height
private const val GRAVITY = 5f
private const val JUMP = 1.6f

@Composable
fun TrinadrSim(onBack: () -> Unit) {
    var mode by remember { mutableStateOf("geometry dash") }
    var y by remember { mutableFloatStateOf(0f) }
    var vy by remember { mutableFloatStateOf(0f) }
    var spikes by remember { mutableStateOf(listOf(1.1f, 1.7f)) }
    var dist by remember { mutableFloatStateOf(0f) }
    var spin by remember { mutableFloatStateOf(0f) }
    var attempts by remember { mutableIntStateOf(1) }
    var msg by remember { mutableStateOf("tap to jump") }

    val speed = when (mode) { "impossible game" -> 0.75f; "trinadr" -> 0.55f; else -> 0.5f }

    LaunchedEffect(mode) {
        y = 0f; vy = 0f; dist = 0f; spikes = listOf(1.1f, 1.7f); attempts = 1; msg = "tap to jump"
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
                last = now
                vy -= GRAVITY * dt
                y = (y + vy * dt).coerceAtLeast(0f)
                if (y == 0f) vy = 0f
                if (y > 0f) spin += 360f * dt * 1.6f else spin = (spin / 90f).toInt() * 90f
                dist += speed * dt
                spikes = spikes.map { it - speed * dt }.let { list ->
                    if (list.first() < -0.1f) list.drop(1) + (list.last() + Random.nextFloat() * 0.6f + 0.45f) else list
                }
                val hit = spikes.any { s -> s < PX + PW && s + SW > PX } && y < SH * 0.8f
                if (hit) {
                    if (mode == "trinadr") {
                        msg = "you died. trinadr kept going."
                    } else {
                        attempts++
                        dist = 0f
                        spikes = listOf(1.1f, 1.7f)
                        msg = "attempt $attempts"
                    }
                }
            }
        }
    }
    val percent = (dist * 10).toInt()

    SimScaffold("geometry dash / impossible game / trinadr", onBack) {
        OptionChips(listOf("geometry dash", "impossible game"), mode, "trinadr") { mode = it }
        Canvas(
            Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(16.dp))
                .background(when (mode) { "geometry dash" -> Color(0xFF1C3D8F); "impossible game" -> Color(0xFF111111); else -> Color(0xFF2F2A12) })
                .pointerInput(mode) { detectTapGestures { if (y == 0f) vy = JUMP } },
        ) {
            val ground = size.height * 0.75f
            drawRect(Color(0xFF0A0A0A), Offset(0f, ground), Size(size.width, size.height - ground))
            spikes.forEach { s ->
                val x = s * size.width
                val p = Path().apply {
                    moveTo(x, ground); lineTo(x + SW * size.width / 2, ground - SH * size.height); lineTo(x + SW * size.width, ground); close()
                }
                // in trinadr the spikes that hurt are nearly invisible, and harmless ones hang from the ceiling
                drawPath(p, if (mode == "trinadr") Color.White.copy(alpha = 0.12f) else Color.White)
                if (mode == "trinadr") {
                    val q = Path().apply {
                        moveTo(x + 40f, 0f); lineTo(x + 40f + SW * size.width / 2, SH * size.height); lineTo(x + 40f + SW * size.width, 0f); close()
                    }
                    drawPath(q, Color(0xFFFFD36E))
                }
            }
            val pw = PW * size.width
            val top = ground - y * size.height - pw
            val left = PX * size.width
            when (mode) {
                "geometry dash" -> rotate(spin, Offset(left + pw / 2, top + pw / 2)) {
                    drawRect(Color(0xFFFFD000), Offset(left, top), Size(pw, pw))
                    drawRect(Color(0xFF00E5FF), Offset(left + pw * 0.25f, top + pw * 0.25f), Size(pw * 0.5f, pw * 0.5f))
                }
                "impossible game" -> drawRect(Color(0xFFFF8A00), Offset(left, top), Size(pw, pw))
                else -> {
                    val t = Path().apply { moveTo(left, top + pw); lineTo(left + pw / 2, top); lineTo(left + pw, top + pw); close() }
                    drawPath(t, Color(0xFF7CE36B))
                }
            }
        }
        Text(
            if (mode == "trinadr") "$percent%  (it does not stop at 100)" else "${percent.coerceAtMost(100)}%  attempt $attempts",
            style = MaterialTheme.typography.titleMedium,
        )
        Hint(msg)
    }
}
