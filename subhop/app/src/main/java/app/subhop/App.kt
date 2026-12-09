package app.subhop

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

@Composable
fun App(vm: MainViewModel = viewModel()) {
    val creators by vm.creators.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::import) }
    val pick = { picker.launch(arrayOf("*/*")) }

    var adding by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Creator?>(null) }
    var editing by remember { mutableStateOf<Creator?>(null) }

    LaunchedEffect(message) {
        message?.let { snack.showSnackbar(it); vm.message.value = null }
    }

    fun follow(c: Creator) {
        val h = c.tiktok ?: return
        ctx.open(tiktokProfile(h))
        vm.setFollowed(c, true)
        scope.launch {
            snack.currentSnackbarData?.dismiss()
            val r = snack.showSnackbar("marked @$h as followed", "undo", duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) vm.setFollowed(c, false)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar(
                title = { Logo() },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                actions = {
                    if (creators.isNotEmpty()) {
                        IconButton({ adding = true }) { Icon(Icons.Rounded.PersonAdd, "add a channel") }
                        var menu by remember { mutableStateOf(false) }
                        IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "more") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("import another file") }, { menu = false; pick() }, leadingIcon = { Icon(Icons.Rounded.FileOpen, null) })
                            DropdownMenuItem({ Text("check everyone again") }, { menu = false; vm.findAll(again = true) }, leadingIcon = { Icon(Icons.Rounded.Refresh, null) })
                            DropdownMenuItem({ Text("start over") }, { menu = false; clearing = true }, leadingIcon = { Icon(Icons.Rounded.DeleteSweep, null) })
                        }
                    }
                },
            )
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (creators.isEmpty()) Welcome(onTakeout = { ctx.open(TAKEOUT_URL) }, onPick = pick, onManual = { adding = true })
            else CreatorList(
                creators = creators,
                filter = filter,
                progress = progress,
                onFilter = { vm.filter.value = it },
                onFind = { vm.findAll() },
                onStop = vm::stop,
                onNext = { vm.next()?.let(::follow) },
                onFollow = ::follow,
                onSearch = { ctx.open(tiktokSearch(it.title)) },
                onOpen = { selected = it },
            )
        }
    }

    if (adding) AddDialog(onDismiss = { adding = false }, onAdd = vm::addManual)
    if (clearing) AlertDialog(
        onDismissRequest = { clearing = false },
        title = { Text("start over?") },
        text = { Text("this removes your whole list from subhop. nothing changes on youtube or tiktok.") },
        confirmButton = { TextButton({ clearing = false; vm.clearAll() }) { Text("clear it") } },
        dismissButton = { TextButton({ clearing = false }) { Text("keep") } },
    )
    selected?.let { s ->
        val c = creators.firstOrNull { it.id == s.id } ?: s
        CreatorSheet(
            c = c,
            onDismiss = { selected = null },
            onFollow = { selected = null; follow(c) },
            onToggleFollowed = { vm.setFollowed(c, !c.followed) },
            onYoutube = { ctx.open(c.ytUrl) },
            onSearch = { ctx.open(tiktokSearch(c.title)) },
            onEdit = { selected = null; editing = c },
            onRecheck = { selected = null; vm.recheck(c) },
            onRemove = {
                selected = null
                val index = creators.indexOfFirst { it.id == c.id }
                vm.remove(c)
                scope.launch {
                    if (snack.showSnackbar("removed ${c.title}", "undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) vm.restore(c, index)
                }
            },
        )
    }
    editing?.let { c -> HandleDialog(c, onDismiss = { editing = null }, onSave = { vm.setHandle(c, it); editing = null }) }
}

@Composable
private fun Logo() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("sub", fontWeight = FontWeight.Black, fontSize = 24.sp, color = MaterialTheme.colorScheme.onBackground)
        Text("hop", fontWeight = FontWeight.Black, fontSize = 24.sp, color = Pink)
    }
}

@Composable
private fun Welcome(onTakeout: () -> Unit, onPick: () -> Unit, onManual: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("take your subs with you", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "moving from shorts to tiktok? subhop finds the creators you watch on youtube over on tiktok, so you can follow them all in a couple of minutes.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Step(
            1, "get your subscriptions",
            "open google takeout, keep only youtube, tap \"all youtube data included\" and pick just subscriptions. google emails you a zip in a few minutes.",
        ) { OutlinedButton(onTakeout) { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("open google takeout") } }
        Step(2, "pick the file", "choose the zip from the email, or subscriptions.csv if you already unpacked it. it stays on your phone.") {
            Button(onPick) { Icon(Icons.Rounded.FileOpen, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("pick the file") }
        }
        Step(3, "follow them", "subhop checks each channel's links for a tiktok. tap follow and it opens them in tiktok, you just hit follow there.") {}
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        TextButton(onManual) { Icon(Icons.Rounded.PersonAdd, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("or add channels one by one") }
    }
}

@Composable
private fun Step(n: Int, title: String, body: String, action: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), shape = RoundedCornerShape(20.dp)) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Pink, Cyan))),
                contentAlignment = Alignment.Center,
            ) { Text("$n", fontWeight = FontWeight.Bold, color = Color.White) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                action()
            }
        }
    }
}

