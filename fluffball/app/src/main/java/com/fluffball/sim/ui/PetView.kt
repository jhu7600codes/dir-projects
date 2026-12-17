package com.fluffball.sim.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fluffball.sim.pet.Anim
import com.fluffball.sim.pet.Mood
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

val FurColors = listOf(
    Color(0xFFF48FB1), // bubblegum
    Color(0xFFB39DDB), // lavender
    Color(0xFF80CBC4), // mint
    Color(0xFFFFE082), // butter
    Color(0xFFECEFF1), // snow
    Color(0xFFFFAB91), // peach
    Color(0xFF81D4FA), // sky
)
val FurColorNames = listOf("bubblegum", "lavender", "mint", "butter", "snow", "peach", "sky")

private class Strand(
    val angle: Float,
    val r0: Float,
    val len: Float,
    val width: Float,
    val shade: Float,
    val curl: Float,
    val phase: Float,
    val x: Float = 0f,
    val y: Float = 0f,
)

private class Fur(val rim: List<Strand>, val tufts: List<Strand>)

private fun makeFur(): Fur {
    val rnd = Random(42)
    val rim = List(560) {
        Strand(
            angle = rnd.nextFloat() * 2f * PI.toFloat(),
            r0 = 0.55f + rnd.nextFloat() * 0.38f,
            len = 0.2f + rnd.nextFloat() * 0.28f,
            width = 0.022f + rnd.nextFloat() * 0.03f,
            shade = -0.3f + rnd.nextFloat() * 0.45f,
            curl = (rnd.nextFloat() - 0.5f) * 0.35f,
            phase = rnd.nextFloat() * 6.28f,
        )
    }.sortedBy { it.shade }
    val tufts = List(260) {
        val r = sqrt(rnd.nextFloat()) * 0.82f
        val a = rnd.nextFloat() * 2f * PI.toFloat()
        val x = cos(a) * r
        val y = sin(a) * r
        Strand(
            angle = a + (rnd.nextFloat() - 0.5f) * 1.2f,
            r0 = r,
            len = 0.08f + rnd.nextFloat() * 0.12f,
            width = 0.02f + rnd.nextFloat() * 0.022f,
            shade = 0.02f + rnd.nextFloat() * 0.22f - y * 0.18f,
            curl = 0f,
            phase = rnd.nextFloat() * 6.28f,
            x = x,
            y = y,
        )
    }.sortedBy { it.shade }
    return Fur(rim, tufts)
}

private fun shadeColor(base: Color, s: Float): Color =
    if (s < 0f) lerp(base, Color(0xFF1A0F1F), -s) else lerp(base, Color.White, s)

private class Face(
    val eyeOpen: Float,
    val eyeScale: Float,
    val pupil: Float,
    val brow: Float,
    val browAlpha: Float,
    val smile: Float,
    val oMouth: Float,
    val wavy: Float,
    val blush: Float,
    val tear: Float,
    val question: Float,
)

/**
 * the pompom. draws everything with canvas: fur strands, eyes, mouth, effects.
 * tap = squish + [onTap], drag across it = petting ([onPet] every so often).
 */
