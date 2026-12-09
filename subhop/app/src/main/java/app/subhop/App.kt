package app.subhop

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch

@Composable
fun App(vm: MainViewModel = viewModel()) {
    val creators by vm.creators.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::import) }
    val pick = { picker.launch(arrayOf("*/*")) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri -> uri?.let(vm::exportCsv) }

    var followMode by rememberSaveable { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    var overlayOn by remember { mutableStateOf(Overlay.on(ctx)) }
    var overlayAsk by remember { mutableStateOf(false) }
    // the permission is granted in android settings, so look again whenever we come back
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (Overlay.wanted(ctx) && Overlay.allowed(ctx)) overlayOn = true
        if (!Overlay.allowed(ctx)) overlayOn = false
    }
    fun toggleOverlay() {
        if (overlayOn) { Overlay.setWanted(ctx, false); overlayOn = false }
        else if (Overlay.allowed(ctx)) { Overlay.setWanted(ctx, true); overlayOn = true }
        else overlayAsk = true
    }
    var selected by remember { mutableStateOf<Creator?>(null) }
    var editing by remember { mutableStateOf<Creator?>(null) }
    // the creator as it was before the last follow or skip in follow mode
    var lastBefore by remember { mutableStateOf<Creator?>(null) }

    LaunchedEffect(message) {
        message?.let { snack.showSnackbar(it); vm.message.value = null }
    }
    if (creators.isEmpty() && followMode) followMode = false
    BackHandler(followMode) { followMode = false }

    fun undoable(text: String, before: Creator) = scope.launch {
        snack.currentSnackbarData?.dismiss()
        if (snack.showSnackbar(text, "undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) vm.put(before)
    }

    fun follow(c: Creator, quiet: Boolean = false) {
        val h = c.tiktok ?: return
        ctx.openTiktok(tiktokProfile(h))
        vm.setFollowed(c, true)
        Overlay.show(ctx, c)
        if (!quiet) undoable("marked @$h as followed", c)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            if (!followMode) TopAppBar(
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
                            DropdownMenuItem({ Text("share my tiktok list") }, {
                                menu = false
                                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, vm.shareText())
                                ctx.startActivity(Intent.createChooser(send, "share your list"))
                            }, leadingIcon = { Icon(Icons.Rounded.Share, null) })
                            DropdownMenuItem(
                                { Text("floating bar over tiktok") }, { menu = false; toggleOverlay() },
                                leadingIcon = { Icon(Icons.Rounded.PictureInPicture, null) },
                                trailingIcon = { Switch(overlayOn, null, Modifier.scale(.8f)) },
                            )
                            DropdownMenuItem({ Text("open follows in…") }, { menu = false; choosing = true }, leadingIcon = { Icon(Icons.Rounded.PhoneAndroid, null) })
                            DropdownMenuItem({ Text("save as csv") }, { menu = false; exporter.launch("subhop.csv") }, leadingIcon = { Icon(Icons.Rounded.Download, null) })
                            HorizontalDivider()
                            DropdownMenuItem({ Text("start over") }, { menu = false; clearing = true }, leadingIcon = { Icon(Icons.Rounded.DeleteSweep, null) })
                        }
                    }
                },
            )
        },
    ) { pad ->
        AnimatedContent(
            targetState = when { creators.isEmpty() -> 0; followMode -> 2; else -> 1 },
            transitionSpec = { (fadeIn() + slideInVertically { it / 12 }) togetherWith fadeOut() },
            modifier = Modifier.padding(pad).fillMaxSize(),
            label = "screen",
        ) { screen ->
            when (screen) {
                0 -> Welcome(onTakeout = { ctx.open(TAKEOUT_URL) }, onPick = pick, onManual = { adding = true })
                2 -> FollowMode(
                    creators = creators,
                    onClose = { followMode = false; lastBefore = null },
                    onFollow = { lastBefore = it; follow(it, quiet = true) },
                    onSkip = { lastBefore = it; vm.setSkipped(it, true) },
                    onNotThem = { editing = it },
                    onUndo = lastBefore?.let { b -> { vm.put(b); lastBefore = null } },
                    overlayOn = overlayOn,
                    onOverlay = ::toggleOverlay,
                )
                else -> ListScreen(
                    creators = creators,
                    filter = filter,
                    sort = sort,
                    query = query,
                    progress = progress,
                    onFilter = { vm.filter.value = it },
                    onSort = { vm.sort.value = it },
                    onQuery = { vm.query.value = it },
                    onFind = { vm.findAll() },
                    onStop = vm::stop,
                    onStartFollow = { lastBefore = null; followMode = true },
                    onFollow = { follow(it) },
                    onSearch = { ctx.openTiktok(tiktokSearch(it.title)) },
                    onOpen = { selected = it },
                )
            }
        }
    }

    if (overlayAsk) AlertDialog(
        onDismissRequest = { overlayAsk = false },
        icon = { Icon(Icons.Rounded.PictureInPicture, null) },
        title = { Text("floating bar over tiktok") },
        text = {
            Text(
                "while you're in tiktok, a little bar floats on top with \"‹ subhop\" to come back and \"next ›\" to jump to the next creator. " +
                    "android needs you to allow \"display over other apps\" for subhop. find subhop on the next screen and turn it on.",
            )
        },
        confirmButton = {
            TextButton({
                overlayAsk = false
                Overlay.setWanted(ctx, true)
                ctx.startActivity(Overlay.permissionIntent(ctx))
            }) { Text("allow it") }
        },
        dismissButton = { TextButton({ overlayAsk = false }) { Text("not now") } },
    )
    if (choosing) OpenWithDialog(onDismiss = { choosing = false })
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
            onToggleSkipped = { vm.setSkipped(c, !c.skipped) },
            onYoutube = { ctx.open(c.ytUrl) },
            onTiktok = { c.tiktok?.let { ctx.openTiktok(tiktokProfile(it)) } },
            onSearch = { ctx.openTiktok(tiktokSearch(c.title)) },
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
        HopMark(Modifier.size(width = 34.dp, height = 24.dp), animate = false)
        Spacer(Modifier.width(8.dp))
        Text("sub", fontWeight = FontWeight.Black, fontSize = 24.sp, color = MaterialTheme.colorScheme.onBackground)
        Text("hop", fontWeight = FontWeight.Black, fontSize = 24.sp, color = Pink)
    }
}

