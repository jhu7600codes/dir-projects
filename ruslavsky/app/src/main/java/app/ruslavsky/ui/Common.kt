package app.ruslavsky.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.viewModel
import app.ruslavsky.R
import app.ruslavsky.RuslavskyApp

@Composable
fun app(): RuslavskyApp = LocalContext.current.applicationContext as RuslavskyApp

/** a viewModel built from the app container */
@Composable
inline fun <reified VM : ViewModel> appViewModel(crossinline create: (RuslavskyApp) -> VM): VM {
    val app = app()
    return viewModel(factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T = create(app) as T
    })
}

/** ruslavsky text: always in a serif font, so it's easy to tell from the russian around it */
@Composable
fun Slav(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 24.sp,
    color: Color = Color.Unspecified,
    weight: FontWeight = FontWeight.Bold,
    textAlign: TextAlign? = null,
) = Text(text, modifier, color = color, fontSize = size, lineHeight = size * 1.25f, fontFamily = FontFamily.Serif, fontWeight = weight, textAlign = textAlign)

@Composable
fun ScreenTitle(title: String, subtitle: String? = null, flag: Boolean = false, onOpenDictionary: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (flag) {
                Image(painterResource(R.drawable.flag), "флаг", Modifier.padding(end = 12.dp).height(30.dp).clip(RoundedCornerShape(4.dp)))
            }
            Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            if (onOpenDictionary != null) {
                FilledTonalIconButton(onClick = onOpenDictionary) { Icon(Icons.AutoMirrored.Outlined.MenuBook, "словарь") }
            }
        }
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** keys for the letters a russian keyboard doesn't have */
@Composable
fun OldLetterKeys(value: TextFieldValue, enabled: Boolean, onChange: (TextFieldValue) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("ѣ", "ѫ", "є").forEach { letter ->
            AssistChip(
                onClick = {
                    val text = value.text.replaceRange(value.selection.min, value.selection.max, letter)
                    onChange(TextFieldValue(text, TextRange(value.selection.min + 1)))
                },
                label = { Slav(letter, size = 20.sp) }, enabled = enabled,
            )
        }
    }
}

/** 1 день, 2 дня, 5 дней */
fun plural(n: Int, one: String, few: String, many: String): String = when {
    n % 100 in 11..14 -> many
    n % 10 == 1 -> one
    n % 10 in 2..4 -> few
    else -> many
}
