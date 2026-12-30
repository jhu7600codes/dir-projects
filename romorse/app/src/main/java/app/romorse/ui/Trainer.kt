package app.romorse.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key as composeKey
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.romorse.CodeBook
import app.romorse.Drill
import app.romorse.PASS
import app.romorse.Question
import app.romorse.ROUND
import app.romorse.Signal
import app.romorse.Store
import app.romorse.makeRound
import app.romorse.romanName
import kotlinx.coroutines.delay

@Composable
fun Trainer(store: Store, signal: Signal, back: () -> Unit) {
    var lesson by remember { mutableStateOf<Int?>(null) }
    var drill by remember { mutableStateOf<Drill?>(null) }
    var round by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) { onDispose { signal.stop() } }
    BackHandler(lesson != null) { signal.stop(); if (drill != null) drill = null else lesson = null }

    val l = lesson
    val d = drill
    when {
        l == null -> Lessons(store, back) { lesson = it }
        d == null -> LessonPage(store, signal, l, { signal.stop(); lesson = null }) { signal.stop(); drill = it }
        else -> composeKey(round) {
            Round(store, signal, l, d, { signal.stop(); drill = null }) { round++ }
        }
    }
}

private fun passed(store: Store, lesson: Int) =
    Drill.entries.count { (store.best(store.book, lesson, it) ?: 0) >= PASS }

@Composable
private fun Lessons(store: Store, back: () -> Unit, open: (Int) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopBar("trainer", back)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("get $PASS out of $ROUND to pass a drill. each lesson has ${Drill.entries.size}.", color = Soft)
            store.book.lessons.forEachIndexed { i, chars ->
                val done = passed(store, i)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Panel)
                        .clickable(role = Role.Button) { open(i) }
                        .heightIn(min = 72.dp).padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        chars.toList().joinToString(" "), Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        if (done == 0) "new" else if (done == Drill.entries.size) "done" else "$done of ${Drill.entries.size}",
                        color = if (done == Drill.entries.size) Good else Soft,
                    )
                }
            }
        }
    }
}

@Composable
private fun LessonPage(store: Store, signal: Signal, lesson: Int, back: () -> Unit, start: (Drill) -> Unit) {
    val scope = rememberCoroutineScope()
    val chars = store.book.lessons[lesson]
    Column(Modifier.fillMaxSize()) {
        TopBar("lesson ${lesson + 1}", back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text("tap each one to hear it, then pick a drill.", color = Soft)
            Gap(12.dp)
            CodeGrid(store.book, chars.toList()) { signal.play(scope, listOf(it.toString())) }
            Gap(24.dp)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Drill.entries.forEach { d ->
                    val best = store.best(store.book, lesson, d)
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Raised)
                            .clickable(role = Role.Button) { start(d) }
                            .heightIn(min = 72.dp).padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(d.label, style = MaterialTheme.typography.titleLarge, color = Lamp,
                                fontWeight = FontWeight.SemiBold)
                            Text(d.hint, color = Soft)
                        }
                        if (best != null) Text("best $best", color = if (best >= PASS) Good else Soft)
                    }
                }
            }
        }
    }
}

@Composable
private fun Round(store: Store, signal: Signal, lesson: Int, drill: Drill, back: () -> Unit, again: () -> Unit) {
    val book = store.book
    val questions = remember { makeRound(book, lesson) }
    var at by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    val missed = remember { mutableStateListOf<Char>() }

    if (at == questions.size) {
        Result(store, signal, lesson, drill, score, missed.distinct(), back, again)
        return
    }
    Column(Modifier.fillMaxSize().padding(bottom = 16.dp)) {
        TopBar(drill.label, back)
        LinearProgressIndicator(
            progress = { at / questions.size.toFloat() },
            Modifier.fillMaxWidth(), trackColor = Raised, drawStopIndicator = {},
        )
        composeKey(at) {
            Ask(store, signal, book, drill, questions[at],
                onAnswer = { right -> if (right) score++ else missed += questions[at].answer },
                next = {
                    signal.stop()
                    if (at + 1 == questions.size) store.saveScore(book, lesson, drill, score)
                    at++
                })
        }
    }
}

