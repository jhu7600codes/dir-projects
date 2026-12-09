package app.subhop

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage

/** the logo, alive: a dot hopping from youtube's side to tiktok's side */
@Composable
fun HopMark(modifier: Modifier = Modifier, animate: Boolean = true) {
    val t = if (animate) {
        val inf = rememberInfiniteTransition(label = "hop")
        val v by inf.animateFloat(
            0f, 1f,
            infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Restart),
            label = "t",
        )
        v
    } else 0.5f
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val p0 = Offset(w * .18f, h * .74f)
        val p1 = Offset(w * .5f, h * .02f)
        val p2 = Offset(w * .82f, h * .74f)
        val arc = Path().apply { moveTo(p0.x, p0.y); quadraticTo(p1.x, p1.y, p2.x, p2.y) }
        val sw = w * .055f
        drawPath(arc, Brush.linearGradient(listOf(Pink.copy(alpha = .45f), Cyan.copy(alpha = .45f)), p0, p2), style = Stroke(sw, cap = StrokeCap.Round))
        drawCircle(Pink, w * .075f, p0)
        drawCircle(Cyan, w * .075f, p2)
        val u = 1 - t
        val p = Offset(u * u * p0.x + 2 * u * t * p1.x + t * t * p2.x, u * u * p0.y + 2 * u * t * p1.y + t * t * p2.y)
        drawCircle(Color.White, w * .06f, p)
    }
}

@Composable
fun Avatar(c: Creator, size: Dp) {
    val url = c.ttAvatar ?: c.ytAvatar
    Box(
        Modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(Pink.copy(alpha = .7f), Cyan.copy(alpha = .7f)))),
        contentAlignment = Alignment.Center,
    ) {
        Text(c.title.firstOrNull()?.uppercase() ?: "?", fontWeight = FontWeight.Bold, color = Color.White, fontSize = (size.value * .4f).sp)
        if (url != null) AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = .16f)).padding(horizontal = 8.dp, vertical = 2.dp),
        color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
    )
}

val Amber = Color(0xFFFFC66B)

/** short label and color for where a creator's tiktok came from */
@Composable
fun Creator.badge(): Pair<String, Color>? = when {
    skipped -> "skipped" to MaterialTheme.colorScheme.onSurfaceVariant
    followed -> "followed" to Cyan
    match == Match.LINKED -> "linked" to Cyan
    match == Match.MANUAL -> "added by you" to Cyan
    match == Match.GUESS && sameName -> "same name" to Amber
    match == Match.GUESS -> "check it's them" to Amber
    match == Match.ERROR -> "couldn't check" to Pink
    else -> null
}

fun Creator.subtitle(): String = when {
    tiktok != null && hasTiktok -> "@$tiktok" + (ttFollowers?.let { " · ${compact(it)} followers" } ?: "")
    match == Match.UNCHECKED -> "not checked yet"
    match == Match.ERROR -> "youtube or tiktok didn't answer"
    else -> "no tiktok found"
}

/** the second line of a list row: where they are on tiktok, short */
fun Creator.rowLine(): String = when {
    tiktok != null && hasTiktok -> "@$tiktok" + (ttFollowers?.let { " · ${compact(it)}" } ?: "")
    match == Match.UNCHECKED -> "not checked yet"
    match == Match.ERROR -> "try again later"
    else -> "not on tiktok as far as we can tell"
}

fun compact(n: Long): String = when {
    n >= 1_000_000 -> "%.1fm".format(java.util.Locale.US, n / 1_000_000.0).replace(".0m", "m")
    n >= 1_000 -> "%.1fk".format(java.util.Locale.US, n / 1_000.0).replace(".0k", "k")
    else -> "$n"
}

