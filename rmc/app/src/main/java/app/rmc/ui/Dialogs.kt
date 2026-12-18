package app.rmc.ui

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rmc.engine.Template
import app.rmc.root.GeodeFiles
import app.rmc.root.RootEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * browses geode's folders through su. opens eclipse's replay folder first if eclipse is
 * installed, else geode's save folder. "all macros" lists every .gdr2 under the roots.
 */
@Composable
fun RootBrowser(extraRoots: List<String>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var dir by remember { mutableStateOf<String?>(null) }
    var entries by remember { mutableStateOf<List<RootEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var note by remember { mutableStateOf("") }

    fun open(path: String) {
        loading = true
        scope.launch {
            entries = withContext(Dispatchers.IO) { GeodeFiles.list(path) }
            dir = path
            loading = false
        }
    }

    LaunchedEffect(Unit) {
        val start = withContext(Dispatchers.IO) {
            GeodeFiles.findEclipseReplays(extraRoots)?.also { note = "eclipse replays" }
                ?: GeodeFiles.findGeodeSave(extraRoots)?.also { note = "geode data (eclipse not found)" }
        }
        if (start == null) {
            note = "no geode folder found, showing every macro"
            entries = withContext(Dispatchers.IO) {
                GeodeFiles.findAllMacros(extraRoots).map { RootEntry(it, it.substringAfterLast('/'), false) }
            }
            loading = false
        } else open(start)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("pick a .gdr2") },
        text = {
            Column {
                if (note.isNotEmpty()) Text(note, color = MaterialTheme.colorScheme.secondary, fontSize = 12.sp)
                dir?.let { Text(it, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (loading) CircularProgressIndicator(Modifier.padding(16.dp))
                else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    dir?.let { d ->
                        if (d.count { it == '/' } > 1) item {
                            Text("..", Modifier.fillMaxWidth().clickable { open(d.trimEnd('/').substringBeforeLast('/')) }.padding(10.dp))
                        }
                    }
                    items(entries) { e ->
                        Text(
                            if (e.isDir) "${e.name}/" else e.name,
                            Modifier.fillMaxWidth().clickable { if (e.isDir) open(e.path) else onPick(e.path) }.padding(10.dp),
                            color = if (e.isDir) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
                        )
                        HorizontalDivider()
                    }
                    if (entries.isEmpty()) item { Text("nothing here", Modifier.padding(10.dp)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("close") } },
        dismissButton = {
            TextButton(onClick = {
                loading = true
                scope.launch {
                    entries = withContext(Dispatchers.IO) {
                        GeodeFiles.findAllMacros(extraRoots).map { RootEntry(it, it.substringAfterLast('/'), false) }
                    }
                    dir = null
                    note = "every .gdr2 found, newest first"
                    loading = false
                }
            }) { Text("all macros") }
        },
    )
}

/**
 * pick a screenshot of the game, drag a box over the thing to look for; the patch and its spot are
 * saved as a template. take the screenshot in the same orientation you play in.
 */
@Composable
fun TemplateCropDialog(title: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val ctx = LocalContext.current
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    var box by remember { mutableStateOf<Pair<Offset, Offset>?>(null) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) { onDismiss(); return@rememberLauncherForActivityResult }
        bmp = runCatching {
            val b = if (Build.VERSION.SDK_INT >= 28) {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, _, _ ->
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } else @Suppress("DEPRECATION") MediaStore.Images.Media.getBitmap(ctx.contentResolver, uri)
            b.copy(Bitmap.Config.ARGB_8888, false)
        }.getOrNull()
        if (bmp == null) onDismiss()
    }
    LaunchedEffect(Unit) { pick.launch("image/*") }

    val b = bmp ?: return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text("drag a box around it", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(b.width.toFloat() / b.height)
                        .onSizeChanged { viewSize = it }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { o -> box = o to o },
                                onDrag = { c, _ -> box = box?.let { it.first to c.position } },
                            )
                        },
                ) {
                    Image(b.asImageBitmap(), null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                    Canvas(Modifier.matchParentSize()) {
                        box?.let { (a, c) ->
                            val tl = Offset(minOf(a.x, c.x), minOf(a.y, c.y))
                            drawRect(
                                color = androidx.compose.ui.graphics.Color(0xFF22D3EE),
                                topLeft = tl,
                                size = Size(kotlin.math.abs(a.x - c.x), kotlin.math.abs(a.y - c.y)),
                                style = Stroke(3f),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = box != null && viewSize.width > 0,
                onClick = {
                    val (a, c) = box!!
                    val k = b.width.toFloat() / viewSize.width
                    val x = (minOf(a.x, c.x) * k).toInt().coerceIn(0, b.width - 4)
                    val y = (minOf(a.y, c.y) * k).toInt().coerceIn(0, b.height - 4)
                    val w = (kotlin.math.abs(a.x - c.x) * k).toInt().coerceIn(4, b.width - x)
                    val h = (kotlin.math.abs(a.y - c.y) * k).toInt().coerceIn(4, b.height - y)
                    val tpl = Template.fromLum({ px, py ->
                        val p = b.getPixel(px, py)
                        (((p shr 16) and 0xff) * 77 + ((p shr 8) and 0xff) * 150 + (p and 0xff) * 29) shr 8
                    }, x, y, w, h, b.width, b.height)
                    onDone(Template.serialize(tpl))
                },
            ) { Text("save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("cancel") } },
    )
}
