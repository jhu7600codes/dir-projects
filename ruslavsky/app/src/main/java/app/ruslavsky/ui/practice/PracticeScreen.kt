package app.ruslavsky.ui.practice

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.ruslavsky.RuslavskyApp
import app.ruslavsky.data.CardEntity
import app.ruslavsky.srs.Grade
import app.ruslavsky.ui.ScreenTitle
import app.ruslavsky.ui.Slav
import app.ruslavsky.ui.plural
import app.ruslavsky.ui.appViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** what one side of a card shows */
sealed interface Face {
    data class Slavic(val text: String) : Face
    data class Russian(val big: String, val small: String? = null) : Face
}

data class Flashcard(val card: CardEntity, val front: Face, val back: Face, val prompt: String)

data class PracticeState(
    val loading: Boolean = true,
    val deck: List<Flashcard> = emptyList(),
    val position: Int = 0,
    val flipped: Boolean = false,
    val reviewed: Int = 0,
    val missed: Int = 0,
) {
    val current get() = deck.getOrNull(position)
}

class PracticeViewModel(private val app: RuslavskyApp) : ViewModel() {
    val state = MutableStateFlow(PracticeState())

    init {
        load()
    }

    fun load() = viewModelScope.launch {
        state.value = PracticeState(loading = true)
        val deck = app.repository.practiceDeck().mapNotNull(::flashcard)
        state.value = PracticeState(loading = false, deck = deck)
    }

    /** cards go both ways: word -> meaning and meaning -> word. the direction flips with each successful review. */
    private fun flashcard(card: CardEntity): Flashcard? {
        val w = app.repository.word(card.id) ?: return null
        return if (card.reps % 2 == 0) Flashcard(card, Face.Slavic(w.word), Face.Russian(w.meaning, w.pos), "что это значит?")
        else Flashcard(card, Face.Russian(w.meaning, w.pos), Face.Slavic(w.stress), "как это по-руславски?")
    }

    fun flip() {
        state.value = state.value.copy(flipped = true)
    }

    fun grade(grade: Grade) {
        val s = state.value
        val card = s.current ?: return
        viewModelScope.launch {
            val updated = app.repository.review(card.card, grade)
            // a missed card comes back at the end of this session
            val deck = if (grade == Grade.AGAIN) s.deck + card.copy(card = updated) else s.deck
            state.value = s.copy(
                deck = deck, position = s.position + 1, flipped = false,
                reviewed = s.reviewed + 1, missed = s.missed + if (grade == Grade.AGAIN) 1 else 0,
            )
        }
    }
}

@Composable
fun PracticeScreen(onOpenDictionary: () -> Unit) {
    val vm = appViewModel { PracticeViewModel(it) }
    val s by vm.state.collectAsState()
    Column(Modifier.fillMaxSize()) {
        ScreenTitle("карточки", "возвращаются прямо перед тем, как слово забудется", onOpenDictionary = onOpenDictionary)
        when {
            s.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            s.current == null -> Finished(s, onMore = vm::load)
            else -> {
                LinearProgressIndicator(
                    progress = { s.position.toFloat() / s.deck.size },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                )
                AnimatedContent(
                    targetState = s.position,
                    transitionSpec = { (slideInHorizontally { it } + fadeIn()) togetherWith (slideOutHorizontally { -it } + fadeOut()) },
                    label = "card",
                    modifier = Modifier.weight(1f),
                ) { position ->
                    val card = s.deck.getOrNull(position)
                    if (card != null) CardView(card, flipped = s.flipped && position == s.position, onFlip = vm::flip)
                }
                Grades(s.flipped, onGrade = vm::grade, onFlip = vm::flip)
            }
        }
    }
}

@Composable
private fun CardView(card: Flashcard, flipped: Boolean, onFlip: () -> Unit) {
    val rotation by animateFloatAsState(if (flipped) 180f else 0f, tween(450), label = "flip")
    Column(Modifier.fillMaxSize().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(card.prompt, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Card(
            onClick = onFlip,
            modifier = Modifier.fillMaxWidth().weight(1f).graphicsLayer {
                rotationY = rotation
                cameraDistance = 12f * density
            },
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            Box(Modifier.fillMaxSize().padding(16.dp), Alignment.Center) {
                if (rotation <= 90f) FaceView(card.front)
                else Box(Modifier.graphicsLayer { rotationY = 180f }) { FaceView(card.back) }
            }
        }
        Text(
            if (flipped) "насколько хорошо ты это знаешь?" else "нажми на карточку, чтобы перевернуть",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(top = 12.dp).alpha(0.7f),
        )
    }
}

@Composable
private fun FaceView(face: Face) {
    when (face) {
        is Face.Slavic -> Slav(face.text, size = if (face.text.length < 9) 48.sp else 36.sp, textAlign = TextAlign.Center)
        is Face.Russian -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(face.big, fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            face.small?.let {
                Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun GradeText(text: String) = Text(text, maxLines = 1, softWrap = false)

@Composable
private fun Grades(flipped: Boolean, onGrade: (Grade) -> Unit, onFlip: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!flipped) {
            Button(onClick = onFlip, modifier = Modifier.weight(1f)) { Text("показать ответ") }
        } else {
            val c = MaterialTheme.colorScheme
            FilledTonalButton(
                onClick = { onGrade(Grade.AGAIN) }, modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(4.dp),
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = c.errorContainer, contentColor = c.onErrorContainer),
            ) { GradeText("заново") }
            FilledTonalButton(onClick = { onGrade(Grade.HARD) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) { GradeText("трудно") }
            Button(onClick = { onGrade(Grade.GOOD) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) { GradeText("хорошо") }
            FilledTonalButton(onClick = { onGrade(Grade.EASY) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) { GradeText("легко") }
        }
    }
}

@Composable
private fun Finished(s: PracticeState, onMore: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (s.reviewed == 0) {
            Text("пока нечего повторять", style = MaterialTheme.typography.headlineSmall)
            Text("новые слова попадают сюда из пройденных уроков", textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text("на сегодня всё!", style = MaterialTheme.typography.headlineSmall)
            Text("${s.reviewed} ${plural(s.reviewed, "повторение", "повторения", "повторений")}, из них верно: ${s.reviewed - s.missed}",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(16.dp))
        FilledTonalButton(onClick = onMore) { Text("проверить ещё раз") }
    }
}
