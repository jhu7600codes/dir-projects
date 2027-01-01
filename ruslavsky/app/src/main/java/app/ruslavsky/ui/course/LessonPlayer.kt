@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package app.ruslavsky.ui.course

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.ruslavsky.RuslavskyApp
import app.ruslavsky.data.Lexicon
import app.ruslavsky.ui.app
import app.ruslavsky.course.CourseLesson
import app.ruslavsky.course.Exercise
import app.ruslavsky.course.ExerciseMaker
import app.ruslavsky.course.Kind
import app.ruslavsky.data.Repository
import app.ruslavsky.ui.OldLetterKeys
import app.ruslavsky.ui.Slav
import app.ruslavsky.ui.plural
import app.ruslavsky.ui.appViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** [answer]: the right answer after a mistake, or the exact spelling when it was only close */
data class Feedback(val correct: Boolean, val answer: String?)

data class PlayerState(
    val lesson: CourseLesson,
    val queue: List<Exercise>,
    val index: Int = 0,
    val hearts: Int = 3,
    val mistakes: Int = 0,
    val feedback: Feedback? = null,
    val showTip: Boolean = false,
    val finished: Boolean = false,
    val failed: Boolean = false,
) {
    val current get() = queue.getOrNull(index)
    val progress get() = index.toFloat() / queue.size.coerceAtLeast(1)
}

class PlayerViewModel(private val app: RuslavskyApp, private val id: String) : ViewModel() {
    private val isPractice = id.startsWith(CourseLesson.PRACTICE_ID)
    private val lesson = if (isPractice) CourseLesson.practice(id) else app.course.lesson(id)
    private val maker = ExerciseMaker(app.course, app.lexicon.entries)
    private var sources: List<CourseLesson> = emptyList()
    val state = MutableStateFlow(PlayerState(lesson, emptyList()))

    init {
        startOver(showTip = lesson.tip.isNotEmpty())
    }

    fun startOver(showTip: Boolean = false) {
        viewModelScope.launch {
            val queue = if (isPractice) {
                sources = app.repository.practiceSources(lesson.practiceSection)
                maker.practice(sources)
            } else maker.make(lesson)
            state.value = PlayerState(lesson, queue, showTip = showTip)
        }
    }

    fun closeTip() {
        state.value = state.value.copy(showTip = false)
    }

    fun answer(correct: Boolean, rightAnswer: String?) {
        val s = state.value
        if (s.feedback != null) return
        val hearts = if (!correct && lesson.hasHearts) s.hearts - 1 else s.hearts
        // in normal lessons a missed exercise comes back at the end (not a whole story though)
        val current = s.queue[s.index]
        val queue = if (!correct && !lesson.hasHearts && current !is Exercise.Story) s.queue + current else s.queue
        state.value = s.copy(
            feedback = Feedback(correct, rightAnswer), hearts = hearts, queue = queue,
            mistakes = s.mistakes + if (correct) 0 else 1,
        )
    }

    /** to the next exercise (or the end) */
    fun next() {
        val s = state.value
        when {
            s.hearts <= 0 -> state.value = s.copy(failed = true, feedback = null)
            s.index + 1 >= s.queue.size -> {
                state.value = s.copy(finished = true, feedback = null)
                viewModelScope.launch {
                    if (isPractice) app.repository.completePractice(sources, s.mistakes)
                    else app.repository.completeCourseLesson(lesson, s.mistakes)
                }
            }
            else -> state.value = s.copy(index = s.index + 1, feedback = null)
        }
    }
}