@Composable
fun PetView(
    mood: Mood,
    sleeping: Boolean,
    furColor: Color,
    anims: Flow<Anim>,
    onTap: () -> Unit,
    onPet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fur = remember { makeFur() }
    val rimColors = remember(furColor) { fur.rim.map { shadeColor(furColor, it.shade) } }
    val tuftColors = remember(furColor) { fur.tufts.map { shadeColor(furColor, it.shade) } }
    val dark = remember(furColor) { lerp(furColor, Color(0xFF1A0F1F), 0.55f) }
    val ink = Color(0xFF1B1428)

    val curMood by rememberUpdatedState(mood)
    val curSleeping by rememberUpdatedState(sleeping)
    val tapCb by rememberUpdatedState(onTap)
    val petCb by rememberUpdatedState(onPet)

    var time by remember { mutableFloatStateOf(0f) }
    var breathPhase by remember { mutableFloatStateOf(0f) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var finger by remember { mutableStateOf<Offset?>(null) }

    val squish = remember { Animatable(0f) }
    val wobble = remember { Animatable(0f) }
    val bounce = remember { Animatable(0f) }
    val shiver = remember { Animatable(0f) }
    val blink = remember { Animatable(0f) }
    val look = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val lean = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val ruffle = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    // frame clock: time + breathing phase (the breathing speed follows the mood)
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { n ->
                if (last != 0L) {
                    val dt = ((n - last) / 1e9f).coerceAtMost(0.1f)
                    time += dt
                    val period = when {
                        curSleeping -> 4.6f
                        curMood == Mood.SCARED -> 0.9f
                        curMood == Mood.SLEEPY -> 3.8f
                        curMood == Mood.HAPPY -> 2.2f
                        curMood == Mood.LONELY -> 3.4f
                        else -> 2.7f
                    }
                    breathPhase += dt * 2f * PI.toFloat() / period
                    if (breathPhase > 1000f) breathPhase -= (2f * PI.toFloat()) * 159f
                }
                last = n
            }
        }
    }

    // blinking
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(1800, 5200))
            blink.animateTo(1f, tween(70))
            blink.animateTo(0f, tween(120))
            if (Random.nextFloat() < 0.2f) {
                delay(110)
                blink.animateTo(1f, tween(60))
                blink.animateTo(0f, tween(110))
            }
        }
    }

    // eyes: follow the finger, otherwise glance around
    LaunchedEffect(Unit) {
        var nextGlance = 0L
        var elapsed = 0L
        while (true) {
            delay(50)
            elapsed += 50
            val f = finger
            val w = size.width.toFloat()
            val h = size.height.toFloat()
            if (curSleeping) {
                if (look.value != Offset.Zero) look.animateTo(Offset.Zero, tween(400))
                continue
            }
            if (f != null && w > 0f) {
                val c = Offset(w / 2f, h / 2f)
                val r = min(w, h) * 0.32f
                var d = (f - c) / (r * 1.6f)
                val len = d.getDistance()
                if (len > 1f) d /= len
                look.animateTo(d, tween(90))
                nextGlance = elapsed + 1200
            } else if (elapsed >= nextGlance) {
                val target = when (curMood) {
                    Mood.CURIOUS -> Offset(Random.nextFloat() * 2f - 1f, Random.nextFloat() * 1.4f - 0.7f)
                    Mood.SCARED -> Offset(Random.nextFloat() * 2f - 1f, Random.nextFloat() * 0.6f - 0.3f)
                    Mood.LONELY -> Offset(Random.nextFloat() * 0.6f - 0.3f, 0.5f)
                    Mood.SLEEPY -> Offset(Random.nextFloat() * 0.4f - 0.2f, 0.3f)
                    Mood.GRUMPY -> Offset(if (Random.nextBoolean()) 0.8f else -0.8f, 0.1f)
                    Mood.HAPPY -> if (Random.nextFloat() < 0.5f) Offset.Zero else Offset(Random.nextFloat() * 1.2f - 0.6f, Random.nextFloat() * 0.6f - 0.3f)
                }
                look.animateTo(target, tween(if (curMood == Mood.SCARED) 80 else 180, easing = FastOutSlowInEasing))
                nextGlance = elapsed + when (curMood) {
                    Mood.CURIOUS -> Random.nextLong(500, 1400)
                    Mood.SCARED -> Random.nextLong(250, 700)
                    Mood.SLEEPY, Mood.LONELY -> Random.nextLong(2500, 5000)
                    else -> Random.nextLong(1200, 3200)
                }
            }
        }
    }

    // one-shot animations requested by the pet logic
    LaunchedEffect(anims) {
        anims.collect { a ->
            when (a) {
                Anim.BOUNCE -> launch {
                    bounce.animateTo(1f, tween(170, easing = FastOutSlowInEasing))
                    bounce.animateTo(0f, spring(dampingRatio = 0.35f, stiffness = 260f))
                }
                Anim.SQUISH -> launch {
                    squish.animateTo(0.24f, tween(90))
                    squish.animateTo(0f, spring(dampingRatio = 0.28f, stiffness = 320f))
                }
                Anim.SHIVER -> launch {
                    shiver.snapTo(1f)
                    shiver.animateTo(0f, tween(1600))
                }
                Anim.WIGGLE -> launch {
                    wobble.animateTo(0f, keyframes {
                        durationMillis = 800
                        12f at 110
                        -10f at 270
                        7f at 430
                        -4f at 590
                    })
                }
                Anim.NOD -> launch {
                    repeat(2) {
                        squish.animateTo(0.1f, tween(260))
                        squish.animateTo(0f, tween(320))
                    }
                }
            }
        }
    }

    val face = Face(
        eyeOpen = animateFloatAsState(
            when (mood) {
                Mood.SLEEPY -> 0.42f
                Mood.GRUMPY -> 0.62f
                Mood.LONELY -> 0.85f
                else -> 1f
            }, tween(400), label = "eyeOpen"
        ).value,
        eyeScale = animateFloatAsState(
            when (mood) {
                Mood.SCARED -> 1.22f
                Mood.CURIOUS -> 1.12f
                Mood.SLEEPY -> 0.95f
                else -> 1f
            }, spring(0.5f, 300f), label = "eyeScale"
        ).value,
        pupil = animateFloatAsState(
            when (mood) {
                Mood.SCARED -> 0.45f
                Mood.CURIOUS -> 1.12f
                Mood.HAPPY -> 1.05f
                Mood.LONELY -> 1.15f
                else -> 0.95f
            }, tween(300), label = "pupil"
        ).value,
        brow = animateFloatAsState(
            when (mood) {
                Mood.GRUMPY -> 1f
                Mood.SCARED, Mood.LONELY -> -0.9f
                else -> 0f
            }, tween(350), label = "brow"
        ).value,
        browAlpha = animateFloatAsState(
            if (mood == Mood.GRUMPY || mood == Mood.SCARED || mood == Mood.LONELY) 1f else 0f, tween(350), label = "browA"
        ).value,
        smile = animateFloatAsState(
            when (mood) {
                Mood.HAPPY -> 1f
                Mood.CURIOUS -> 0.25f
                Mood.SLEEPY -> 0.1f
                Mood.SCARED -> -0.2f
                Mood.GRUMPY -> -0.85f
                Mood.LONELY -> -0.6f
            }, tween(400), label = "smile"
        ).value,
        oMouth = animateFloatAsState(if (mood == Mood.CURIOUS) 1f else 0f, tween(300), label = "o").value,
        wavy = animateFloatAsState(if (mood == Mood.SCARED) 1f else 0f, tween(300), label = "wavy").value,
        blush = animateFloatAsState(
            when (mood) {
                Mood.HAPPY -> 1f
                Mood.CURIOUS -> 0.5f
                Mood.SLEEPY -> 0.35f
                else -> 0.1f
            }, tween(500), label = "blush"
        ).value,
        tear = animateFloatAsState(if (mood == Mood.LONELY) 1f else 0f, tween(600), label = "tear").value,
        question = animateFloatAsState(if (mood == Mood.CURIOUS && !sleeping) 1f else 0f, tween(400), label = "q").value,
    )
    val sleepAmt by animateFloatAsState(if (sleeping) 1f else 0f, tween(600), label = "sleep")

    val textMeasurer = rememberTextMeasurer()
    val zLayout = remember(textMeasurer) {
        textMeasurer.measure("z", TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White))
    }
    val qLayout = remember(textMeasurer) {
        textMeasurer.measure("?", TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFFE082)))
    }

    Canvas(
        modifier = modifier
            .onSizeChanged { size = it }
            .semantics { contentDescription = "fluffball, feeling ${if (sleeping) "asleep" else mood.key}. tap or swipe to pet." }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = { pos ->
                        finger = pos
                        scope.launch { squish.animateTo(0.16f, spring(stiffness = Spring.StiffnessHigh)) }
                        tryAwaitRelease()
                        finger = null
                        scope.launch { squish.animateTo(0f, spring(dampingRatio = 0.3f, stiffness = 380f)) }
                    },
                    onTap = {
                        tapCb()
                        scope.launch {
                            wobble.animateTo(if (Random.nextBoolean()) 7f else -7f, tween(70))
                            wobble.animateTo(0f, spring(dampingRatio = 0.25f, stiffness = 300f))
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                var travelled = 0f
                val maxLean = 46.dp.toPx()
                detectDragGestures(
                    onDragStart = { pos ->
                        finger = pos
                        travelled = 0f
                        scope.launch { ruffle.animateTo(1f, tween(200)) }
                    },
                    onDragEnd = {
                        finger = null
                        scope.launch { lean.animateTo(Offset.Zero, spring(dampingRatio = 0.3f, stiffness = 260f)) }
                        scope.launch { ruffle.animateTo(0f, tween(900)) }
                    },
                    onDragCancel = {
                        finger = null
                        scope.launch { lean.animateTo(Offset.Zero, spring(dampingRatio = 0.3f, stiffness = 260f)) }
                        scope.launch { ruffle.animateTo(0f, tween(900)) }
                    },
                ) { change, drag ->
                    change.consume()
                    finger = change.position
                    travelled += drag.getDistance()
                    var l = lean.value + drag * 0.2f
                    val len = l.getDistance()
                    if (len > maxLean) l = l * (maxLean / len)
                    scope.launch { lean.snapTo(l) }
                    if (travelled > 520f) {
                        travelled = 0f
                        petCb()
                    }
                }
            }
    ) {
        val r = min(this.size.width, this.size.height) * 0.32f
        if (r <= 0f) return@Canvas
        val breath = sin(breathPhase)
        val scared = if (mood == Mood.SCARED && !sleeping) 0.35f else 0f
        val trembleAmt = maxOf(shiver.value, scared)
        val tremble = sin(time * 63f) * trembleAmt * r * 0.035f
        val tilt = when {
            sleeping -> 4f * sleepAmt
            mood == Mood.CURIOUS -> 7f * sin(time * 0.9f)
            mood == Mood.LONELY -> 3f * sin(time * 0.6f)
            else -> 0f
        }
        val hop = maxOf(0f, sin(breathPhase))
        val happyHop = if (mood == Mood.HAPPY && !sleeping) hop * hop * hop * hop * 0.07f else 0f
        val jump = (bounce.value + happyHop) * r * 0.38f
        val droop = if (mood == Mood.LONELY || sleeping) 0.04f else 0f
        val shrink = if (mood == Mood.SCARED) 0.94f else 1f
        val sq = squish.value
        val sy = (1f - sq - droop + breath * 0.028f) * shrink
        val sx = (1f + sq * 0.75f + droop * 0.6f - breath * 0.01f) * shrink

        val center = Offset(this.size.width / 2f, this.size.height / 2f + r * 0.12f)
        val ground = center.y + r * 1.02f

        // shadow
        val shadowW = r * 1.35f * (1f - bounce.value * 0.25f) * sx
        drawOval(
            color = Color.Black.copy(alpha = 0.35f * (1f - bounce.value * 0.4f)),
            topLeft = Offset(center.x - shadowW / 2f, ground - r * 0.07f),
            size = Size(shadowW, r * 0.16f),
        )

        val pivot = Offset(center.x, ground)
        withTransform({
            translate(tremble, -jump)
            rotate(wobble.value + tilt, pivot)
            scale(sx, sy, pivot)
        }) {
            // feet
            for (side in listOf(-1f, 1f)) {
                drawOval(
                    color = dark,
                    topLeft = Offset(center.x + side * r * 0.36f - r * 0.17f, center.y + r * 0.84f),
                    size = Size(r * 0.34f, r * 0.2f),
                )
            }
            // body under-fill
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(lerp(furColor, Color.White, 0.25f), furColor, lerp(furColor, Color.Black, 0.35f)),
                    center = center + Offset(-r * 0.3f, -r * 0.35f),
                    radius = r * 1.5f,
                ),
                radius = r * 0.97f,
                center = center,
            )
            drawFur(fur, rimColors, tuftColors, center, r, time, ruffle.value + trembleAmt, lean.value)
            drawFace(face, center, r, look.value, blink.value, sleepAmt, ink, dark, time)
        }

        // floating zzz and ?
        if (sleepAmt > 0.01f) {
            for (i in 0 until 3) {
                val t = ((time * 0.32f + i / 3f) % 1f)
                val pos = Offset(center.x + r * (0.55f + t * 0.45f), center.y - r * (0.75f + t * 0.75f) - jump)
                val s = 0.55f + t * 0.8f
                drawGlyph(zLayout, pos, s, sin(t * PI.toFloat()) * sleepAmt * 0.9f)
            }
        }
        if (face.question > 0.01f) {
            val bob = sin(time * 3f) * r * 0.05f
            drawGlyph(qLayout, Offset(center.x + r * 0.95f, center.y - r * 1.05f + bob - jump), 1f, face.question)
        }
    }
}

