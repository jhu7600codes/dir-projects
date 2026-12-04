package app.krala.ui.about

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.krala.BuildConfig
import app.krala.R
import app.krala.ui.components.BreathingLogo
import app.krala.ui.components.SectionHeader
import app.krala.ui.components.SettingRow
import app.krala.ui.components.SettingsCard
import app.krala.ui.settings.BackTopBar

/** what's new in this version: shown here and once after an update */
object WhatsNew {
    val items = listOf(
        "forgot your password? account → forgot password sends a reset link",
        "krala for web on pc and iphone, with the same account and live sync",
        "krala key: move everything to another phone or the web app without an account",
        "a proper welcome on first launch, this about screen, and crash reports you can send",
        "drawings, reminders, answer variants, pinned facts, the bubble widget and quick reply",
        "slash commands and plugins, web search, page reading and visible thinking",
    )
}

private val licenses = listOf(
    "jetpack compose, room, workmanager, datastore, hilt" to "apache 2.0",
    "kotlin, kotlinx coroutines + serialization, ktor" to "apache 2.0",
    "supabase-kt" to "mit",
    "coil" to "apache 2.0",
    "pdfbox-android" to "apache 2.0",
    "requery sqlite-android" to "apache 2.0",
    "reorderable (calvin-ll)" to "apache 2.0",
    "pyodide (python in code runs)" to "mpl 2.0",
)

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(topBar = { BackTopBar(stringResource(R.string.about), onBack, scroll) }, modifier = Modifier.nestedScroll(scroll.nestedScrollConnection)) { pad ->
        LazyColumn(contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 32.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    BreathingLogo(88.dp)
                    Text("krala", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 12.dp))
                    Text("${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                    Text(stringResource(R.string.about_body), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                }
            }
            item { SectionHeader(stringResource(R.string.whats_new)) }
            item {
                SettingsCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        WhatsNew.items.forEach { Row { Text("•  ", color = cs.primary); Text(it, style = MaterialTheme.typography.bodyMedium) } }
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.privacy)) }
            item {
                SettingsCard {
                    Text(stringResource(R.string.privacy_body), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
                }
            }
            item { SectionHeader(stringResource(R.string.open_source)) }
            item {
                SettingsCard {
                    licenses.forEach { (name, lic) ->
                        ListItem(
                            headlineContent = { Text(name) }, supportingContent = { Text(lic) },
                            colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                        )
                    }
                }
            }
            item {
                SettingsCard(Modifier.padding(top = 16.dp)) {
                    SettingRow(stringResource(R.string.source_code), "github.com/jhu7600codes/dir-projects", Icons.Rounded.Code, onClick = {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/jhu7600codes/dir-projects/tree/claude/build-pystore-app-PPaAL/krala"))) }
                    })
                }
            }
        }
    }
}
