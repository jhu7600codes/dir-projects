package app.thewind.game

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotateRad
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import app.thewind.data.Save
import app.thewind.data.Skin
import app.thewind.sky.Clock
import app.thewind.sky.Phase
import app.thewind.sky.Weather
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** a frame's view of the world: what the camera sees and how big a world unit is */
class View(val scope: DrawScope, val camX: Float, val text: TextMeasurer) {
    val s = scope.size.height / Physics.VIEW_H
    val viewW = scope.size.width / s
    val quality = Save.quality
}

private fun hash(i: Int): Float {
    var x = i * 374761393 + 668265263
    x = (x xor (x ushr 13)) * 1274126177
    return ((x xor (x ushr 16)) and 0xffff) / 65535f
}

object Art {
    private val path = Path()

    // ---------------- sky ----------------
    fun sky(v: View, env: Env, time: Float) = with(v.scope) {
        val look = env.look
        var top = look.top
        var bottom = look.bottom
        when (env.weather) {
            Weather.CLOUDY -> { top = lerp(top, Color(0xFF7D8894), 0.35f); bottom = lerp(bottom, Color(0xFFB9C1C8), 0.35f) }
            Weather.RAIN -> { top = lerp(top, Color(0xFF4B5561), 0.5f); bottom = lerp(bottom, Color(0xFF8A949E), 0.5f) }
            Weather.STORM -> { top = lerp(top, Color(0xFF232833), 0.65f); bottom = lerp(bottom, Color(0xFF555E6B), 0.6f) }
            Weather.SNOW -> { top = lerp(top, Color(0xFFA9B6C4), 0.35f); bottom = lerp(bottom, Color(0xFFE6EDF2), 0.4f) }
            Weather.FOG -> { top = lerp(top, Color(0xFFAEB4B8), 0.45f); bottom = lerp(bottom, Color(0xFFCDD2D4), 0.5f) }
            Weather.CLEAR -> {}
        }
        drawRect(Brush.verticalGradient(listOf(top, bottom)), size = size)

        // stars
        if (look.dark > 0.3f && env.weather != Weather.STORM && env.weather != Weather.FOG) {
            val a = ((look.dark - 0.3f) / 0.7f).coerceIn(0f, 1f) * (if (env.weather == Weather.CLEAR) 1f else 0.35f)
            val n = if (v.quality == 0) 30 else 70
            for (i in 0 until n) {
                val x = hash(i * 3) * size.width
                val y = hash(i * 3 + 1) * size.height * 0.6f
                val tw = 0.6f + 0.4f * sin(time * (1f + hash(i) * 2f) + i)
                val starColor = if (look.green > 0.5f) Color(0xFFD8FFC8) else Color.White
                drawCircle(starColor.copy(alpha = a * tw * 0.9f), radius = (1f + hash(i * 7) * 1.6f) * v.s * 1.4f, center = Offset(x, y))
            }
        }

        // the sun, the moon or trian
        val arc = Clock.arc(env.hour, env.trianUnlocked)
        val cx = size.width * (0.1f + 0.8f * arc)
        val cy = size.height * (0.62f - 0.48f * sin(PI.toFloat() * arc))
        val cover = when (env.weather) { Weather.CLEAR -> 1f; Weather.CLOUDY, Weather.SNOW -> 0.55f; Weather.FOG -> 0.35f; else -> 0.2f }
        when (env.phase) {
            Phase.DAY -> sun(Offset(cx, cy), 48f * v.s, time, cover)
            Phase.NIGHT -> moon(Offset(cx, cy), 40f * v.s, look.top, cover)
            Phase.TRIAN -> trianGlyph(Offset(cx, cy), 56f * v.s, time, cover)
        }

        // clouds, slow parallax
        val cloudAlpha = when (env.weather) {
            Weather.CLEAR -> 0.55f; Weather.CLOUDY -> 0.9f; Weather.RAIN, Weather.STORM -> 0.95f; Weather.SNOW -> 0.85f; Weather.FOG -> 0.5f
        }
        val cloudCol = lerp(
            when (env.weather) { Weather.RAIN, Weather.STORM -> Color(0xFF6B737D); else -> Color.White },
            if (look.green > 0.5f) Color(0xFF5F9E63) else Color(0xFF2C3550), look.dark * 0.7f,
        )
        val extra = if (env.weather == Weather.CLEAR) 4 else 9
        val span = 3000f
        for ((i, c) in env.clouds.withIndex()) {
            if (i >= extra) break
            var px = ((c.x - v.camX * 0.12f) % span + span) % span - 400f
            px *= v.s
            cloud(Offset(px, c.y * v.s), c.s * v.s, cloudCol.copy(alpha = cloudAlpha))
        }
    }

    private fun DrawScope.sun(c: Offset, r: Float, t: Float, a: Float) {
        drawCircle(Color(0xFFFFE27A).copy(alpha = 0.25f * a), r * 2.2f, c)
        val ray = Color(0xFFF5C542).copy(alpha = a)
        for (i in 0 until 8) {
            val ang = i * PI.toFloat() / 4f + t * 0.1f
            val p1 = c + Offset(cos(ang), sin(ang)) * (r * 1.35f)
            val p2 = c + Offset(cos(ang), sin(ang)) * (r * 1.85f)
            drawLine(ray, p1, p2, strokeWidth = r * 0.28f, cap = StrokeCap.Round)
        }
        drawCircle(Color(0xFFFFD54F).copy(alpha = a), r, c)
    }