@Composable
fun LessonPlayer(id: String, onClose: () -> Unit) {
    val vm = appViewModel { PlayerViewModel(it, id) }
    val s by vm.state.collectAsState()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "закрыть") }
            val progress by animateFloatAsState(if (s.finished) 1f else s.progress, label = "progress")
            LinearProgressIndicator({ progress }, Modifier.weight(1f).height(10.dp))
            if (s.lesson.hasHearts) {
                Row(Modifier.padding(start = 12.dp)) {
                    repeat(3) { i ->
                        Icon(if (i < s.hearts) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, null,
                            tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(22.dp))
                    }
                }
            }
            Spacer(Modifier.size(8.dp))
        }
        when {
            s.finished -> Finished(s, onClose)
            s.failed -> Failed(onRetry = { vm.startOver() }, onClose = onClose)
            s.queue.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { androidx.compose.material3.CircularProgressIndicator() }
            s.showTip -> Tip(s.lesson, onStart = vm::closeTip)
            else -> Box(Modifier.weight(1f)) {
                AnimatedContent(
                    targetState = s.index,
                    transitionSpec = { (slideInHorizontally { it } + fadeIn()) togetherWith (slideOutHorizontally { -it } + fadeOut()) },
                    label = "exercise",
                ) { index ->
                    val exercise = s.queue.getOrNull(index)
                    if (exercise != null) {
                        // keyed by index: an exercise that comes back again starts fresh
                        androidx.compose.runtime.key(index) {
                            ExerciseView(exercise, locked = s.feedback != null, onAnswer = vm::answer, onNext = vm::next)
                        }
                    }
                }
                androidx.compose.animation.AnimatedVisibility(
                    s.feedback != null,
                    enter = slideInVertically { it }, exit = slideOutVertically { it },
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    s.feedback?.let { FeedbackBar(it, onNext = vm::next) }
                }
            }
        }
    }
}

@Composable
private fun Tip(lesson: CourseLesson, onStart: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text(lesson.title, style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(16.dp))
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
            Column(Modifier.padding(20.dp)) {
                Text("подсказка", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Text(lesson.tip, style = MaterialTheme.typography.bodyLarge)
            }
        }
        Spacer(Modifier.height(24.dp))
        Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) { Text("начать") }
    }
}

@Composable
private fun FeedbackBar(f: Feedback, onNext: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(color = if (f.correct) c.primaryContainer else c.errorContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            Text(if (f.correct) "файно!" else "не совсем", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (f.answer != null) {
                Text(if (f.correct) "пишется так:" else "правильно:", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
                Text(f.answer, style = MaterialTheme.typography.bodyLarge)
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onNext, modifier = Modifier.fillMaxWidth(),
                colors = if (f.correct) ButtonDefaults.buttonColors() else ButtonDefaults.buttonColors(containerColor = c.error, contentColor = c.onError),
            ) { Text("дальше") }
        }
    }
}

@Composable
private fun Finished(s: PlayerState, onClose: () -> Unit) {
    val xp = when (s.lesson.kind) {
        Kind.CHALLENGE -> Repository.XP_CHALLENGE
        Kind.GOLD -> Repository.XP_GOLD
        Kind.PRACTICE -> Repository.XP_PRACTICE
        else -> Repository.XP_COURSE_LESSON
    }
    var shown by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) { shown = true }
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        AnimatedVisibility(shown, enter = scaleIn() + fadeIn()) {
            Text(
                when (s.lesson.kind) {
                    Kind.GOLD -> "золото!"
                    Kind.CHALLENGE -> "испытание пройдено!"
                    Kind.PRACTICE -> "ничего не забыто!"
                    else -> "урок пройден!"
                },
                style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold,
                color = if (s.lesson.kind == Kind.GOLD) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(12.dp))
        Text("+$xp опыта", style = MaterialTheme.typography.headlineSmall)
        Text(if (s.mistakes == 0) "без ошибок" else "${s.mistakes} ${plural(s.mistakes, "ошибка", "ошибки", "ошибок")}",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(32.dp))
        Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("дальше") }
    }
}

@Composable
private fun Failed(onRetry: () -> Unit, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("сердца кончились", style = MaterialTheme.typography.headlineMedium)
        Text("в испытании можно ошибиться только дважды. попробуй ещё раз!", textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(24.dp))
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("ещё раз") }
        TextButton(onClick = onClose) { Text("выйти") }
    }
}

// ---- exercises ----

