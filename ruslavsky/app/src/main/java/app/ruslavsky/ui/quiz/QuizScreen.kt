package app.ruslavsky.ui.quiz

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.ruslavsky.RuslavskyApp
import app.ruslavsky.course.ExerciseMaker
import app.ruslavsky.data.Repository
import app.ruslavsky.ui.ScreenTitle
import app.ruslavsky.ui.OldLetterKeys
import app.ruslavsky.ui.Slav
import app.ruslavsky.ui.appViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Question {
    val prompt: String

    /** pick one of [options]; [slavic] says the options are ruslavsky */
    data class Choice(
        override val prompt: String,
        val shown: String,
        val shownIsSlavic: Boolean,
        val options: List<String>,
        val answer: Int,
        val slavic: Boolean,
    ) : Question

    /** type [shown] in ruslavsky */
    data class Typed(override val prompt: String, val shown: String, val answer: String) : Question
}

data class QuizState(
    val loading: Boolean = true,
    val questions: List<Question> = emptyList(),
    val index: Int = 0,
    /** null until the current question is answered */
    val lastCorrect: Boolean? = null,
    val picked: Int? = null,
    val score: Int = 0,
    /** right, but with today's letters instead of ѣ, ѫ or є */
    val spelling: String? = null,
) {
    val current get() = questions.getOrNull(index)
    val finished get() = questions.isNotEmpty() && index >= questions.size
}

class QuizViewModel(private val app: RuslavskyApp) : ViewModel() {
    val state = MutableStateFlow(QuizState())

    init {
        start()
    }

    /** only asks about what you've learned: words and sentences from finished lessons */
    fun start() = viewModelScope.launch {
        val learned = app.repository.learnedWords()
        if (learned.size < 4) {
            state.value = QuizState(loading = false)
            return@launch
        }
        fun pick(right: String, pool: List<String>): Pair<List<String>, Int> {
            val options = (pool.distinct().filter { it != right }.shuffled().take(3) + right).shuffled()
            return options to options.indexOf(right)
        }
        val gaps = withContext(Dispatchers.Default) { gaps() }.shuffled().take(4)
        val words = List(10 - gaps.size) { n ->
            val w = learned.random()
            when (n % 3) {
                0 -> pick(w.meaning, learned.map { it.meaning }).let { (options, i) ->
                    Question.Choice("что это значит?", w.word, true, options, i, slavic = false)
                }
                1 -> pick(w.word, learned.map { it.word }).let { (options, i) ->
                    Question.Choice("как это по-руславски?", w.meaning, false, options, i, slavic = true)
                }
                else -> Question.Typed("напиши по-руславски", w.meaning, w.word)
            }
        }
        state.value = QuizState(loading = false, questions = (gaps + words).shuffled())
    }

    /** grammar questions: a sentence with one word missing, the options are forms of that word you've already met */
    private suspend fun gaps(): List<Question> {
        val sentences = app.repository.finishedLessons().flatMap { it.sentences }
        val seen = sentences.flatMap { ExerciseMaker.tokens(it.v) }.toSet()
        return sentences.mapNotNull { s ->
            val choices = ExerciseMaker.tokens(s.v).distinct().mapNotNull { token ->
                val entry = app.lexicon.analyze(token)?.entry ?: return@mapNotNull null
                val others = entry.forms.map { it.form }.distinct().filter { it != token && it in seen }
                if (others.isEmpty()) null else token to others
            }
            val (token, others) = choices.randomOrNull() ?: return@mapNotNull null
            val options = (others.shuffled().take(3) + token).shuffled()
            val blank = s.v.split(' ').joinToString(" ") { part ->
                if (ExerciseMaker.tokens(part) == listOf(token)) part.replace(token, "___") else part
            }
            Question.Choice("вставь слово: «${s.e}»", blank, true, options, options.indexOf(token), slavic = true)
        }
    }

    fun choose(i: Int) {
        val s = state.value
        val q = s.current as? Question.Choice ?: return
        if (s.lastCorrect != null) return
        answered(i == q.answer, picked = i)
    }

    fun type(text: String) {
        val s = state.value
        val q = s.current as? Question.Typed ?: return
        if (s.lastCorrect != null) return
        val exact = ExerciseMaker.sameText(text, q.answer)
        answered(exact || ExerciseMaker.soundsSame(text, q.answer), picked = null, spelling = q.answer.takeIf { !exact })
    }

    private fun answered(correct: Boolean, picked: Int?, spelling: String? = null) {
        val s = state.value
        state.value = s.copy(lastCorrect = correct, picked = picked, spelling = spelling, score = s.score + if (correct) 1 else 0)
        if (correct) viewModelScope.launch { app.repository.addXp(Repository.XP_QUIZ_RIGHT) }
    }

    fun next() {
        val s = state.value
        state.value = s.copy(index = s.index + 1, lastCorrect = null, picked = null, spelling = null)
    }
}