    private fun DrawScope.moon(c: Offset, r: Float, sky: Color, a: Float) {
        drawCircle(Color(0xFFDDE6FF).copy(alpha = 0.12f * a), r * 2f, c)
        drawCircle(Color(0xFFEFF3FF).copy(alpha = a), r, c)
        drawCircle(sky.copy(alpha = a), r * 0.92f, c + Offset(r * 0.45f, -r * 0.25f))
    }

    // the trian, traced from the drawing. unit space: centered on the big triangle, 1 = its size
    private val trianShapes = arrayOf(
        floatArrayOf(-0.667f, -0.736f, 0.979f, -0.236f, -0.313f, 0.972f),   // the big one
        floatArrayOf(0f, -0.799f, 0.313f, -1.07f, 0.396f, -0.674f),         // top
        floatArrayOf(-1.083f, 0.159f, -0.75f, -0.111f, -0.688f, 0.284f),    // left
        floatArrayOf(0.292f, 0.639f, 0.604f, 0.368f, 0.708f, 0.806f),       // bottom right
    )
    private val trianFill = Color(0xFF7FE47B)
    private val trianLine = Color(0xFF3F6B45)

    /** the trian, exactly like the drawing: everything stays in place */
    fun DrawScope.trianGlyph(c: Offset, r: Float, t: Float, a: Float = 1f) {
        for (sh in trianShapes) {
            path.reset()
            path.moveTo(c.x + sh[0] * r, c.y + sh[1] * r)
            path.lineTo(c.x + sh[2] * r, c.y + sh[3] * r)
            path.lineTo(c.x + sh[4] * r, c.y + sh[5] * r)
            path.close()
            drawPath(path, trianFill.copy(alpha = a))
            drawPath(path, trianLine.copy(alpha = a), style = Stroke(r * 0.045f, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
    }

    private fun DrawScope.tri(c: Offset, r: Float, rot: Float, col: Color, style: Stroke? = null) {
        path.reset()
        for (i in 0 until 3) {
            val ang = rot + i * 2.094f - PI.toFloat() / 2
            val p = c + Offset(cos(ang), sin(ang)) * r
            if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        path.close()
        if (style == null) drawPath(path, col) else drawPath(path, col, style = style)
    }

    private fun DrawScope.cloud(o: Offset, s: Float, col: Color) {
        drawCircle(col, 46f * s, o)
        drawCircle(col, 36f * s, o + Offset(-48f * s, 12f * s))
        drawCircle(col, 40f * s, o + Offset(50f * s, 10f * s))
        drawRoundRect(col, o + Offset(-80f * s, 8f * s), Size(170f * s, 40f * s), CornerRadius(20f * s))
    }

    // ---------------- city ----------------
    fun farCity(v: View, env: Env, fog: Boolean) = with(v.scope) {
        val look = env.look
        val par = 0.35f
        val base = lerp(Color(0xFF8FA6B8), Color(0xFF151B2E), look.dark)
        val col = lerp(base, Color(0xFF3E7D46), look.green * 0.6f).copy(alpha = if (fog) 0.45f else 0.85f)
        val colW = 90f
        val start = ((v.camX * par) / colW).toInt() - 1
        val n = (v.viewW / colW).toInt() + 3
        for (i in start until start + n) {
            val h = 120f + hash(i) * 300f
            val x = (i * colW - v.camX * par) * v.s
            val y = (Physics.GROUND_Y - h) * v.s
            drawRect(col, Offset(x, y), Size(colW * 0.92f * v.s, (h + 10f) * v.s))
            if (look.dark > 0.5f && v.quality > 0 && hash(i * 11) > 0.4f) {
                val lit = Color(0xFFFFE6A0).copy(alpha = 0.5f * look.dark)
                for (k in 0 until 4) if (hash(i * 31 + k) > 0.55f)
                    drawRect(lit, Offset(x + (10f + (k % 2) * 40f) * v.s, y + (20f + (k / 2) * 50f) * v.s), Size(12f * v.s, 14f * v.s))
            }
        }
    }

    fun street(v: View, env: Env) = with(v.scope) {
        val look = env.look
        val g = Physics.GROUND_Y * v.s
        val road = lerp(lerp(Color(0xFF5A5F66), Color(0xFF1A1D24), look.dark), Color(0xFF29452C), look.green * 0.5f)
        drawRect(road, Offset(0f, g), Size(size.width, size.height - g))
        val curb = lerp(Color(0xFF9AA0A6), Color(0xFF3A3F4A), look.dark)
        drawRect(curb, Offset(0f, g), Size(size.width, 8f * v.s))
        if (env.weather == Weather.SNOW) drawRect(Color(0xFFF2F6FA).copy(alpha = 0.85f), Offset(0f, g - 4f * v.s), Size(size.width, 14f * v.s))
        // lane dashes
        val dash = 120f
        val off = (v.camX % (dash * 2))
        var x = -off
        while (x < v.viewW) {
            drawRect(Color(0xFFE8E2B0).copy(alpha = 0.5f), Offset(x * v.s, g + 50f * v.s), Size(dash * 0.6f * v.s, 6f * v.s))
            x += dash * 2
        }
        if (env.weather == Weather.RAIN || env.weather == Weather.STORM)
            drawRect(Color(0xFF9FC3E8).copy(alpha = 0.12f), Offset(0f, g + 12f * v.s), Size(size.width, 30f * v.s))
    }

    fun buildings(v: View, world: World, env: Env) = with(v.scope) {
        val look = env.look
        for (b in world.buildings) {
            if (b.right < v.camX - 50 || b.x > v.camX + v.viewW + 50) continue
            val x = (b.x - v.camX) * v.s
            val y = b.top * v.s
            val w = b.w * v.s
            val h = b.h * v.s
            val col = lerp(lerp(b.color, Color(0xFF1E2333), look.dark * 0.75f), Color(0xFF2F5A34), look.green * 0.35f)
            drawRect(col, Offset(x, y), Size(w, h))
            drawRect(Color.Black.copy(alpha = 0.18f), Offset(x + w * 0.82f, y), Size(w * 0.18f, h))
            // roof edge
            drawRect(lerp(col, Color.White, 0.15f), Offset(x - 4f * v.s, y), Size(w + 8f * v.s, 10f * v.s))
            // windows
            val lit = Color(0xFFFFE08A)
            val dim = lerp(Color(0xFFBFD6E6), Color(0xFF2A3145), look.dark)
            val cols = (b.w / 46f).toInt().coerceAtLeast(2)
            val rows = ((b.h - 40f) / 54f).toInt()
            val cw = b.w / cols
            for (r in 0 until rows) for (c in 0 until cols) {
                val on = hash(b.seed + r * 17 + c * 131) > 0.55f
                val wc = if (on && look.dark > 0.3f) lit.copy(alpha = 0.55f + 0.4f * look.dark) else dim.copy(alpha = 0.7f)
                drawRect(wc, Offset(x + (c * cw + cw * 0.25f) * v.s, y + (30f + r * 54f) * v.s), Size(cw * 0.5f * v.s, 28f * v.s))
            }
            if (b.hotel) {
                // a hotel sign on the roof
                val sw = 150f * v.s
                val sx = x + w / 2 - sw / 2
                val sy = y - 46f * v.s
                drawRect(Color(0xFF333333), Offset(sx + sw * 0.2f, sy + 30f * v.s), Size(6f * v.s, 18f * v.s))
                drawRect(Color(0xFF333333), Offset(sx + sw * 0.8f, sy + 30f * v.s), Size(6f * v.s, 18f * v.s))
                drawRoundRect(Color(0xFFB0303A), Offset(sx, sy), Size(sw, 34f * v.s), CornerRadius(6f * v.s))
                val tl = v.text.measure("HOTEL", TextStyle(color = Color(0xFFFFE9A8), fontSize = (22f * v.s / density).sp, fontWeight = FontWeight.Black))
                drawText(tl, topLeft = Offset(sx + sw / 2 - tl.size.width / 2, sy + 17f * v.s - tl.size.height / 2))
            }
        }
    }


    fun poles(v: View, world: World, env: Env, highlight: Pole?) = with(v.scope) {
        val look = env.look
        for (p in world.poles) {
            if (p.x < v.camX - 100 || p.x > v.camX + v.viewW + 100) continue
            val x = (p.x - v.camX) * v.s
            val top = p.headY * v.s
            val g = Physics.GROUND_Y * v.s
            val poleCol = lerp(Color(0xFF3B4048), Color(0xFF15181E), look.dark * 0.6f)
            if (p.hang != null) { hangingLamp(v, env, x, top, poleCol, p == highlight); continue }
            drawLine(poleCol, Offset(x, g), Offset(x, top - 10f * v.s), strokeWidth = 9f * v.s)
            drawLine(poleCol, Offset(x, top - 10f * v.s), Offset(x + 40f * v.s, top - 6f * v.s), strokeWidth = 7f * v.s, cap = StrokeCap.Round)
            val hx = (p.headX - v.camX) * v.s
            val lampOn = look.dark > 0.35f
            if (lampOn) {
                val glow = if (look.green > 0.5f) Color(0xFFB8FF9A) else Color(0xFFFFE7A0)
                if (v.quality > 0) drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.45f * look.dark), Color.Transparent),
                    center = Offset(hx, top + 6f * v.s), radius = 110f * v.s), radius = 110f * v.s, center = Offset(hx, top + 6f * v.s))
            }
            drawRoundRect(poleCol, Offset(hx - 16f * v.s, top - 8f * v.s), Size(32f * v.s, 12f * v.s), CornerRadius(6f * v.s))
            drawCircle(if (lampOn) Color(0xFFFFF3C4) else Color(0xFFD9DEE3), 8f * v.s, Offset(hx, top + 6f * v.s))
            if (p == highlight) drawCircle(Color.White.copy(alpha = 0.5f), Physics.HOOK_RADIUS * v.s, Offset(hx, top), style = Stroke(2f * v.s))
        }
    }