private fun DrawScope.drawGlyph(layout: TextLayoutResult, pos: Offset, scale: Float, alpha: Float) {
    val w = layout.size.width.toFloat()
    val h = layout.size.height.toFloat()
    scale(scale, scale, pos) {
        drawText(layout, topLeft = Offset(pos.x - w / 2f, pos.y - h / 2f), alpha = alpha.coerceIn(0f, 1f))
    }
}

private fun DrawScope.drawFur(
    fur: Fur,
    rimColors: List<Color>,
    tuftColors: List<Color>,
    c: Offset,
    r: Float,
    time: Float,
    ruffle: Float,
    lean: Offset,
) {
    val sway = 0.012f + ruffle * 0.05f
    for (i in fur.rim.indices) {
        val s = fur.rim[i]
        val a = s.angle + sin(time * 1.6f + s.phase) * sway
        val start = c + Offset(cos(a), sin(a)) * (s.r0 * r)
        val ea = a + s.curl
        val tipWeight = (s.r0 + s.len - 0.55f)
        val end = c + Offset(cos(ea), sin(ea)) * ((s.r0 + s.len) * r) + lean * tipWeight
        drawLine(rimColors[i], start, end, strokeWidth = s.width * r, cap = StrokeCap.Round)
    }
    for (i in fur.tufts.indices) {
        val s = fur.tufts[i]
        val a = s.angle + sin(time * 1.3f + s.phase) * sway * 1.5f
        val start = c + Offset(s.x * r, s.y * r)
        val end = start + Offset(cos(a), sin(a)) * (s.len * r) + lean * (s.r0 * 0.5f)
        drawLine(tuftColors[i], start, end, strokeWidth = s.width * r, cap = StrokeCap.Round)
    }
}

