package app.thewind.modes

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.thewind.data.Skin
import app.thewind.game.GRAV_NORMAL
import app.thewind.game.GRAV_REVERSED
import app.thewind.game.Physics
import app.thewind.game.Vehicle
import app.thewind.game.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** everything drawn inside a boss arena: the devil's tint, hazards, light orbs, portals, the bosses, theBAG's shapes */
object FightArt {
    private val path = Path()
    private val devil = Color(0xFFFF3B4E)

    private fun bossColor(n: Int) = when (n) {
        1 -> Color(0xFFFFB13B)
        2 -> Color(0xFF7DF9FF)
        3 -> Color(0xFFE8E8F0)
        else -> Color(0xFF5DA9FF)
    }

    fun draw(v: View, f: BossFight, skin: Skin, time: Float) = with(v.scope) {
        val s = v.s
        fun sx(x: Float) = (x - v.camX) * s
        val top = Physics.FIGHT_TOP * s
        val bottom = Physics.FIGHT_BOTTOM * s
        val accent = bossColor(f.n)

        // the devil's tint over the city
        drawRect(Color(0xFF0B0610).copy(alpha = 0.55f), Offset.Zero, size)
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, devil.copy(alpha = 0.18f)), size.height * 0.5f, size.height), Offset.Zero, size)
        // floor and ceiling
        drawRect(Color(0xFF07040A).copy(alpha = 0.9f), Offset.Zero, Size(size.width, top))
        drawRect(Color(0xFF07040A).copy(alpha = 0.9f), Offset(0f, bottom), Size(size.width, size.height - bottom))
        drawLine(accent.copy(alpha = 0.8f), Offset(0f, top), Offset(size.width, top), 3f * s)
        drawLine(accent.copy(alpha = 0.8f), Offset(0f, bottom), Offset(size.width, bottom), 3f * s)
        // grid lines scrolling by, so the speed reads
        val step = 240f
        var gx = -(v.camX % step)
        while (gx < v.viewW) {
            drawLine(accent.copy(alpha = 0.07f), Offset(gx * s, top), Offset(gx * s, bottom), 2f * s)
            gx += step
        }

        // the boss sits at the right edge
        boss(this, v, f, sx(f.bossX), f.bossY * s, time)

        // static hazards
        for (h in f.haz) {
            val x = sx(h.x)
            if (x > size.width + 200f || x + h.w * s < -200f) continue
            when (h.kind) {
                BossFight.BLOCK -> {
                    drawRect(Color(0xFF1A0E16), Offset(x, h.y * s), Size(h.w * s, h.h * s))
                    drawRect(devil.copy(alpha = 0.85f), Offset(x, h.y * s), Size(h.w * s, h.h * s), style = Stroke(3f * s))
                }
                BossFight.SPIKE -> {
                    path.reset()
                    if (h.up) {
                        path.moveTo(x, h.y * s); path.lineTo(x + h.w * s, h.y * s); path.lineTo(x + h.w / 2 * s, (h.y + h.h) * s)
                    } else {
                        path.moveTo(x, h.y * s); path.lineTo(x + h.w * s, h.y * s); path.lineTo(x + h.w / 2 * s, (h.y - h.h) * s)
                    }
                    path.close()
                    drawPath(path, Color(0xFF1A0E16))
                    drawPath(path, devil, style = Stroke(3f * s))
                }
                else -> {}
            }
        }

        // god's light
        for (o in f.orbs) {
            if (o.taken) continue
            val x = sx(o.x)
            if (x < -100f || x > size.width + 100f) continue
            val pulse = 1f + sin(time * 6f + o.x) * 0.12f
            val c = Offset(x, o.y * s)
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF6C8).copy(alpha = 0.7f), Color.Transparent), c, Physics.ORB_RADIUS * 2.4f * s),
                Physics.ORB_RADIUS * 2.4f * s, c)
            drawCircle(Color(0xFFFFF3B0), Physics.ORB_RADIUS * 0.6f * pulse * s, c)
            drawCircle(Color.White, Physics.ORB_RADIUS * 0.6f * pulse * s, c, style = Stroke(3f * s))
        }

        // corridors (dart and leaf)
        val wall = Color(0xFF1A0E16)
        for (l in f.lanes) {
            val x0 = sx(l.x0); val x1 = sx(l.x1)
            if (x1 < -50f || x0 > size.width + 50f) continue
            path.reset()
            path.moveTo(x0, -10f); path.lineTo(x1, -10f)
            path.lineTo(x1, (l.c1 - l.g1 / 2) * s); path.lineTo(x0, (l.c0 - l.g0 / 2) * s); path.close()
            drawPath(path, wall)
            path.reset()
            path.moveTo(x0, size.height + 10f); path.lineTo(x1, size.height + 10f)
            path.lineTo(x1, (l.c1 + l.g1 / 2) * s); path.lineTo(x0, (l.c0 + l.g0 / 2) * s); path.close()
            drawPath(path, wall)
            drawLine(devil, Offset(x0, (l.c0 - l.g0 / 2) * s), Offset(x1, (l.c1 - l.g1 / 2) * s), 3f * s, cap = StrokeCap.Round)
            drawLine(devil, Offset(x0, (l.c0 + l.g0 / 2) * s), Offset(x1, (l.c1 + l.g1 / 2) * s), 3f * s, cap = StrokeCap.Round)
        }

        // mode lines and gravity lines, across the whole arena
        for (p in f.portals) {
            val x = sx(p.x)
            if (x < -80f || x > size.width + 80f) continue
            val dim = if (p.used) 0.35f else 1f
            val gcol = when (p.grav) { null -> null; 1f -> GRAV_NORMAL; else -> GRAV_REVERSED }
            val mcol = p.mode?.color
            val mid = Physics.FIGHT_BOTTOM / 2 * s + Physics.FIGHT_TOP / 2 * s
            fun line(c: Color, y0: Float, y1: Float) {
                drawLine(c.copy(alpha = 0.25f * dim), Offset(x, y0), Offset(x, y1), 22f * s)
                drawLine(c.copy(alpha = dim), Offset(x, y0), Offset(x, y1), 7f * s)
            }
            when {
                mcol != null && gcol != null -> { line(gcol, top, mid); line(mcol, mid, bottom) }  // split: resets gravity too
                mcol != null -> line(mcol, top, bottom)
                gcol != null -> line(gcol, top, bottom)
            }
            val c = Offset(x, mid)
            val ring = mcol ?: gcol!!
            drawCircle(Color(0xFF0B0610).copy(alpha = 0.9f), 40f * s, c)
            drawCircle(ring.copy(alpha = dim), 40f * s, c, style = Stroke(5f * s))
            val m = p.mode
            if (m != null) icon(this, m, c, 22f * s, ring.copy(alpha = dim))
            else { // an arrow: which way you'll fall
                val dir = if (p.grav == 1f) 1f else -1f
                path.reset()
                path.moveTo(c.x - 16f * s, c.y - 8f * s * dir); path.lineTo(c.x + 16f * s, c.y - 8f * s * dir); path.lineTo(c.x, c.y + 16f * s * dir); path.close()
                drawPath(path, ring.copy(alpha = dim))
            }
        }

        // the boss's attacks
        for (h in f.haz) {
            val x = sx(h.x)
            when (h.kind) {
                BossFight.LASER -> {
                    val y = h.y * s
                    if (!h.active) {
                        val a = 0.25f + 0.25f * sin(time * 20f)
                        drawLine(devil.copy(alpha = a), Offset(0f, y), Offset(size.width, y), 3f * s)
                        drawRect(devil.copy(alpha = 0.08f), Offset(0f, y - h.h / 2 * s), Size(size.width, h.h * s))
                    } else {
                        drawRect(devil.copy(alpha = 0.45f), Offset(0f, y - h.h * s), Size(size.width, h.h * 2 * s))
                        drawRect(Color.White.copy(alpha = 0.9f), Offset(0f, y - h.h / 4 * s), Size(size.width, h.h / 2 * s))
                    }
                }
                BossFight.VOID -> {
                    val r = Size(h.w * s, h.h * s)
                    if (!h.active) {
                        drawRect(Color.Black.copy(alpha = 0.25f + 0.2f * sin(time * 18f)), Offset(x, h.y * s), r)
                        drawRect(Color(0xFF7DF9FF).copy(alpha = 0.5f), Offset(x, h.y * s), r, style = Stroke(2f * s))
                    } else {
                        val j = sin(time * 40f + h.x) * 5f * s
                        drawRect(Color(0xFFFF3BD5).copy(alpha = 0.5f), Offset(x - j, h.y * s), r)
                        drawRect(Color(0xFF7DF9FF).copy(alpha = 0.5f), Offset(x + j, h.y * s), r)
                        drawRect(Color.Black, Offset(x, h.y * s), r)
                    }
                }
                BossFight.PAWN -> {
                    if (!h.active) {
                        drawLine(Color.White.copy(alpha = 0.25f + 0.2f * sin(time * 16f)), Offset(x + h.w / 2 * s, Physics.FIGHT_TOP * s),
                            Offset(x + h.w / 2 * s, Physics.FIGHT_BOTTOM * s), 3f * s)
                    } else pawn(this, x, h.y * s, h.w * s)
                }
                BossFight.MINE -> {
                    val c = Offset(x, h.y * s)
                    val a = if (h.active) 1f else 0.4f
                    val col = bossColor(f.n)
                    drawCircle(devil.copy(alpha = 0.25f * a), h.w * 1.8f * s, c)
                    when (f.n) {
                        1 -> gear(this, c, h.w * s, time * 3f, col.copy(alpha = a))
                        4 -> bubble(this, c, h.w * s)
                        else -> {
                            drawCircle(Color.Black.copy(alpha = a), h.w * s, c)
                            drawCircle(col.copy(alpha = a), h.w * s, c, style = Stroke(3f * s))
                        }
                    }
                }
                BossFight.BULLET, BossFight.SINE -> {
                    val c = Offset(x, h.y * s)
                    val col = when (f.n) { 1 -> Color(0xFFFFB13B); 2 -> Color(0xFFFF3BD5); 3 -> Color(0xFFE8E8F0); else -> Color(0xFFFF4D5E) }
                    drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.5f), Color.Transparent), c, h.w * 2.2f * s), h.w * 2.2f * s, c)
                    if (f.n == 1) gear(this, c, h.w * s, time * 4f, col) else if (f.n == 4) bubble(this, c, h.w * s) else drawCircle(col, h.w * s, c)
                }
            }
        }

        // beams of light flying into the boss
        for (b in f.beams) {
            val k = b.t.coerceIn(0f, 1f)
            val bx = sx(b.x) + (sx(f.bossX) - sx(b.x)) * k
            val by = b.y * s + (f.bossY * s - b.y * s) * k
            drawLine(Color(0xFFFFF3B0).copy(alpha = 0.9f), Offset(bx - 60f * s, by), Offset(bx, by), 8f * s, cap = StrokeCap.Round)
            drawCircle(Color.White, 10f * s, Offset(bx, by))
        }

        // trail + theBAG
        val r = f.rider
        val tc = r.mode.color
        for (i in 1 until f.trailN) {
            val a = 1f - i / f.trailN.toFloat()
            drawLine(tc.copy(alpha = 0.55f * a), Offset(sx(f.trail[i * 2 - 2]), f.trail[i * 2 - 1] * s), Offset(sx(f.trail[i * 2]), f.trail[i * 2 + 1] * s),
                (if (r.mode == Vehicle.DART) 10f else 6f) * a * s, cap = StrokeCap.Round)
        }
        if (f.invuln <= 0f || (f.invuln * 10f).toInt() % 2 == 0) rider(this, v, sx(r.x), r.y * s, r, skin, time)

        // hurt flash
        if (f.hurtFlash > 0f) drawRect(Brush.radialGradient(listOf(Color.Transparent, devil.copy(alpha = 0.4f * f.hurtFlash)),
            Offset(size.width / 2, size.height / 2), size.width * 0.7f), Offset.Zero, size)
    }

    // ---------------- theBAG's shapes ----------------

    private fun rider(d: DrawScope, v: View, x: Float, y: Float, r: app.thewind.game.Rider, skin: Skin, time: Float) = with(d) {
        val s = v.s * 1.3f  // drawn a bit bigger than the hitbox, like gd
        val body = skin.body
        val c = Offset(x, y)
        // upside down: the drawing flips too (the dart and volley already point the right way)
        val flip = r.grav < 0f && r.mode != Vehicle.DART && r.mode != Vehicle.VOLLEY
        val deg = Math.toDegrees(r.rot.toDouble()).toFloat() * (if (flip) -1f else 1f)
        scale(1f, if (flip) -1f else 1f, c) { rotate(deg, c) {
            when (r.mode) {
                Vehicle.DART -> {
                    // a paper-dart bag with a tiny fan pushing from behind
                    path.reset()
                    path.moveTo(x + 30f * s, y); path.lineTo(x - 22f * s, y - 18f * s); path.lineTo(x - 12f * s, y); path.lineTo(x - 22f * s, y + 18f * s); path.close()
                    drawPath(path, body)
                    drawPath(path, Vehicle.DART.color, style = Stroke(3f * s))
                    fan(this, Offset(x - 32f * s, y), 12f * s, time * 40f)
                }
                Vehicle.BOUNCY -> {
                    // theBAG standing on two little legs, handles up like ears
                    val step = if (r.grounded) sin(time * 22f) * 5f * s else 0f
                    drawLine(Color(0xFF3A3F4A), Offset(x - 9f * s, y + 14f * s), Offset(x - 9f * s + step, y + 30f * s), 6f * s, cap = StrokeCap.Round)
                    drawLine(Color(0xFF3A3F4A), Offset(x + 9f * s, y + 14f * s), Offset(x + 9f * s - step, y + 30f * s), 6f * s, cap = StrokeCap.Round)
                    drawRoundRect(body, Offset(x - 22f * s, y - 20f * s), Size(44f * s, 38f * s), CornerRadius(10f * s))
                    drawRoundRect(Vehicle.BOUNCY.color, Offset(x - 22f * s, y - 20f * s), Size(44f * s, 38f * s), CornerRadius(10f * s), style = Stroke(3f * s))
                    drawCircle(body, 7f * s, Offset(x - 12f * s, y - 24f * s)); drawCircle(body, 7f * s, Offset(x + 12f * s, y - 24f * s))
                    drawCircle(Color(0xFF1A1A22), 3.5f * s, Offset(x + 8f * s, y - 6f * s))
                }
                Vehicle.VOLLEY -> {
                    // theBAG scrunched into a ball
                    drawCircle(body, 28f * s, c)
                    drawCircle(Vehicle.VOLLEY.color, 28f * s, c, style = Stroke(4f * s))
                    drawLine(Vehicle.VOLLEY.color, Offset(x - 26f * s, y), Offset(x + 26f * s, y), 3f * s)
                    drawLine(Vehicle.VOLLEY.color, Offset(x, y - 26f * s), Offset(x, y + 26f * s), 3f * s)
                    drawLine(skin.accent, Offset(x - 16f * s, y - 10f * s), Offset(x + 12f * s, y + 14f * s), 2f * s)
                }
                Vehicle.FAN -> {
                    // a desk fan with theBAG tied to its back, puffed up by the wind
                    drawRoundRect(Color(0xFF3A3F4A), Offset(x - 8f * s, y + 6f * s), Size(16f * s, 24f * s), CornerRadius(4f * s))
                    fan(this, Offset(x + 10f * s, y), 24f * s, time * 50f)
                    drawCircle(Vehicle.FAN.color, 26f * s, Offset(x + 10f * s, y), style = Stroke(3f * s))
                    drawOval(body, Offset(x - 50f * s, y - 22f * s), Size(40f * s, 34f * s))
                    drawOval(skin.accent.copy(alpha = 0.6f), Offset(x - 50f * s, y - 22f * s), Size(40f * s, 34f * s), style = Stroke(2f * s))
                }
                Vehicle.LEAF -> {
                    // a big leaf, theBAG riding on top
                    path.reset()
                    path.moveTo(x - 38f * s, y + 6f * s)
                    path.quadraticTo(x, y - 26f * s, x + 38f * s, y + 2f * s)
                    path.quadraticTo(x, y + 26f * s, x - 38f * s, y + 6f * s)
                    path.close()
                    drawPath(path, Vehicle.LEAF.color)
                    drawLine(Color(0xFF9C7F12), Offset(x - 38f * s, y + 6f * s), Offset(x + 34f * s, y + 2f * s), 2.5f * s)
                    drawOval(body, Offset(x - 14f * s, y - 30f * s), Size(28f * s, 26f * s))
                }
            }
        } }
        if (r.flipFx > 0f) drawCircle((if (r.grav > 0) GRAV_NORMAL else GRAV_REVERSED).copy(alpha = r.flipFx * 0.7f), (60f - 30f * r.flipFx) * s, c, style = Stroke(3f * s))
    }

    /** the little symbol inside a mode line */
    private fun icon(d: DrawScope, m: Vehicle, c: Offset, r: Float, col: Color) = with(d) {
        when (m) {
            Vehicle.DART -> {
                path.reset()
                path.moveTo(c.x + r, c.y); path.lineTo(c.x - r * 0.8f, c.y - r * 0.7f); path.lineTo(c.x - r * 0.4f, c.y); path.lineTo(c.x - r * 0.8f, c.y + r * 0.7f); path.close()
                drawPath(path, col)
            }
            Vehicle.BOUNCY -> {
                drawRoundRect(col, Offset(c.x - r * 0.7f, c.y - r * 0.8f), Size(r * 1.4f, r * 1.1f), CornerRadius(r * 0.3f))
                drawLine(col, Offset(c.x - r * 0.35f, c.y + r * 0.3f), Offset(c.x - r * 0.35f, c.y + r), r * 0.25f)
                drawLine(col, Offset(c.x + r * 0.35f, c.y + r * 0.3f), Offset(c.x + r * 0.35f, c.y + r), r * 0.25f)
            }
            Vehicle.VOLLEY -> {
                drawCircle(col, r * 0.9f, c, style = Stroke(r * 0.22f))
                drawLine(col, Offset(c.x - r * 0.9f, c.y), Offset(c.x + r * 0.9f, c.y), r * 0.18f)
                drawLine(col, Offset(c.x, c.y - r * 0.9f), Offset(c.x, c.y + r * 0.9f), r * 0.18f)
            }
            Vehicle.FAN -> for (i in 0 until 3) {
                val a = i * 2.094f + 0.5f
                drawLine(col, c, Offset(c.x + cos(a) * r, c.y + sin(a) * r), r * 0.45f, cap = StrokeCap.Round)
            }
            Vehicle.LEAF -> {
                path.reset()
                path.moveTo(c.x - r, c.y + r * 0.2f)
                path.quadraticTo(c.x, c.y - r * 0.9f, c.x + r, c.y)
                path.quadraticTo(c.x, c.y + r * 0.9f, c.x - r, c.y + r * 0.2f)
                path.close()
                drawPath(path, col)
            }
        }
    }

    private fun fan(d: DrawScope, c: Offset, r: Float, spin: Float) = with(d) {
        drawCircle(Color(0xFF2B2E3A), r, c)
        rotate(spin * 57f, c) {
            for (i in 0 until 3) {
                val a = i * 2.094f
                drawLine(Color(0xFFDDE3EA), c, Offset(c.x + cos(a) * r * 0.9f, c.y + sin(a) * r * 0.9f), r * 0.45f, cap = StrokeCap.Round)
            }
        }
        drawCircle(Color(0xFF8E98A6), r * 0.25f, c)
    }

    // ---------------- the devil's creatures ----------------

    private fun boss(d: DrawScope, v: View, f: BossFight, x: Float, y: Float, time: Float) = with(d) {
        val s = v.s
        val hit = f.bossFlash > 0f && (f.bossFlash * 12f).toInt() % 2 == 0
        val accent = if (hit) Color.White else bossColor(f.n)
        val c = Offset(x, y)
        drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.35f), Color.Transparent), c, 260f * s), 260f * s, c)
        when (f.n) {
            1 -> { // chronophage: a clock that eats time, one eye where the hands meet
                drawCircle(Color(0xFF140A08), 150f * s, c)
                for (i in 0 until 12) {
                    val a = i * PI.toFloat() / 6f
                    drawLine(accent, Offset(x + cos(a) * 120f * s, y + sin(a) * 120f * s), Offset(x + cos(a) * 140f * s, y + sin(a) * 140f * s), 6f * s)
                }
                for (i in 0 until 16) { // teeth around the rim
                    val a = i * PI.toFloat() / 8f + time * 0.3f
                    path.reset()
                    path.moveTo(x + cos(a - 0.12f) * 150f * s, y + sin(a - 0.12f) * 150f * s)
                    path.lineTo(x + cos(a) * 178f * s, y + sin(a) * 178f * s)
                    path.lineTo(x + cos(a + 0.12f) * 150f * s, y + sin(a + 0.12f) * 150f * s); path.close()
                    drawPath(path, accent.copy(alpha = 0.8f))
                }
                drawCircle(accent, 150f * s, c, style = Stroke(6f * s))
                val h1 = time * 2.4f; val h2 = time * 0.4f
                drawLine(devil, c, Offset(x + cos(h1) * 125f * s, y + sin(h1) * 125f * s), 8f * s, cap = StrokeCap.Round)
                drawLine(accent, c, Offset(x + cos(h2) * 85f * s, y + sin(h2) * 85f * s), 12f * s, cap = StrokeCap.Round)
                eye(this, c, 34f * s, f, devil)
            }
            2 -> { // the null: a torn square of nothing
                val j = sin(time * 13f) * 8f * s
                val r = 150f * s
                drawRect(Color(0xFFFF3BD5).copy(alpha = 0.55f), Offset(x - r - j, y - r), Size(r * 2, r * 2))
                drawRect(Color(0xFF7DF9FF).copy(alpha = 0.55f), Offset(x - r + j, y - r + j * 0.5f), Size(r * 2, r * 2))
                drawRect(Color.Black, Offset(x - r, y - r), Size(r * 2, r * 2))
                for (i in 0 until 5) {
                    val yy = y - r + ((time * 300f + i * 97f) % (r * 2 / s)) * s
                    drawRect(Color.White.copy(alpha = 0.12f), Offset(x - r, yy), Size(r * 2, 4f * s))
                }
                drawCircle(Color.White, 40f * s, c, style = Stroke(5f * s))
                drawCircle(if (hit) Color.White else Color(0xFF7DF9FF), 10f * s, Offset(x - 8f * s + j, y))
            }
            3 -> { // stalemate: a giant black chess king
                val k = s
                val marble = Color(0xFF15151C)
                drawRoundRect(marble, Offset(x - 130f * k, y + 110f * k), Size(260f * k, 50f * k), CornerRadius(12f * k))
                path.reset()
                path.moveTo(x - 100f * k, y + 110f * k); path.lineTo(x - 60f * k, y - 90f * k)
                path.lineTo(x + 60f * k, y - 90f * k); path.lineTo(x + 100f * k, y + 110f * k); path.close()
                drawPath(path, marble)
                drawPath(path, accent.copy(alpha = 0.7f), style = Stroke(4f * k))
                drawRoundRect(marble, Offset(x - 90f * k, y - 130f * k), Size(180f * k, 44f * k), CornerRadius(14f * k))
                drawRoundRect(accent.copy(alpha = 0.7f), Offset(x - 90f * k, y - 130f * k), Size(180f * k, 44f * k), CornerRadius(14f * k), style = Stroke(4f * k))
                drawLine(accent, Offset(x, y - 130f * k), Offset(x, y - 210f * k), 14f * k)
                drawLine(accent, Offset(x - 32f * k, y - 178f * k), Offset(x + 32f * k, y - 178f * k), 14f * k)
                drawLine(Color.White.copy(alpha = 0.25f), Offset(x - 30f * k, y - 60f * k), Offset(x + 10f * k, y + 40f * k), 3f * k) // a crack
                drawCircle(devil, 12f * k, Offset(x - 30f * k, y - 30f * k)); drawCircle(devil, 12f * k, Offset(x + 30f * k, y - 30f * k))
            }
            else -> { // society: a wall of screens with one huge eye in the middle
                for (i in 0 until 9) {
                    val gx = (i % 3 - 1) * 110f * s; val gy = (i / 3 - 1) * 90f * s
                    val wob = sin(time * 2f + i) * 6f * s
                    val scr = Offset(x + gx - 48f * s, y + gy - 38f * s + wob)
                    drawRoundRect(Color(0xFF0C0F16), scr, Size(96f * s, 76f * s), CornerRadius(10f * s))
                    drawRoundRect(accent.copy(alpha = 0.35f + 0.25f * sin(time * 5f + i * 1.7f)), scr + Offset(6f * s, 6f * s), Size(84f * s, 64f * s), CornerRadius(6f * s))
                    if (i != 4) for (l in 0 until 3) drawRect(Color.White.copy(alpha = 0.3f), scr + Offset(14f * s, (16f + l * 16f) * s), Size((40f + (i * 13 + l * 7) % 30) * s, 6f * s))
                }
                for (i in 0 until 6) { // cables
                    val a = i * 1.05f + sin(time + i) * 0.2f
                    drawLine(Color(0xFF1C1F2A), c, Offset(x + cos(a) * 230f * s, y + sin(a) * 210f * s), 8f * s, cap = StrokeCap.Round)
                }
                eye(this, c, 44f * s, f, devil)
            }
        }
    }

    private fun eye(d: DrawScope, c: Offset, r: Float, f: BossFight, iris: Color) = with(d) {
        drawOval(Color(0xFFF4EFE6), Offset(c.x - r * 1.5f, c.y - r), Size(r * 3f, r * 2f))
        // it looks at theBAG
        val dx = -r * 0.4f  // theBAG is always to its left
        val dy = ((f.rider.y - f.bossY) / 400f).coerceIn(-1f, 1f) * r * 0.4f
        drawCircle(iris, r * 0.65f, Offset(c.x + dx, c.y + dy))
        drawCircle(Color.Black, r * 0.3f, Offset(c.x + dx, c.y + dy))
    }

    private fun gear(d: DrawScope, c: Offset, r: Float, spin: Float, col: Color) = with(d) {
        rotate(spin * 57f, c) {
            for (i in 0 until 8) {
                val a = i * 0.785f
                drawLine(col, c, Offset(c.x + cos(a) * r * 1.25f, c.y + sin(a) * r * 1.25f), r * 0.5f)
            }
        }
        drawCircle(col, r, c)
        drawCircle(Color(0xFF140A08), r * 0.4f, c)
    }

    private fun bubble(d: DrawScope, c: Offset, r: Float) = with(d) {
        // a red notification badge
        drawCircle(Color(0xFFFF3B30), r, c)
        drawCircle(Color.White, r, c, style = Stroke(r * 0.18f))
        drawRect(Color.White, Offset(c.x - r * 0.12f, c.y - r * 0.5f), Size(r * 0.24f, r * 0.6f))
        drawCircle(Color.White, r * 0.13f, Offset(c.x, c.y + r * 0.4f))
    }

    private fun pawn(d: DrawScope, x: Float, y: Float, w: Float) = with(d) {
        val col = Color(0xFF15151C)
        drawRoundRect(col, Offset(x, y + w * 0.7f), Size(w, w * 0.3f), CornerRadius(w * 0.08f))
        path.reset()
        path.moveTo(x + w * 0.2f, y + w * 0.7f); path.lineTo(x + w * 0.35f, y + w * 0.35f)
        path.lineTo(x + w * 0.65f, y + w * 0.35f); path.lineTo(x + w * 0.8f, y + w * 0.7f); path.close()
        drawPath(path, col)
        drawCircle(col, w * 0.2f, Offset(x + w / 2, y + w * 0.25f))
        drawRect(Color(0xFFE8E8F0).copy(alpha = 0.6f), Offset(x, y), Size(w, w), style = Stroke(w * 0.03f))
    }
}