private fun Creator.isIn(f: Filter) = when (f) {
    Filter.ALL -> true
    Filter.FOUND -> hasTiktok && match != Match.GUESS && !followed
    Filter.MAYBE -> match == Match.GUESS && !followed
    Filter.MISSING -> !hasTiktok && !followed
    Filter.FOLLOWED -> followed
}

@Composable
private fun CreatorList(
    creators: List<Creator>,
    filter: Filter,
    progress: Progress?,
    onFilter: (Filter) -> Unit,
    onFind: () -> Unit,
    onStop: () -> Unit,
    onNext: () -> Unit,
    onFollow: (Creator) -> Unit,
    onSearch: (Creator) -> Unit,
    onOpen: (Creator) -> Unit,
) {
    val shown = remember(creators, filter) { creators.filter { it.isIn(filter) } }
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Summary(creators, progress, onFind, onStop, onNext) }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                items(Filter.entries) { f ->
                    val n = creators.count { it.isIn(f) }
                    FilterChip(
                        selected = f == filter,
                        onClick = { onFilter(f) },
                        label = { Text("${f.label} $n") },
                    )
                }
            }
        }
        if (shown.isEmpty()) item {
            Text(
                when (filter) {
                    Filter.FOLLOWED -> "nobody yet. tap follow on someone and they show up here"
                    Filter.MISSING -> "nobody missing, nice"
                    else -> "nothing here right now"
                },
                Modifier.fillMaxWidth().padding(32.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(shown, key = { it.id }) { c -> CreatorRow(c, onFollow, onSearch, onOpen) }
    }
}

private val Filter.label get() = when (this) {
    Filter.ALL -> "all"
    Filter.FOUND -> "found"
    Filter.MAYBE -> "maybe"
    Filter.MISSING -> "not found"
    Filter.FOLLOWED -> "followed"
}

@Composable
private fun Summary(creators: List<Creator>, progress: Progress?, onFind: () -> Unit, onStop: () -> Unit, onNext: () -> Unit) {
    val total = creators.size
    val followed = creators.count { it.followed }
    val ready = creators.count { it.hasTiktok && !it.followed }
    val unchecked = creators.count { it.match == Match.UNCHECKED || it.match == Match.ERROR }
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("$followed", fontSize = 44.sp, fontWeight = FontWeight.Black, color = Pink)
                Text(" / $total moved", Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LinearProgressIndicator(
                progress = { if (total == 0) 0f else followed / total.toFloat() },
                Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                color = Pink, trackColor = MaterialTheme.colorScheme.surfaceVariant, drawStopIndicator = {},
            )
            if (progress != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Cyan)
                    Text("looking for tiktoks ${progress.done} / ${progress.total}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onStop) { Text("stop") }
                }
            } else if (unchecked > 0) {
                OutlinedButton(onFind, Modifier.fillMaxWidth()) { Icon(Icons.Rounded.TravelExplore, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("find $unchecked on tiktok") }
            }
            if (ready > 0) {
                Button(onNext, Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) {
                    Icon(Icons.Rounded.FastForward, null)
                    Spacer(Modifier.width(8.dp))
                    Text("follow next ($ready left)", fontWeight = FontWeight.SemiBold)
                }
            } else if (progress == null && unchecked == 0 && followed == total && total > 0) {
                Text("everyone's moved, you're done", color = Cyan, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun CreatorRow(c: Creator, onFollow: (Creator) -> Unit, onSearch: (Creator) -> Unit, onOpen: (Creator) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable { onOpen(c) }.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Avatar(c, 46)
        Column(Modifier.weight(1f)) {
            Text(c.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(c.statusLine(), style = MaterialTheme.typography.bodySmall, color = c.statusColor(), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        when {
            c.followed -> Icon(Icons.Rounded.CheckCircle, "followed", tint = Cyan)
            c.hasTiktok -> FilledTonalButton({ onFollow(c) }, contentPadding = PaddingValues(horizontal = 16.dp)) { Text("follow") }
            c.match == Match.NONE -> OutlinedButton({ onSearch(c) }, contentPadding = PaddingValues(horizontal = 14.dp)) { Text("search") }
            else -> {}
        }
    }
}

@Composable
private fun Avatar(c: Creator, size: Int) {
    val url = c.ttAvatar ?: c.ytAvatar
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Pink.copy(alpha = .6f), Cyan.copy(alpha = .6f)))),
        contentAlignment = Alignment.Center,
    ) {
        Text(c.title.firstOrNull()?.uppercase() ?: "?", fontWeight = FontWeight.Bold, color = Color.White)
        if (url != null) AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

private fun Creator.statusLine(): String = when (match) {
    Match.UNCHECKED -> "not checked yet"
    Match.LINKED -> "@$tiktok" + followers() + " · from their channel"
    Match.GUESS -> "maybe @$tiktok" + followers() + if (ttName != null && Links.norm(ttName) == Links.norm(title)) " · same name" else " · check it's them"
    Match.MANUAL -> "@$tiktok · you added this"
    Match.NONE -> "no tiktok found"
    Match.ERROR -> "couldn't check, try again"
}

private fun Creator.followers(): String = ttFollowers?.let { " · ${compact(it)}" } ?: ""

fun compact(n: Long): String = when {
    n >= 1_000_000 -> "%.1fm".format(n / 1_000_000.0).replace(".0m", "m")
    n >= 1_000 -> "%.1fk".format(n / 1_000.0).replace(".0k", "k")
    else -> "$n"
}

@Composable
private fun Creator.statusColor() = when {
    followed -> MaterialTheme.colorScheme.onSurfaceVariant
    match == Match.LINKED || match == Match.MANUAL -> Cyan
    match == Match.GUESS -> Color(0xFFFFC66B)
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun CreatorSheet(
    c: Creator,
    onDismiss: () -> Unit,
    onFollow: () -> Unit,
    onToggleFollowed: () -> Unit,
    onYoutube: () -> Unit,
    onSearch: () -> Unit,
    onEdit: () -> Unit,
    onRecheck: () -> Unit,
    onRemove: () -> Unit,
) {
    ModalBottomSheet(onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Avatar(c, 56)
                Column {
                    Text(c.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(c.statusLine(), color = c.statusColor(), style = MaterialTheme.typography.bodyMedium)
                    c.ttName?.takeIf { it != c.title }?.let { Text("on tiktok: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            Spacer(Modifier.height(12.dp))
            if (c.hasTiktok && !c.followed) Button(onFollow, Modifier.fillMaxWidth()) { Text("follow @${c.tiktok} on tiktok") }
            SheetItem(Icons.Rounded.Search, "search tiktok for \"${c.title}\"", onSearch)
            SheetItem(Icons.Rounded.Edit, if (c.tiktok == null) "type their tiktok" else "wrong person? change it", onEdit)
            SheetItem(if (c.followed) Icons.Rounded.RemoveDone else Icons.Rounded.Done, if (c.followed) "mark as not followed" else "mark as followed", onToggleFollowed)
            SheetItem(Icons.Rounded.SmartDisplay, "open their youtube", onYoutube)
            if (c.match != Match.MANUAL) SheetItem(Icons.Rounded.Refresh, "check again", onRecheck)
            SheetItem(Icons.Rounded.DeleteOutline, "remove from list", onRemove)
        }
    }
}

@Composable
private fun SheetItem(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 14.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text)
    }
}

@Composable
private fun AddDialog(onDismiss: () -> Unit, onAdd: (String) -> Boolean) {
    var text by remember { mutableStateOf("") }
    var bad by remember { mutableStateOf(false) }
    val submit = { if (onAdd(text)) { text = ""; bad = false; onDismiss() } else bad = true }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("add a channel") },
        text = {
            OutlinedTextField(
                text, { text = it; bad = false },
                label = { Text("youtube link or @handle") },
                isError = bad,
                supportingText = { if (bad) Text("that doesn't look like a channel") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { submit() }),
            )
        },
        confirmButton = { TextButton(submit, enabled = text.isNotBlank()) { Text("add") } },
        dismissButton = { TextButton(onDismiss) { Text("cancel") } },
    )
}

@Composable
private fun HandleDialog(c: Creator, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(c.tiktok.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${c.title} on tiktok") },
        text = {
            OutlinedTextField(
                text, { text = it },
                label = { Text("tiktok handle or link") },
                prefix = { Text("@") },
                supportingText = { Text("leave it empty if they're not on tiktok") },
                singleLine = true,
            )
        },
        confirmButton = { TextButton({ onSave(text) }) { Text("save") } },
        dismissButton = { TextButton(onDismiss) { Text("cancel") } },
    )
}
