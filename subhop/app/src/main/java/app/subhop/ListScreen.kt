package app.subhop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

fun Creator.isIn(f: Filter) = when (f) {
    Filter.ALL -> true
    Filter.FOUND -> todo && match != Match.GUESS
    Filter.MAYBE -> todo && match == Match.GUESS
    Filter.MISSING -> !hasTiktok && !followed && !skipped
    Filter.FOLLOWED -> followed
    Filter.SKIPPED -> skipped
}

val Filter.label get() = when (this) {
    Filter.ALL -> "all"
    Filter.FOUND -> "found"
    Filter.MAYBE -> "maybe"
    Filter.MISSING -> "not found"
    Filter.FOLLOWED -> "followed"
    Filter.SKIPPED -> "skipped"
}

val Sort.label get() = when (this) {
    Sort.ADDED -> "as imported"
    Sort.NAME -> "name"
    Sort.FOLLOWERS -> "tiktok followers"
    Sort.STATUS -> "status"
}

private fun Creator.statusRank() = when {
    todo && match != Match.GUESS -> 0
    todo -> 1
    match == Match.UNCHECKED || match == Match.ERROR -> 2
    !hasTiktok && !followed && !skipped -> 3
    followed -> 4
    else -> 5
}

@Composable
fun ListScreen(
    creators: List<Creator>,
    filter: Filter,
    sort: Sort,
    query: String,
    progress: Progress?,
    onFilter: (Filter) -> Unit,
    onSort: (Sort) -> Unit,
    onQuery: (String) -> Unit,
    onFind: () -> Unit,
    onStop: () -> Unit,
    onStartFollow: () -> Unit,
    onFollow: (Creator) -> Unit,
    onSearch: (Creator) -> Unit,
    onOpen: (Creator) -> Unit,
) {
    val shown = remember(creators, filter, sort, query) {
        val q = query.trim().lowercase()
        val list = creators.filter { it.isIn(filter) }.filter {
            q.isEmpty() || it.title.lowercase().contains(q) || it.tiktok?.contains(q) == true || it.ytHandle?.lowercase()?.contains(q) == true
        }
        when (sort) {
            Sort.ADDED -> list
            Sort.NAME -> list.sortedBy { it.title.lowercase() }
            Sort.FOLLOWERS -> list.sortedByDescending { it.ttFollowers ?: -1 }
            Sort.STATUS -> list.sortedBy { it.statusRank() }
        }
    }
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "summary") { Summary(creators, progress, onFind, onStop, onStartFollow) }
        item(key = "tools") { Tools(query, sort, onQuery, onSort) }
        item(key = "filters") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Filter.entries) { f ->
                    val n = creators.count { it.isIn(f) }
                    if (n > 0 || f == Filter.ALL || f == filter) FilterChip(
                        selected = f == filter,
                        onClick = { onFilter(f) },
                        label = { Text("${f.label}  $n") },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Pink, selectedLabelColor = Color.White,
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                        border = null,
                    )
                }
            }
        }
        if (shown.isEmpty()) item(key = "empty") {
            Text(
                when {
                    query.isNotBlank() -> "nobody called \"$query\" here"
                    filter == Filter.FOLLOWED -> "nobody yet. follow someone and they show up here"
                    filter == Filter.MISSING -> "nobody missing, nice"
                    else -> "nothing here right now"
                },
                Modifier.fillMaxWidth().padding(32.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(shown, key = { it.id }) { c -> CreatorRow(c, onFollow, onSearch, onOpen, Modifier.animateItem()) }
    }
}

@Composable
private fun Tools(query: String, sort: Sort, onQuery: (String) -> Unit, onSort: (Sort) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextField(
            query, onQuery,
            Modifier.weight(1f),
            placeholder = { Text("search your list") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton({ onQuery("") }) { Icon(Icons.Rounded.Close, "clear") } },
            singleLine = true,
            shape = RoundedCornerShape(50),
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
        )
        var open by remember { mutableStateOf(false) }
        Box {
            FilledTonalIconButton(
            { open = true }, Modifier.size(56.dp),
            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainer, contentColor = MaterialTheme.colorScheme.onSurface),
        ) { Icon(Icons.AutoMirrored.Rounded.Sort, "sort") }
            DropdownMenu(open, { open = false }) {
                Text("sort by", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Sort.entries.forEach { s ->
                    DropdownMenuItem(
                        { Text(s.label) }, { open = false; onSort(s) },
                        trailingIcon = { if (s == sort) Icon(Icons.Rounded.Check, null, tint = Pink) },
                    )
                }
            }
        }
    }
}