@Composable
private fun Ask(
    store: Store, signal: Signal, book: CodeBook, drill: Drill, q: Question,
    onAnswer: (Boolean) -> Unit, next: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val answerCode = book.codes.getValue(q.answer)
    // what was picked or tapped: a letter for read and listen, a code for tap
    var given by remember { mutableStateOf<String?>(null) }
    val wanted = if (drill == Drill.TAP) answerCode else q.answer.toString()
    val right = given == wanted
    fun answer(value: String) {
        if (given != null) return
        given = value
        onAnswer(value == wanted)
    }
    val play = { signal.play(scope, listOf(q.answer.toString())) }
    LaunchedEffect(Unit) { if (drill == Drill.LISTEN) { delay(400); play() } }
    LaunchedEffect(given) { if (given != null && right) { delay(800); next() } }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (drill) {
                Drill.READ -> Glyphs(answerCode, Modifier.testTag("question").padding(vertical = 24.dp), height = 48.dp)
                Drill.LISTEN -> {
                    LampLight(signal.lit, Modifier.padding(vertical = 12.dp))
                    OutlinedButton(play, enabled = given == null) { Text("play again") }
                }
                Drill.TAP -> Text(
                    q.answer.toString(), Modifier.testTag("question"),
                    style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Bold,
                )
            }
            Gap(16.dp)
            Column(
                Modifier.heightIn(min = 96.dp).semantics { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (given != null && right) Text("yes", color = Good, style = MaterialTheme.typography.headlineSmall)
                if (given != null && !right) {
                    Text("not quite, ${q.answer} is", color = Bad, style = MaterialTheme.typography.titleLarge)
                    Gap(12.dp)
                    Glyphs(answerCode, height = 24.dp, color = Lamp)
                    if (book == CodeBook.ROMORSE) {
                        Gap(8.dp)
                        Text("${romanName(answerCode)}, number ${book.codes.keys.indexOf(q.answer) + 1}", color = Soft)
                    }
                    if (drill == Drill.TAP) {
                        Gap(8.dp)
                        Text("you tapped", color = Soft)
                        Gap(8.dp)
                        Glyphs(given.orEmpty(), height = 16.dp, color = Soft)
                    }
                }
            }
        }
        if (given != null && !right) {
            Button(next, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("next") }
            Gap(12.dp)
        }
        if (drill == Drill.TAP) {
            val tapKey = rememberTapKey(signal, book, store.unit, onLetter = { answer(it) })
            Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.Center) {
                Glyphs(tapKey.code, height = 22.dp, color = Lamp)
            }
            TapPad(tapKey, book, enabled = given == null)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                q.choices.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { c ->
                            val bg = when {
                                given == null -> Raised
                                c == q.answer -> Good
                                c.toString() == given -> Bad
                                else -> Panel
                            }
                            Box(
                                Modifier.weight(1f).height(80.dp).testTag("choice $c")
                                    .clip(RoundedCornerShape(20.dp)).background(bg)
                                    .clickable(given == null, role = Role.Button) { answer(c.toString()) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    c.toString(), style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (bg == Good || bg == Bad) Ground else Ink,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Result(
    store: Store, signal: Signal, lesson: Int, drill: Drill, score: Int, missed: List<Char>,
    back: () -> Unit, again: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().padding(bottom = 16.dp)) {
        TopBar(drill.label, back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Gap(16.dp)
            Text("$score out of $ROUND", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
            Gap(4.dp)
            Text(
                if (score == ROUND) "perfect round" else if (score >= PASS) "passed" else "you need $PASS to pass, try again",
                color = if (score >= PASS) Good else Soft,
            )
            if (missed.isNotEmpty()) {
                Gap(24.dp)
                Text("worth another look")
                Gap(8.dp)
                CodeGrid(store.book, missed) { signal.play(scope, listOf(it.toString())) }
            }
            Gap(16.dp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(back, Modifier.weight(1f).heightIn(min = 52.dp)) { Text("lesson ${lesson + 1}") }
            Button(again, Modifier.weight(1f).heightIn(min = 52.dp)) { Text("again") }
        }
    }
}
