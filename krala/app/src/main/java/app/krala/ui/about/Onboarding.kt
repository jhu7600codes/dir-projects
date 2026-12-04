package app.krala.ui.about

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.krala.R
import app.krala.ui.components.KralaStar
import app.krala.ui.components.StarMode
import app.krala.ui.theme.LocalHaptics

/** three short pages on first launch; everything works with the defaults */
@Composable
fun Onboarding(onDone: () -> Unit, onImportKey: () -> Unit, onProviders: () -> Unit) {
    val h = LocalHaptics.current
    val cs = MaterialTheme.colorScheme
    var page by remember { mutableIntStateOf(0) }
    Surface(color = cs.surface, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDone) { Text(stringResource(R.string.skip)) }
            }
            AnimatedContent(page, transitionSpec = {
                (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 3 } + fadeOut())
            }, label = "page", modifier = Modifier.weight(1f)) { p ->
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    when (p) {
                        0 -> {
                            KralaStar(StarMode.IDLE, 140.dp)
                            Text("krala", style = MaterialTheme.typography.displaySmall, modifier = Modifier.padding(top = 20.dp))
                            Text(stringResource(R.string.onb_1), style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
                        }
                        1 -> {
                            KralaStar(StarMode.THINKING, 120.dp)
                            Text(stringResource(R.string.onb_2_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 20.dp))
                            Spacer(Modifier.height(16.dp))
                            Feature(Icons.Rounded.Psychology, stringResource(R.string.onb_mem))
                            Feature(Icons.Rounded.Hub, stringResource(R.string.onb_providers))
                            Feature(Icons.Rounded.Lock, stringResource(R.string.onb_private))
                        }
                        else -> {
                            KralaStar(StarMode.TALKING, 120.dp)
                            Text(stringResource(R.string.onb_3_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 20.dp))
                            Spacer(Modifier.height(16.dp))
                            OutlinedButton(onClick = onImportKey, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Rounded.Key, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.onb_import))
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(onClick = onProviders, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Rounded.Tune, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.onb_providers_btn))
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                    repeat(3) { i -> Box(Modifier.size(if (i == page) 22.dp else 8.dp, 8.dp).background(if (i == page) cs.primary else cs.outlineVariant, CircleShape)) }
                }
                Button(onClick = { h.click(); if (page < 2) page++ else onDone() }) {
                    Text(stringResource(if (page < 2) R.string.next else R.string.onb_start))
                }
            }
        }
    }
}

@Composable
private fun Feature(icon: ImageVector, text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 14.dp))
    }
}