@Composable
private fun Summary(creators: List<Creator>, progress: Progress?, onFind: () -> Unit, onStop: () -> Unit, onStartFollow: () -> Unit) {
    val followed = creators.count { it.followed }
    val todo = creators.count { it.todo }
    val goal = followed + todo
    val unchecked = creators.count { !it.skipped && !it.followed && (it.match == Match.UNCHECKED || it.match == Match.ERROR) }
    val missing = creators.count { it.isIn(Filter.MISSING) && it.match == Match.NONE }
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(Pink.copy(alpha = .22f), MaterialTheme.colorScheme.surfaceContainer, Cyan.copy(alpha = .16f)))),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("$followed", fontSize = 48.sp, fontWeight = FontWeight.Black, color = Pink, lineHeight = 48.sp)
                        Text(" / $goal moved", Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        "${creators.size} subscriptions · $missing not on tiktok",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HopMark(Modifier.size(width = 72.dp, height = 50.dp), animate = progress != null)
            }
            LinearProgressIndicator(
                progress = { if (goal == 0) 0f else followed / goal.toFloat() },
                Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                color = Pink, trackColor = MaterialTheme.colorScheme.surfaceVariant, drawStopIndicator = {},
            )
            if (progress != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(
                        progress = { if (progress.total == 0) 0f else progress.done / progress.total.toFloat() },
                        Modifier.size(20.dp), strokeWidth = 3.dp, color = Cyan, trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                    Text("looking for tiktoks ${progress.done} / ${progress.total}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onStop) { Text("stop") }
                }
            } else if (unchecked > 0) {
                OutlinedButton(onFind, Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.TravelExplore, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("find $unchecked on tiktok")
                }
            }
            if (todo > 0) {
                Button(onStartFollow, Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(18.dp)) {
                    Icon(Icons.Rounded.Swipe, null)
                    Spacer(Modifier.width(10.dp))
                    Text("start following · $todo left", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            } else if (progress == null && unchecked == 0 && followed > 0) {
                Text("everyone's moved, you're done", color = Cyan, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun CreatorRow(c: Creator, onFollow: (Creator) -> Unit, onSearch: (Creator) -> Unit, onOpen: (Creator) -> Unit, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable { onOpen(c) }.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box {
            Avatar(c, 48.dp)
            if (c.followed) Box(
                Modifier.align(Alignment.BottomEnd).size(18.dp).clip(CircleShape).background(Cyan),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Check, null, Modifier.size(12.dp), tint = Ink) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(c.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                c.rowLine(), style = MaterialTheme.typography.bodySmall,
                color = if (c.hasTiktok && !c.followed && !c.skipped) Cyan else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            c.badge()?.let { (t, col) -> Pill(t, col) }
        }
        when {
            c.followed || c.skipped -> {}
            c.hasTiktok -> Button(
                { onFollow(c) },
                contentPadding = PaddingValues(start = 12.dp, end = 16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Pink.copy(alpha = .16f), contentColor = Pink),
            ) {
                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("follow", fontWeight = FontWeight.Bold)
            }
            c.match == Match.NONE -> OutlinedButton({ onSearch(c) }, contentPadding = PaddingValues(horizontal = 14.dp)) {
                Icon(Icons.Rounded.Search, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("search")
            }
            else -> {}
        }
    }
}