@Composable
fun QuizScreen() {
    val vm = appViewModel { QuizViewModel(it) }
    val s by vm.state.collectAsState()
    Column(Modifier.fillMaxSize()) {
        ScreenTitle("викторина", "10 вопросов, ${Repository.XP_QUIZ_RIGHT} опыта за каждый верный ответ")
        if (!s.loading && s.questions.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("вопросы только о выученном", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Text("пройди первый урок, и викторина откроется", textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(16.dp))
                Button(onClick = { vm.start() }) { Text("проверить ещё раз") }
            }
            return@Column
        }
        if (s.finished) {
            Results(s, onAgain = vm::start)
            return@Column
        }
        val q = s.current ?: return@Column
        LinearProgressIndicator(
            progress = { s.index.toFloat() / s.questions.size },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        )
        AnimatedContent(
            s.index,
            transitionSpec = { (fadeIn(tween(250)) + scaleIn(initialScale = 0.92f)) togetherWith fadeOut(tween(150)) },
            label = "question",
            modifier = Modifier.weight(1f),
        ) { index ->
            val question = s.questions.getOrNull(index) ?: return@AnimatedContent
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(question.prompt, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                when (question) {
                    is Question.Choice -> {
                        Shown(question.shown, question.shownIsSlavic, s.lastCorrect)
                        Spacer(Modifier.height(24.dp))
                        question.options.forEachIndexed { i, opt -> OptionButton(opt, question.slavic, i, question.answer, s.picked, s.lastCorrect != null) { vm.choose(i) } }
                    }
                    is Question.Typed -> {
                        Shown(question.shown, false, s.lastCorrect)
                        Spacer(Modifier.height(24.dp))
                        TypeAnswer(question, s.lastCorrect, s.spelling, onSubmit = vm::type)
                    }
                }
            }
        }
        if (s.lastCorrect != null) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (s.lastCorrect == true) "верно! +${Repository.XP_QUIZ_RIGHT}" else "не совсем",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (s.lastCorrect == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = vm::next) { Text(if (s.index == s.questions.size - 1) "результат" else "дальше") }
            }
        }
    }
}

/** the thing being asked about. it gives a little shake when the answer was wrong, and a hop when right */
@Composable
private fun Shown(text: String, slavic: Boolean, correct: Boolean?) {
    val offset = remember(text) { Animatable(0f) }
    LaunchedEffect(correct) {
        when (correct) {
            false -> for (x in listOf(18f, -14f, 10f, -6f, 0f)) offset.animateTo(x, tween(55))
            true -> {
                offset.animateTo(-1f, tween(1))
                offset.animateTo(0f, spring(Spring.DampingRatioHighBouncy))
            }
            null -> offset.snapTo(0f)
        }
    }
    Card(
        Modifier.fillMaxWidth().graphicsLayer {
            translationX = if (correct == false) offset.value * density else 0f
            val hop = if (correct == true) 1f + 0.06f * -offset.value else 1f
            scaleX = hop
            scaleY = hop
        },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (slavic) Slav(text, size = if (text.length < 12) 44.sp else 28.sp, textAlign = TextAlign.Center)
            else Text(text, fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun OptionButton(text: String, slavic: Boolean, i: Int, answer: Int, picked: Int?, revealed: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val colors = when {
        revealed && i == answer -> ButtonDefaults.outlinedButtonColors(containerColor = c.primaryContainer, contentColor = c.onPrimaryContainer)
        revealed && i == picked -> ButtonDefaults.outlinedButtonColors(containerColor = c.errorContainer, contentColor = c.onErrorContainer)
        else -> ButtonDefaults.outlinedButtonColors()
    }
    OutlinedButton(onClick = { if (!revealed) onClick() }, colors = colors, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).height(64.dp)) {
        if (slavic) Slav(text, size = 22.sp) else Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun TypeAnswer(q: Question.Typed, correct: Boolean?, spelling: String?, onSubmit: (String) -> Unit) {
    var value by remember(q) { mutableStateOf(TextFieldValue("")) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value, { value = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            enabled = correct == null,
            label = { Text("ответ") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
            keyboardActions = KeyboardActions(onDone = { if (value.text.isNotBlank()) onSubmit(value.text) }),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OldLetterKeys(value, enabled = correct == null) { value = it }
            Spacer(Modifier.weight(1f))
            Button(onClick = { onSubmit(value.text) }, enabled = correct == null && value.text.isNotBlank()) { Text("готово") }
        }
        if (spelling != null) {
            Text(if (correct == true) "пишется так:" else "правильно:", style = MaterialTheme.typography.labelLarge)
            Slav(spelling, size = 28.sp)
        }
    }
}

@Composable
private fun Results(s: QuizState, onAgain: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("${s.score} / ${s.questions.size}", fontSize = 72.sp, fontWeight = FontWeight.Bold)
        Text(
            when {
                s.score == s.questions.size -> "барз файно!"
                s.score >= s.questions.size * 0.7 -> "файно!"
                else -> "повтори немного, и всё получится"
            },
            style = MaterialTheme.typography.titleLarge,
        )
        Text("+${s.score * Repository.XP_QUIZ_RIGHT} опыта", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onAgain) { Text("ещё раз") }
    }
}
