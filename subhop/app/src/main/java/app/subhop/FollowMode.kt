package app.subhop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PictureInPicture
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlin.math.abs
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * one creator at a time. swipe right or tap follow to open them in tiktok, swipe left to skip.
 * the card under your finger tilts the way you're going.
 */
@Composable
fun FollowMode(
    creators: List<Creator>,
    onClose: () -> Unit,
    onFollow: (Creator) -> Unit,
    onSkip: (Creator) -> Unit,
    onNotThem: (Creator) -> Unit,
    onUndo: (() -> Unit)?,
    overlayOn: Boolean = true,
    onOverlay: () -> Unit = {},
) {
    val queue = remember(creators) { MainViewModel.queue(creators) }
    val current = queue.firstOrNull()
    val moved = creators.count { it.followed }
    val goal = creators.count { it.followed || it.todo }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClose) { Icon(Icons.Rounded.Close, "close") }
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Row {
                    Text(if (current == null) "all done" else "${queue.size} to go", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.weight(1f))
                    Text("$moved moved", color = Pink, fontWeight = FontWeight.Bold)
                }
                LinearProgressIndicator(
                    progress = { if (goal == 0) 1f else moved / goal.toFloat() },
                    Modifier.fillMaxWidth().padding(top = 6.dp).height(6.dp).clip(CircleShape),
                    color = Pink, trackColor = MaterialTheme.colorScheme.surfaceVariant, drawStopIndicator = {},
                )
            }
            IconButton({ onUndo?.invoke() }, enabled = onUndo != null) { Icon(Icons.AutoMirrored.Rounded.Undo, "undo") }
        }

        if (!overlayOn && current != null) {
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer).padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.PictureInPicture, null, Modifier.size(18.dp), tint = Cyan)
                Text(
                    "float a next button over tiktok, no coming back here each time",
                    Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onOverlay) { Text("turn on") }
            }
        }

        AnimatedContent(
            targetState = current,
            contentKey = { it?.id },
            transitionSpec = { (fadeIn() + scaleIn(initialScale = .92f)) togetherWith fadeOut() },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            label = "card",
        ) { c ->
            if (c == null) Done(moved, onClose)
            else SwipeCard(c, onFollow, onSkip, onNotThem)
        }
    }
}

@Composable
private fun SwipeCard(c: Creator, onFollow: (Creator) -> Unit, onSkip: (Creator) -> Unit, onNotThem: (Creator) -> Unit) {
    val scope = rememberCoroutineScope()
    val offset = remember(c.id) { Animatable(0f) }
    val widthPx = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val threshold = widthPx * .28f
    val haptics = LocalHapticFeedback.current
    var armed by remember(c.id) { mutableStateOf(false) }
    LaunchedEffect(c.id) {
        snapshotFlow { abs(offset.value) > threshold }.collect { past ->
            if (past && !armed) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            armed = past
        }
    }

    fun fling(right: Boolean) = scope.launch {
        offset.animateTo(if (right) widthPx * 1.4f else -widthPx * 1.4f)
        if (right) onFollow(c) else onSkip(c)
    }

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(vertical = 20.dp)
                .graphicsLayer { translationX = offset.value; rotationZ = offset.value / 45f }
                .pointerInput(c.id) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            when {
                                offset.value > threshold -> fling(true)
                                offset.value < -threshold -> fling(false)
                                else -> scope.launch { offset.animateTo(0f) }
                            }
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f) } },
                    ) { change, dx ->
                        change.consume()
                        scope.launch { offset.snapTo(offset.value + dx) }
                    }
                },
        ) {
            CreatorCard(c)
            val lean = (offset.value / threshold).coerceIn(-1f, 1f)
            Stamp("follow", Cyan, Modifier.align(Alignment.TopStart).padding(24.dp).alpha(lean.coerceAtLeast(0f)).graphicsLayer { rotationZ = -12f })
            Stamp("skip", Pink, Modifier.align(Alignment.TopEnd).padding(24.dp).alpha((-lean).coerceAtLeast(0f)).graphicsLayer { rotationZ = 12f })
        }

        Row(
            Modifier.fillMaxWidth().padding(bottom = 24.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundAction(Icons.Rounded.Close, "skip", MaterialTheme.colorScheme.surfaceContainerHighest, Pink, 60) { fling(false) }
            RoundAction(Icons.Rounded.Favorite, "follow", Pink, Color.White, 78) { fling(true) }
            RoundAction(Icons.Rounded.Edit, "not them", MaterialTheme.colorScheme.surfaceContainerHighest, Amber, 60) { onNotThem(c) }
        }
    }
}

@Composable
private fun CreatorCard(c: Creator) {
    val shape = RoundedCornerShape(32.dp)
    Box(
        Modifier.fillMaxSize().clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .background(Brush.radialGradient(listOf(Pink.copy(alpha = .30f), Color.Transparent), center = Offset(0f, 0f), radius = 900f))
            .background(Brush.radialGradient(listOf(Cyan.copy(alpha = .20f), Color.Transparent), center = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY), radius = 1100f))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
    ) {
        Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // youtube -> tiktok, the whole point of the app in one row
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("youtube", Pink)
                HopMark(Modifier.size(width = 44.dp, height = 28.dp))
                Pill("tiktok", Cyan)
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(156.dp).clip(CircleShape).background(Brush.sweepGradient(listOf(Pink, Cyan, Pink))).padding(5.dp)) {
                Box(Modifier.fillMaxSize().clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(3.dp)) {
                    Avatar(c, 140.dp)
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(
                c.title, fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text("@${c.tiktok}", color = Cyan, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            c.ttName?.takeIf { it != c.title }?.let {
                Text("called \"$it\" on tiktok", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                c.badge()?.let { (t, col) -> Pill(t, col) }
                c.ttFollowers?.let { Pill("${compact(it)} followers", MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (c.match == Match.GUESS && !c.sameName) {
                Spacer(Modifier.height(14.dp))
                Text(
                    "they don't link a tiktok on youtube, this one just has the same handle. take a look before you follow",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                "swipe right to follow  ·  left to skip",
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .7f), style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun Stamp(text: String, color: Color, modifier: Modifier) {
    Text(
        text.uppercase(),
        modifier.border(3.dp, color, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 4.dp),
        color = color, fontWeight = FontWeight.Black, fontSize = 24.sp,
    )
}

@Composable
private fun RoundAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    bg: Color,
    fg: Color,
    size: Int,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledIconButton(onClick, Modifier.size(size.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = bg, contentColor = fg)) {
            Icon(icon, label, Modifier.size((size * .42f).dp))
        }
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
fun Done(moved: Int, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        HopMark(Modifier.size(width = 180.dp, height = 126.dp))
        Spacer(Modifier.height(20.dp))
        Text(
            "$moved", fontSize = 72.sp, lineHeight = 72.sp, fontWeight = FontWeight.Black,
            style = MaterialTheme.typography.displayLarge.copy(brush = Brush.linearGradient(listOf(Pink, Cyan))),
        )
        Text(if (moved == 1) "creator moved to tiktok" else "creators moved to tiktok", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        Text("that's everyone", fontSize = 26.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(28.dp))
        Button(onBack, Modifier.height(52.dp), shape = RoundedCornerShape(16.dp)) { Text("back to the list", fontWeight = FontWeight.Bold) }
    }
}