    /** a lamp hanging from heaven on a long chain */
    private fun hangingLamp(v: View, env: Env, x: Float, top: Float, col: Color, hl: Boolean) = with(v.scope) {
        val look = env.look
        val chain = lerp(Color(0xFFB9C2CC), Color(0xFF4A5260), look.dark * 0.7f)
        drawLine(Brush.verticalGradient(listOf(chain.copy(alpha = 0f), chain), 0f, top * 0.5f), Offset(x, 0f), Offset(x, top - 22f * v.s), strokeWidth = 3f * v.s)
        if (v.quality > 0) {
            var y = top * 0.45f
            while (y < top - 26f * v.s) { drawCircle(chain, 3.2f * v.s, Offset(x, y), style = Stroke(1.6f * v.s)); y += 14f * v.s }
        }
        val lampOn = look.dark > 0.35f
        val glow = if (look.green > 0.5f) Color(0xFFB8FF9A) else Color(0xFFFFE7A0)
        if (v.quality > 0) drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = if (lampOn) 0.5f * look.dark else 0.18f), Color.Transparent),
            center = Offset(x, top + 8f * v.s), radius = 120f * v.s), radius = 120f * v.s, center = Offset(x, top + 8f * v.s))
        // shade: a little trapezoid
        path.reset()
        path.moveTo(x - 10f * v.s, top - 22f * v.s); path.lineTo(x + 10f * v.s, top - 22f * v.s)
        path.lineTo(x + 22f * v.s, top + 2f * v.s); path.lineTo(x - 22f * v.s, top + 2f * v.s); path.close()
        drawPath(path, col)
        drawCircle(if (lampOn) Color(0xFFFFF3C4) else Color(0xFFEDEFF2), 9f * v.s, Offset(x, top + 6f * v.s))
        if (hl) drawCircle(Color.White.copy(alpha = 0.5f), Physics.HOOK_RADIUS * v.s, Offset(x, top), style = Stroke(2f * v.s))
    }

    // ---------------- open sky (endless) ----------------
    private fun cloudTint(env: Env, a: Float): Color {
        val look = env.look
        val c = lerp(Color(0xFFF7F9FC), Color(0xFF39425A), look.dark * 0.85f)
        return lerp(c, Color(0xFF8FD18A), look.green * 0.45f).copy(alpha = a)
    }

    fun farClouds(v: View, env: Env, time: Float) = with(v.scope) {
        for (layer in 0..1) {
            val par = 0.15f + layer * 0.15f
            val col = cloudTint(env, 0.22f + layer * 0.12f)
            val w = 420f
            val start = ((v.camX * par) / w).toInt() - 1
            for (i in start until start + (v.viewW / w).toInt() + 3) {
                val k = i * 7 + layer * 1000
                if (hash(k) < 0.35f) continue
                val cx = (i * w + hash(k + 1) * 200f - v.camX * par) * v.s
                val cy = (250f + layer * 220f + hash(k + 2) * 180f) * v.s
                val r = (40f + hash(k + 3) * 40f) * v.s
                drawCircle(col, r, Offset(cx, cy)); drawCircle(col, r * 0.8f, Offset(cx - r, cy + r * 0.25f))
                drawCircle(col, r * 0.85f, Offset(cx + r, cy + r * 0.2f))
                drawRoundRect(col, Offset(cx - r * 1.8f, cy), Size(r * 3.6f, r * 0.9f), CornerRadius(r * 0.45f))
            }
        }
    }

    fun heaven(v: View, env: Env) = with(v.scope) {
        val glow = if (env.look.green > 0.5f) Color(0xFFD6FFC8) else Color(0xFFFFF6DA)
        val a = 0.55f - env.look.dark * 0.3f
        drawRect(Brush.verticalGradient(listOf(glow.copy(alpha = a), Color.Transparent), 0f, 200f * v.s), Offset.Zero, Size(size.width, 200f * v.s))
    }

    /** the sea of clouds you fall into */
    fun cloudSea(v: View, env: Env, time: Float) = with(v.scope) {
        for (row in 0..2) {
            val par = 0.7f + row * 0.15f
            val col = cloudTint(env, 0.55f + row * 0.2f)
            val step = 110f
            val baseY = 930f + row * 30f
            val start = ((v.camX * par) / step).toInt() - 1
            for (i in start until start + (v.viewW / step).toInt() + 3) {
                val k = i * 13 + row * 501
                val cx = (i * step - v.camX * par) * v.s
                val bob = sin(time * 0.8f + i * 0.9f + row) * 6f
                val r = (60f + hash(k) * 45f) * v.s
                drawCircle(col, r, Offset(cx, (baseY + bob + hash(k + 1) * 20f) * v.s))
            }
            drawRect(col, Offset(0f, (baseY + 25f) * v.s), Size(size.width, size.height))
        }
    }

    fun humans(v: View, world: World, env: Env) = with(v.scope) {
        val look = env.look
        for (h in world.humans) {
            if (h.x < v.camX - 50 || h.x > v.camX + v.viewW + 50) continue
            val x = (h.x - v.camX) * v.s
            val g = Physics.GROUND_Y * v.s
            val c = lerp(Color(hsv(hash(h.seed) * 360f, 0.45f, 0.8f)), Color(0xFF202534), look.dark * 0.6f)
            val leg = sin(h.phase) * 8f * v.s
            val skin = lerp(Color(0xFFE0B48F), Color(0xFF6B5A55), look.dark * 0.5f)
            drawLine(Color(0xFF2B2E3A), Offset(x, g - 30f * v.s), Offset(x + leg, g), strokeWidth = 6f * v.s, cap = StrokeCap.Round)
            drawLine(Color(0xFF2B2E3A), Offset(x, g - 30f * v.s), Offset(x - leg, g), strokeWidth = 6f * v.s, cap = StrokeCap.Round)
            drawRoundRect(c, Offset(x - 10f * v.s, g - 72f * v.s), Size(20f * v.s, 44f * v.s), CornerRadius(7f * v.s))
            drawCircle(skin, 11f * v.s, Offset(x, g - 84f * v.s))
        }
    }

    private fun hsv(h: Float, s: Float, v: Float) = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v))

    fun planes(v: View, world: World, env: Env) = with(v.scope) {
        for (p in world.planes) {
            val x = (p.x - v.camX) * v.s
            if (x < -400f * v.s || x > size.width + 400f * v.s) continue
            val dir = if (p.speed > 0) 1f else -1f
            val y = p.y * v.s
            val L = (if (p.big) 240f else 170f) * v.s
            val body = lerp(Color(0xFFE9EDF2), Color(0xFF6E7787), env.look.dark * 0.6f)
            drawRoundRect(body, Offset(x - L / 2, y - 14f * v.s), Size(L, 28f * v.s), CornerRadius(14f * v.s))
            // tail
            path.reset()
            path.moveTo(x - dir * L / 2, y - 10f * v.s)
            path.lineTo(x - dir * (L / 2 + 10f * v.s), y - 46f * v.s)
            path.lineTo(x - dir * (L / 2 - 30f * v.s), y - 10f * v.s)
            path.close()
            drawPath(path, Color(0xFF4A79C9))
            // wing + engine (the danger part)
            drawLine(Color(0xFF9AA3AF), Offset(x, y + 4f * v.s), Offset(x - dir * 40f * v.s, y + 40f * v.s), strokeWidth = 14f * v.s, cap = StrokeCap.Round)
            drawRoundRect(Color(0xFF59616E), Offset(x - dir * 30f * v.s - 18f * v.s, y + 24f * v.s), Size(36f * v.s, 16f * v.s), CornerRadius(8f * v.s))
            for (i in 0 until 5) drawCircle(Color(0xFF7FB0E6), 4f * v.s, Offset(x + dir * (L / 2 - 30f * v.s - i * 22f * v.s), y - 3f * v.s))
            if (env.look.dark > 0.4f) drawCircle(Color.Red.copy(alpha = if ((p.x / 200f).toInt() % 2 == 0) 1f else 0.2f), 5f * v.s, Offset(x - dir * 40f * v.s, y + 40f * v.s))
        }
    }

    fun particles(v: View, world: World) = with(v.scope) {
        for (p in world.particles) {
            val a = (p.life / p.maxLife).coerceIn(0f, 1f)
            drawCircle(p.color.copy(alpha = p.color.alpha * a), p.size * v.s, Offset((p.x - v.camX) * v.s, p.y * v.s))
        }
    }

    // ---------------- weather overlay ----------------
    fun weatherFront(v: View, env: Env) = with(v.scope) {
        val n = when (v.quality) { 0 -> 60; 1 -> 130; else -> 220 }
        when (env.weather) {
            Weather.RAIN, Weather.STORM -> {
                val c = Color(0xFFBFD8F2).copy(alpha = 0.55f)
                val slant = (env.gustX * 0.02f).coerceIn(-12f, 12f)
                for (i in 0 until n) {
                    val x = env.drops[i * 2] * size.width
                    val y = env.drops[i * 2 + 1] * size.height
                    drawLine(c, Offset(x, y), Offset(x - slant * v.s, y + 22f * v.s), strokeWidth = 1.6f * v.s)
                }
            }
            Weather.SNOW -> for (i in 0 until n) {
                drawCircle(Color.White.copy(alpha = 0.85f), (2f + (i % 3)) * v.s,
                    Offset(env.drops[i * 2] * size.width, env.drops[i * 2 + 1] * size.height))
            }
            else -> {}
        }
        if (env.weather == Weather.FOG) {
            drawRect(Brush.verticalGradient(listOf(Color(0x33DDE3E6), Color(0xAADDE3E6), Color(0x66DDE3E6))), size = size)
        }
        if (env.lightning > 0f) drawRect(Color.White.copy(alpha = env.lightning * 0.55f), size = size)
        // gust streaks
        if (env.gustFlash > 0.05f && v.quality > 0) {
            val c = Color.White.copy(alpha = env.gustFlash * 0.35f)
            for (i in 0 until 7) {
                val y = (hash(i * 13 + 3) * 0.7f + 0.1f) * size.height
                val len = (120f + hash(i) * 200f) * v.s
                val x = ((hash(i * 5) * size.width + env.gustX * env.gustFlash * 2f * v.s) % size.width + size.width) % size.width
                drawLine(c, Offset(x, y), Offset(x + len * if (env.gustX >= 0) 1f else -1f, y), strokeWidth = 3f * v.s, cap = StrokeCap.Round)
            }
        }
        // trian tint: the whole world goes a bit green
        val g = env.look.green
        if (g > 0.01f) drawRect(Color(0xFF2EAD3E).copy(alpha = 0.12f * g), size = size)
    }

    fun dangerTop(v: View, k: Float) = with(v.scope) {
        if (k <= 0f) return@with
        drawRect(Brush.verticalGradient(listOf(Color(0xFFFF3B30).copy(alpha = 0.45f * k), Color.Transparent),
            endY = Physics.CEILING_WARN_Y * 1.6f * v.s), size = Size(size.width, Physics.CEILING_WARN_Y * 1.6f * v.s))
    }

    // ---------------- actors ----------------
    fun trianSun(v: View, s: TrianSun, t: Float) = with(v.scope) {
        trianGlyph(Offset((s.x - v.camX) * v.s, s.y * v.s), Physics.TRIAN_RADIUS * 0.75f * v.s, t)
    }

    fun trail(v: View, bag: Bag, trail: Skin) = with(v.scope) {
        if (trail.id == "none" || bag.trailCount < 2) return@with
        for (i in 1 until bag.trailCount) {
            val a = 1f - i / bag.trailCount.toFloat()
            val x = (bag.trail[i * 2] - v.camX) * v.s
            val y = bag.trail[i * 2 + 1] * v.s
            when (trail.id) {
                "streak" -> {
                    val px = (bag.trail[(i - 1) * 2] - v.camX) * v.s
                    val py = bag.trail[(i - 1) * 2 + 1] * v.s
                    drawLine(trail.body.copy(alpha = a * 0.6f), Offset(px, py), Offset(x, y), strokeWidth = 8f * a * v.s, cap = StrokeCap.Round)
                }
                "confetti" -> drawRect(if (i % 2 == 0) trail.body.copy(alpha = a) else trail.accent.copy(alpha = a),
                    Offset(x + sin(i * 2.3f) * 10f * v.s, y + cos(i * 1.7f) * 10f * v.s), Size(7f * v.s, 7f * v.s))
                "trian_trail" -> if (i % 2 == 0) tri(Offset(x, y), (12f * a + 3f) * v.s, i * 0.6f, trail.body.copy(alpha = a * 0.8f))
            }
        }
    }

    fun bag(v: View, x: Float, y: Float, rot: Float, squish: Float, skin: Skin, r: Float, alpha: Float = 1f, time: Float = 0f) = with(v.scope) {
        val cx = (x - v.camX) * v.s
        val cy = y * v.s
        val R = r * v.s
        val a = alpha * skin.alpha
        withTransform({ translate(cx, cy); rotateRad(rot, Offset.Zero) }) {
            val puff = 1f + squish * 0.25f
            path.reset()
            path.moveTo(-0.62f * R, -0.55f * R)
            path.cubicTo(-0.95f * R * puff, 0.1f * R, -0.85f * R * puff, 0.8f * R, -0.55f * R, 0.95f * R)
            path.quadraticTo(0f, 1.08f * R, 0.55f * R, 0.95f * R)
            path.cubicTo(0.85f * R * puff, 0.8f * R, 0.95f * R * puff, 0.1f * R, 0.62f * R, -0.55f * R)
            // handles
            path.cubicTo(0.6f * R, -1.05f * R, 0.22f * R, -1.1f * R, 0.24f * R, -0.55f * R)
            path.lineTo(-0.24f * R, -0.55f * R)
            path.cubicTo(-0.22f * R, -1.1f * R, -0.6f * R, -1.05f * R, -0.62f * R, -0.55f * R)
            path.close()
            drawPath(path, skin.body.copy(alpha = a))
            drawPath(path, skin.accent.copy(alpha = a * 0.9f), style = Stroke(2.2f * v.s))
            // handle holes
            drawCircle(Color.Black.copy(alpha = 0.18f * a), 0.12f * R, Offset(-0.42f * R, -0.7f * R))
            drawCircle(Color.Black.copy(alpha = 0.18f * a), 0.12f * R, Offset(0.42f * R, -0.7f * R))
            // crinkles
            drawLine(skin.accent.copy(alpha = 0.5f * a), Offset(-0.3f * R, 0f), Offset(-0.15f * R, 0.6f * R), strokeWidth = 1.5f * v.s)
            drawLine(skin.accent.copy(alpha = 0.5f * a), Offset(0.35f * R, -0.1f * R), Offset(0.2f * R, 0.5f * R), strokeWidth = 1.5f * v.s)
            when (skin.print) {
                1 -> { // grocery: red smile and "thank you"
                    drawArc(skin.accent.copy(alpha = a), 10f, 160f, false, Offset(-0.35f * R, -0.05f * R), Size(0.7f * R, 0.5f * R), style = Stroke(3f * v.s))
                    drawCircle(skin.accent.copy(alpha = a), 0.07f * R, Offset(-0.18f * R, 0.02f * R))
                    drawCircle(skin.accent.copy(alpha = a), 0.07f * R, Offset(0.18f * R, 0.02f * R))
                }
                2 -> { // gift: ribbon + bow
                    drawLine(skin.accent.copy(alpha = a), Offset(0f, -0.55f * R), Offset(0f, 1f * R), strokeWidth = 5f * v.s)
                    drawCircle(skin.accent.copy(alpha = a), 0.16f * R, Offset(-0.15f * R, -0.5f * R))
                    drawCircle(skin.accent.copy(alpha = a), 0.16f * R, Offset(0.15f * R, -0.5f * R))
                }
                3 -> { // rainbow stripes
                    val cs = listOf(0xFFFF6B6B, 0xFFFFB86B, 0xFFFFE66B, 0xFF6BFF8E, 0xFF6BCBFF, 0xFFA66BFF)
                    cs.forEachIndexed { i, c -> drawLine(Color(c).copy(alpha = a), Offset(-0.7f * R, (-0.3f + i * 0.2f) * R), Offset(0.7f * R, (-0.3f + i * 0.2f) * R), strokeWidth = 4f * v.s) }
                }
                4 -> for (i in 0 until 5) drawCircle(skin.accent.copy(alpha = a), 0.06f * R, Offset((hash(i) - 0.5f) * 1.1f * R, (hash(i + 9) * 1.2f - 0.3f) * R))
                5 -> { // chatty: a face
                    val blink = if ((time % 3.5f) < 0.12f) 0.02f else 0.1f
                    drawOval(skin.accent.copy(alpha = a), Offset(-0.3f * R, 0.05f * R), Size(0.14f * R, blink * 2 * R))
                    drawOval(skin.accent.copy(alpha = a), Offset(0.16f * R, 0.05f * R), Size(0.14f * R, blink * 2 * R))
                    drawArc(skin.accent.copy(alpha = a), 20f, 140f, false, Offset(-0.2f * R, 0.25f * R), Size(0.4f * R, 0.3f * R), style = Stroke(2.5f * v.s))
                }
                6 -> tri(Offset(0f, 0.25f * R), 0.32f * R, 0f, skin.accent.copy(alpha = a))
                7 -> {
                    drawLine(skin.accent.copy(alpha = a), Offset(0f, -0.4f * R), Offset(0f, 0.9f * R), strokeWidth = 3f * v.s)
                    for (i in 0 until 3) {
                        val yy = (-0.1f + i * 0.3f) * R
                        drawLine(skin.accent.copy(alpha = a), Offset(0f, yy + 0.15f * R), Offset(-0.35f * R, yy), strokeWidth = 2f * v.s)
                        drawLine(skin.accent.copy(alpha = a), Offset(0f, yy + 0.15f * R), Offset(0.35f * R, yy), strokeWidth = 2f * v.s)
                    }
                }
            }
        }
    }

    fun bird(v: View, x: Float, y: Float, vx: Float, vy: Float, skin: Skin, t: Float, carrying: Skin?) = with(v.scope) {
        val cx = (x - v.camX) * v.s
        val cy = y * v.s
        val s = v.s * 1.35f
        val dir = if (vx >= 0) 1f else -1f
        val flap = sin(t * 14f)
        withTransform({ translate(cx, cy); rotateRad((vy / 2400f).coerceIn(-0.5f, 0.5f) * dir, Offset.Zero); scale(dir, 1f, Offset.Zero) }) {
            drawOval(skin.body, Offset(-34f * s, -16f * s), Size(62f * s, 32f * s))
            drawCircle(skin.body, 15f * s, Offset(26f * s, -12f * s))
            drawCircle(Color.White, 5f * s, Offset(31f * s, -15f * s))
            drawCircle(Color.Black, 2.6f * s, Offset(32f * s, -15f * s))
            path.reset()
            path.moveTo(39f * s, -12f * s); path.lineTo(54f * s, -7f * s); path.lineTo(39f * s, -3f * s); path.close()
            drawPath(path, Color(0xFFF2A23A))
            // tail
            path.reset()
            path.moveTo(-30f * s, -6f * s); path.lineTo(-56f * s, -18f * s); path.lineTo(-52f * s, 6f * s); path.close()
            drawPath(path, skin.accent)
            // wing
            path.reset()
            path.moveTo(-10f * s, -6f * s)
            path.lineTo(14f * s, -6f * s)
            path.lineTo(-4f * s, (-6f - 38f * flap) * s)
            path.close()
            drawPath(path, skin.accent)
        }
        if (carrying != null) bag(v, x + dir * 20f, y + 34f, 0f, 0f, carrying, 18f)
    }

    fun human(v: View, x: Float, skin: Skin, t: Float, walking: Boolean, phoneTo: Offset?) = with(v.scope) {
        val px = (x - v.camX) * v.s
        val g = Physics.GROUND_Y * v.s
        val s = v.s * 1.5f
        val leg = if (walking) sin(t * 8f) * 9f * s else 0f
        drawLine(skin.accent, Offset(px, g - 30f * s), Offset(px + leg, g), strokeWidth = 7f * s, cap = StrokeCap.Round)
        drawLine(skin.accent, Offset(px, g - 30f * s), Offset(px - leg, g), strokeWidth = 7f * s, cap = StrokeCap.Round)
        drawRoundRect(skin.body, Offset(px - 13f * s, g - 76f * s), Size(26f * s, 48f * s), CornerRadius(9f * s))
        drawCircle(Color(0xFFE0B48F), 12f * s, Offset(px, g - 90f * s))
        drawArc(skin.body, 180f, 180f, true, Offset(px - 14f * s, g - 105f * s), Size(28f * s, 26f * s)) // hood
        if (phoneTo != null) {
            val dx = phoneTo.x - px; val dy = phoneTo.y - (g - 68f * s)
            val d = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
            val hand = Offset(px + dx / d * 30f * s, g - 68f * s + dy / d * 30f * s)
            drawLine(skin.body, Offset(px, g - 66f * s), hand, strokeWidth = 7f * s, cap = StrokeCap.Round)
            drawRoundRect(Color(0xFF15171C), hand - Offset(6f * s, 10f * s), Size(12f * s, 20f * s), CornerRadius(3f * s))
        }
    }

    fun label(v: View, text: String, at: Offset, color: Color = Color.White, sizeUnits: Float = 26f, bg: Color? = null) = with(v.scope) {
        val style = TextStyle(color = color, fontSize = (sizeUnits * v.s / density).sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        val layout = v.text.measure(text, style, constraints = Constraints(maxWidth = (size.width * 0.45f).toInt().coerceAtLeast(10)))
        val tl = Offset(at.x - layout.size.width / 2f, at.y - layout.size.height / 2f)
        if (bg != null) drawRoundRect(bg, tl - Offset(12f * v.s, 8f * v.s), Size(layout.size.width + 24f * v.s, layout.size.height + 16f * v.s), CornerRadius(14f * v.s))
        drawText(layout, topLeft = tl)
    }

    /** a speech bubble that points at something in the world */
    fun bubble(v: View, text: String, wx: Float, wy: Float, alpha: Float) = with(v.scope) {
        if (alpha <= 0f) return@with
        val style = TextStyle(color = Color(0xFF1B1F27).copy(alpha = alpha), fontSize = (24f * v.s / density).sp, fontWeight = FontWeight.Medium)
        val layout = v.text.measure(text, style, constraints = Constraints(maxWidth = (420f * v.s).toInt()))
        val ax = (wx - v.camX) * v.s
        val ay = wy * v.s
        val w = layout.size.width + 28f * v.s
        val h = layout.size.height + 20f * v.s
        var bx = ax - w * 0.3f
        val by = (ay - 60f * v.s - h).coerceAtLeast(8f * v.s)
        bx = bx.coerceIn(8f * v.s, size.width - w - 8f * v.s)
        val bg = Color.White.copy(alpha = 0.95f * alpha)
        drawRoundRect(bg, Offset(bx, by), Size(w, h), CornerRadius(18f * v.s))
        path.reset()
        val tx = ax.coerceIn(bx + 20f * v.s, bx + w - 20f * v.s)
        path.moveTo(tx - 10f * v.s, by + h - 1f); path.lineTo(tx + 10f * v.s, by + h - 1f); path.lineTo(ax, ay - 30f * v.s); path.close()
        drawPath(path, bg)
        drawText(layout, topLeft = Offset(bx + 14f * v.s, by + 10f * v.s))
    }

    fun ghost(v: View, x: Float, y: Float, skin: Skin) = bag(v, x, y, 0f, 0f, skin, Physics.BAG_RADIUS, alpha = 0.3f)

    fun finishLine(v: View, x: Float) = with(v.scope) {
        val sx = (x - v.camX) * v.s
        if (sx < -50 || sx > size.width + 50) return@with
        val sq = 30f * v.s
        var y = 0f
        var i = 0
        while (y < Physics.GROUND_Y * v.s) {
            drawRect(if (i % 2 == 0) Color.White.copy(alpha = 0.8f) else Color.Black.copy(alpha = 0.6f), Offset(sx, y), Size(sq, sq))
            drawRect(if (i % 2 == 1) Color.White.copy(alpha = 0.8f) else Color.Black.copy(alpha = 0.6f), Offset(sx + sq, y), Size(sq, sq))
            y += sq; i++
        }
    }

    fun checkpoint(v: View, x: Float, reached: Boolean) = with(v.scope) {
        val sx = (x - v.camX) * v.s
        if (sx < -50 || sx > size.width + 50) return@with
        val g = Physics.GROUND_Y * v.s
        drawLine(Color(0xFFDDDDDD), Offset(sx, g), Offset(sx, g - 200f * v.s), strokeWidth = 5f * v.s)
        path.reset()
        path.moveTo(sx, g - 200f * v.s); path.lineTo(sx + 70f * v.s, g - 175f * v.s); path.lineTo(sx, g - 150f * v.s); path.close()
        drawPath(path, if (reached) Color(0xFF4CD07D) else Color(0xFFFFB13B))
    }

    fun abs01(x: Float) = abs(x)
}