@Composable
private fun CreatorSheet(
    c: Creator,
    onDismiss: () -> Unit,
    onFollow: () -> Unit,
    onToggleFollowed: () -> Unit,
    onToggleSkipped: () -> Unit,
    onYoutube: () -> Unit,
    onTiktok: () -> Unit,
    onSearch: () -> Unit,
    onEdit: () -> Unit,
    onRecheck: () -> Unit,
    onRemove: () -> Unit,
) {
    ModalBottomSheet(onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Avatar(c, 64.dp)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(c.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(c.subtitle(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    c.badge()?.let { (t, col) -> Pill(t, col) }
                    c.ttName?.takeIf { it != c.title }?.let { Text("on tiktok: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            Spacer(Modifier.height(14.dp))
            if (c.hasTiktok && !c.followed) Button(onFollow, Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(16.dp)) { Text("follow @${c.tiktok} on tiktok", fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(6.dp))
            if (c.hasTiktok) SheetItem(Icons.Rounded.MusicNote, "open their tiktok", onTiktok)
            SheetItem(Icons.Rounded.SmartDisplay, "open their youtube", onYoutube)
            SheetItem(Icons.Rounded.Search, "search tiktok for \"${c.title}\"", onSearch)
            SheetItem(Icons.Rounded.Edit, if (c.tiktok == null) "type their tiktok" else "wrong person? change it", onEdit)
            SheetItem(if (c.followed) Icons.Rounded.RemoveDone else Icons.Rounded.Done, if (c.followed) "mark as not followed" else "mark as followed", onToggleFollowed)
            SheetItem(if (c.skipped) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff, if (c.skipped) "don't skip them" else "skip them", onToggleSkipped)
            if (c.match != Match.MANUAL) SheetItem(Icons.Rounded.Refresh, "check again", onRecheck)
            SheetItem(Icons.Rounded.DeleteOutline, "remove from list", onRemove)
        }
    }
}

@Composable
private fun SheetItem(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 13.dp, horizontal = 4.dp),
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
                keyboardActions = KeyboardActions(onDone = { submit() }),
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

@Composable
private fun OpenWithDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val apps = remember { TikTok.installed(ctx) }
    var pick by remember { mutableStateOf(TikTok.choice(ctx)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("open follows in") },
        text = {
            Column {
                if (apps.isEmpty()) Text(
                    "no tiktok app found on this phone, so links open in the browser. install tiktok or tiktok lite and they'll open there.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val options = listOf(TikTok.AUTO to "whichever is installed") + apps.map { it.pkg to it.name }
                if (apps.isNotEmpty()) options.forEach { (pkg, name) ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { pick = pkg; TikTok.setChoice(ctx, pkg) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(pick == pkg, { pick = pkg; TikTok.setChoice(ctx, pkg) })
                        Text(name)
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("done") } },
    )
}
