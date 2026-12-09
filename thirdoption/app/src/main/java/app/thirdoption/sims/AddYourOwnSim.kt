package app.thirdoption.sims

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import app.thirdoption.data.ThirdCard
import app.thirdoption.ui.Hint
import app.thirdoption.ui.SimScaffold

@Composable
fun AddYourOwnSim(
    custom: List<ThirdCard>,
    onSave: (String, String, String) -> Unit,
    onDelete: (String) -> Unit,
    onBack: () -> Unit,
) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var c by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf("") }
    val ok = a.isNotBlank() && b.isNotBlank() && c.isNotBlank()

    SimScaffold("add your own", onBack) {
        Hint("two normal options and one third word. it becomes a card on the home screen.")
        OutlinedTextField(a, { a = it.lowercase().take(24) }, label = { Text("first option") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(b, { b = it.lowercase().take(24) }, label = { Text("second option") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(c, { c = it.lowercase().take(24) }, label = { Text("the third one") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Button(
            onClick = {
                onSave(a, b, c)
                saved = "saved. ${c.trim()} exists now."
                a = ""; b = ""; c = ""
            },
            enabled = ok,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("make it a card") }
        if (saved.isNotEmpty()) Text(saved, color = MaterialTheme.colorScheme.tertiary)
        Text("your cards", style = MaterialTheme.typography.titleSmall)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (custom.isEmpty()) item { Hint("none yet") }
            items(custom, key = { it.id }) { card ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = 14.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(card.normals.joinToString(" / ") + " / ", modifier = Modifier.padding(vertical = 12.dp))
                        Text(card.third, fontStyle = FontStyle.Italic, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.weight(1f))
                        TextButton(onClick = { onDelete(card.id) }) { Text("delete") }
                    }
                }
            }
        }
    }
}