private fun DrawScope.drawFace(
    f: Face,
    c: Offset,
    r: Float,
    look: Offset,
    blink: Float,
    sleep: Float,
    ink: Color,
    dark: Color,
    time: Float,
) {
    val faceShift = look * (r * 0.07f)
    val er = r * 0.2f * f.eyeScale
    val eyeY = c.y - r * 0.06f + faceShift.y
    val outline = Stroke(width = r * 0.025f)

    for (side in listOf(-1f, 1f)) {
        val ec = Offset(c.x + side * r * 0.34f + faceShift.x, eyeY)

        // blush
        if (f.blush > 0.01f) {
            drawOval(
                color = Color(0xFFFF6F91).copy(alpha = 0.42f * f.blush),
                topLeft = Offset(ec.x + side * er * 0.35f - er * 0.55f, ec.y + er * 1.05f),
                size = Size(er * 1.1f, er * 0.5f),
            )
        }

        val open = f.eyeOpen * (1f - blink) * (1f - sleep)
        if (sleep > 0.5f) {
            // closed, peaceful eyes
            drawArc(
                color = ink,
                startAngle = 10f,
                sweepAngle = 160f,
                useCenter = false,
                topLeft = Offset(ec.x - er * 0.8f, ec.y - er * 0.6f),
                size = Size(er * 1.6f, er * 1.0f),
                style = Stroke(width = r * 0.05f, cap = StrokeCap.Round),
            )
        } else if (open < 0.1f) {
            drawLine(ink, Offset(ec.x - er * 0.85f, ec.y), Offset(ec.x + er * 0.85f, ec.y), strokeWidth = r * 0.05f, cap = StrokeCap.Round)
        } else {
            val h = er * 2f * open
            val rect = Rect(Offset(ec.x - er, ec.y - h / 2f + er * (1f - open) * 0.35f), Size(er * 2f, h))
            val path = Path().apply { addOval(rect) }
            drawOval(Color.White, rect.topLeft, rect.size)
            clipPath(path) {
                val pr = er * 0.56f * f.pupil
                val pc = Offset(ec.x, rect.center.y) + look * (er * 0.42f)
                drawCircle(ink, pr, pc)
                drawCircle(Color(0xFF3B2A55), pr * 0.6f, pc + Offset(0f, pr * 0.15f))
                drawCircle(Color.White, pr * 0.38f, pc + Offset(-pr * 0.35f, -pr * 0.4f))
                drawCircle(Color.White.copy(alpha = 0.8f), pr * 0.16f, pc + Offset(pr * 0.38f, pr * 0.3f))
                // eyelid shadow when half-closed
                if (f.eyeOpen < 0.95f) {
                    drawRect(dark.copy(alpha = 0.18f), Offset(rect.left, rect.top), Size(rect.width, rect.height * 0.25f))
                }
            }
            drawOval(Color(0xFF3A2440), rect.topLeft, rect.size, style = outline)
        }

        // brows: +1 angry (inner end low), -1 worried (inner end high)
        if (f.browAlpha > 0.01f) {
            val bc = Offset(ec.x, ec.y - er * 1.3f - r * 0.03f)
            val inner = Offset(bc.x - side * er * 0.75f, bc.y + f.brow * er * 0.35f)
            val outer = Offset(bc.x + side * er * 0.75f, bc.y - f.brow * er * 0.35f)
            drawLine(ink.copy(alpha = f.browAlpha), inner, outer, strokeWidth = r * 0.065f, cap = StrokeCap.Round)
        }

        // tear for lonely
        if (side < 0f && f.tear > 0.01f && sleep < 0.5f) {
            val t = (time * 0.35f) % 1f
            val tp = Offset(ec.x - er * 0.55f, ec.y + er * 0.9f + t * r * 0.35f)
            val drop = Path().apply {
                moveTo(tp.x, tp.y - r * 0.06f)
                quadraticTo(tp.x + r * 0.045f, tp.y, tp.x, tp.y + r * 0.035f)
                quadraticTo(tp.x - r * 0.045f, tp.y, tp.x, tp.y - r * 0.06f)
                close()
            }
            drawPath(drop, Color(0xFF90CAF9).copy(alpha = f.tear * (1f - t) * 0.9f))
        }
    }

    // mouth
    val mc = Offset(c.x + faceShift.x * 0.8f, c.y + r * 0.27f + faceShift.y * 0.6f)
    val mw = r * 0.15f
    val mouthStroke = Stroke(width = r * 0.05f, cap = StrokeCap.Round)
    if (sleep > 0.5f) {
        val o = 0.6f + 0.4f * sin(time * 1.4f)
        drawOval(ink, Offset(mc.x - r * 0.04f * o, mc.y - r * 0.03f * o), Size(r * 0.08f * o, r * 0.07f * o))
        return
    }
    if (f.oMouth > 0.05f) {
        val w = r * 0.11f * f.oMouth
        val h = r * 0.13f * f.oMouth
        drawOval(ink, Offset(mc.x - w / 2f, mc.y - h / 2f), Size(w, h))
        drawOval(Color(0xFFE57373), Offset(mc.x - w * 0.3f, mc.y), Size(w * 0.6f, h * 0.35f))
    }
    val lineAlpha = 1f - f.oMouth
    if (lineAlpha > 0.05f) {
        val path = Path()
        if (f.wavy > 0.5f) {
            val steps = 6
            path.moveTo(mc.x - mw, mc.y)
            for (i in 1..steps) {
                val x = mc.x - mw + (2f * mw) * i / steps
                val y = mc.y + if (i % 2 == 0) 0f else r * 0.035f
                path.lineTo(x, y)
            }
        } else {
            path.moveTo(mc.x - mw, mc.y)
            path.quadraticTo(mc.x, mc.y + f.smile * r * 0.2f, mc.x + mw, mc.y)
        }
        drawPath(path, ink.copy(alpha = lineAlpha), style = mouthStroke)
    }
}