/** a ruslavsky sentence where every word can be tapped for what it means, and which form of it this is */
@Composable
private fun HintedSentence(text: String) {
    val lexicon = app().lexicon
    Column {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            text.split(' ').filter { it.isNotBlank() }.forEach { token -> HintedWord(token, lexicon.analyze(token)) }
        }
        Text("нажми на слово, чтобы увидеть перевод", style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
internal fun HintedWord(token: String, hit: Lexicon.Hit?, fontSize: Int = 30) {
    var open by remember { mutableStateOf(false) }
    val underline = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
    Box {
        Slav(
            token, size = fontSize.sp,
            modifier = Modifier
                .clickable(enabled = hit != null) { open = true }
                .drawBehind {
                    // a dotted line under words you can tap
                    val y = size.height - 2.dp.toPx()
                    var x = 0f
                    while (x < size.width) {
                        drawLine(underline, androidx.compose.ui.geometry.Offset(x, y), androidx.compose.ui.geometry.Offset(minOf(x + 4.dp.toPx(), size.width), y), 2.dp.toPx())
                        x += 8.dp.toPx()
                    }
                },
        )
        if (hit != null) {
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Slav(hit.entry.stress, size = 22.sp)
                    Text(hit.entry.meaning, style = MaterialTheme.typography.bodyLarge)
                    if (hit.labels.isNotEmpty()) {
                        Text("здесь: " + hit.labels.joinToString(" / "), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun Frame(title: String, locked: Boolean, canCheck: Boolean, onCheck: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(vertical = 12.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { content() }
        Button(
            onClick = onCheck, enabled = canCheck && !locked,
            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp).height(52.dp),
        ) { Text("проверить") }
    }
}

@Composable
internal fun ExerciseView(e: Exercise, locked: Boolean, onAnswer: (Boolean, String?) -> Unit, onNext: () -> Unit) {
    when (e) {
        is Exercise.NewWord -> Column(Modifier.fillMaxSize().padding(20.dp)) {
            Text("новое слово", style = MaterialTheme.typography.titleLarge)
            Column(Modifier.weight(1f).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Slav(e.word.stress, size = if (e.word.word.length > 9) 44.sp else 56.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Text(e.word.meaning, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Text(e.word.pos, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = onNext, modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp).height(52.dp)) { Text("понятно") }
        }

        is Exercise.PickMeaning -> {
            var picked by remember { mutableStateOf<Int?>(null) }
            Frame("что это значит?", locked, picked != null, { onAnswer(picked == e.answer, e.word.meaning.takeIf { picked != e.answer }) }) {
                Slav(e.word.word, size = 44.sp)
                Spacer(Modifier.height(20.dp))
                e.options.forEachIndexed { i, o -> Option(o, slavic = false, selected = picked == i, enabled = !locked) { picked = i } }
            }
        }

        is Exercise.PickWord -> {
            var picked by remember { mutableStateOf<Int?>(null) }
            Frame("как будет «${e.word.meaning}»?", locked, picked != null, { onAnswer(picked == e.answer, e.word.word.takeIf { picked != e.answer }) }) {
                e.options.forEachIndexed { i, o -> Option(o, slavic = true, selected = picked == i, enabled = !locked) { picked = i } }
            }
        }

        is Exercise.Match -> Match(e, onDone = { onAnswer(true, null) })

        is Exercise.BuildRussian -> Build(
            "переведи на русский", e.tiles, e.answer, locked, slavic = false,
            prompt = { HintedSentence(e.slavic) }, rightAnswer = e.russian, onAnswer = onAnswer,
        )

        is Exercise.BuildSlavic -> Build(
            "переведи на руславский", e.tiles, e.answer, locked, slavic = true,
            prompt = { Text(e.russian, style = MaterialTheme.typography.headlineSmall) }, rightAnswer = e.slavic, onAnswer = onAnswer,
        )

        is Exercise.Story -> StoryView(e, locked, onDone = { perfect -> onAnswer(perfect, null) })

        is Exercise.TypeSlavic -> {
            var value by remember { mutableStateOf(TextFieldValue("")) }
            val check = {
                val exact = ExerciseMaker.sameText(value.text, e.slavic)
                onAnswer(exact || ExerciseMaker.soundsSame(value.text, e.slavic), e.slavic.takeIf { !exact })
            }
            Frame("напиши по-руславски", locked, value.text.isNotBlank(), check) {
                Text(e.russian, style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value, { value = it }, Modifier.fillMaxWidth(), enabled = !locked,
                    label = { Text("ответ") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, autoCorrectEnabled = false),
                    keyboardActions = KeyboardActions(onDone = { if (value.text.isNotBlank()) check() }),
                )
                OldLetterKeys(value, enabled = !locked) { value = it }
            }
        }
    }
}

@Composable
private fun Option(text: String, slavic: Boolean, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    OutlinedButton(
        onClick = onClick, enabled = enabled,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) c.primary else c.outlineVariant),
        colors = if (selected) ButtonDefaults.outlinedButtonColors(containerColor = c.primaryContainer) else ButtonDefaults.outlinedButtonColors(),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).heightIn(min = 60.dp),
    ) {
        if (slavic) Slav(text, size = 22.sp) else Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

/** build a sentence from word tiles */
@Composable
private fun Build(
    title: String, tiles: List<String>, answer: List<String>, locked: Boolean, slavic: Boolean,
    prompt: @Composable () -> Unit, rightAnswer: String, onAnswer: (Boolean, String?) -> Unit,
) {
    // indexes into tiles, so two of the same word work
    val chosen = remember { mutableStateListOf<Int>() }
    Frame(title, locked, chosen.isNotEmpty(), {
        val right = chosen.map { tiles[it] } == answer
        onAnswer(right, rightAnswer.takeIf { !right })
    }) {
        prompt()
        Spacer(Modifier.height(20.dp))
        FlowRow(
            Modifier.fillMaxWidth().heightIn(min = 72.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            chosen.toList().forEach { i -> Tile(tiles[i], slavic, enabled = !locked) { chosen.remove(i) } }
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            tiles.indices.forEach { i ->
                val used = i in chosen
                Tile(tiles[i], slavic, enabled = !locked && !used, faded = used) { chosen.add(i) }
            }
        }
    }
}

@Composable
private fun Tile(word: String, slavic: Boolean, enabled: Boolean, faded: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick, enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        color = if (faded) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val alpha = if (faded) 0.2f else 1f
            if (slavic) {
                Slav(word, size = 20.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
            } else {
                Text(word, fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
            }
        }
    }
}

/** tap a ruslavsky word, then its meaning */
@Composable
private fun Match(e: Exercise.Match, onDone: () -> Unit) {
    val left = remember(e) { e.pairs.map { it.first }.shuffled() }
    val right = remember(e) { e.pairs.map { it.second }.shuffled() }
    val matched = remember(e) { mutableStateListOf<String>() }
    var picked by remember(e) { mutableStateOf<String?>(null) }
    var wrong by remember(e) { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Text("найди пары", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(vertical = 12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                left.forEach { w ->
                    MatchCell(w in matched, picked == w, wrong == w, { if (w !in matched) { picked = w; wrong = null } }) {
                        Slav(w, size = 20.sp, textAlign = TextAlign.Center)
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                right.forEach { m ->
                    val done = e.pairs.any { it.second == m && it.first in matched }
                    MatchCell(done, false, wrong == m, {
                        val p = picked ?: return@MatchCell
                        if (e.pairs.any { it.first == p && it.second == m }) {
                            matched += p
                            picked = null
                            if (matched.size == e.pairs.size) onDone()
                        } else wrong = m
                    }) { Text(m, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center) }
                }
            }
        }
    }
}

@Composable
private fun MatchCell(done: Boolean, picked: Boolean, wrong: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = onClick, enabled = !done,
        shape = MaterialTheme.shapes.medium,
        color = when {
            done -> c.surfaceContainer
            wrong -> c.errorContainer
            picked -> c.primaryContainer
            else -> c.surfaceContainerHighest
        },
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
    ) {
        Box(Modifier.padding(8.dp).fillMaxWidth().then(if (done) Modifier.padding(0.dp) else Modifier), contentAlignment = Alignment.Center) {
            Box(Modifier.then(if (done) Modifier.padding(0.dp) else Modifier)) { if (!done) content() else Text("✓", color = c.primary) }
        }
    }
}
