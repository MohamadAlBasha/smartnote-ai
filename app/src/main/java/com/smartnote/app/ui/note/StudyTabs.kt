@file:OptIn(ExperimentalMaterial3Api::class)

package com.smartnote.app.ui.note

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.smartnote.app.data.AttemptRequest
import com.smartnote.app.data.CreateQuizRequest
import com.smartnote.app.data.GradeResult
import com.smartnote.app.data.Note
import com.smartnote.app.data.Quiz
import com.smartnote.app.data.QuizListItem
import com.smartnote.app.data.QuizQuality
import com.smartnote.app.data.SummaryEval
import com.smartnote.app.data.SummaryRequest
import com.smartnote.app.data.apiCall
import com.smartnote.app.ui.components.ChoiceChips
import com.smartnote.app.ui.components.ErrorText
import com.smartnote.app.ui.components.MarkdownText
import com.smartnote.app.ui.components.Metric
import com.smartnote.app.ui.components.Muted
import com.smartnote.app.ui.components.formatDate
import com.smartnote.app.ui.components.highlighter
import com.smartnote.app.ui.components.pct
import com.smartnote.app.ui.theme.Correct
import com.smartnote.app.ui.theme.OnHighlighter
import kotlinx.coroutines.launch

// ===================== Summary =====================

private val STYLES = listOf("bullets" to "Key points", "brief" to "Short", "detailed" to "Detailed", "exam" to "Exam sheet")

@Composable
fun SummaryTab(note: Note, onSummary: (String, String) -> Unit) {
    val scope = rememberCoroutineScope()
    var style by remember(note.id) { mutableStateOf(note.summaryStyle ?: "bullets") }
    var busy by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var quality by remember { mutableStateOf<SummaryEval?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ChoiceChips(STYLES, style, { style = it })
        Button(
            onClick = {
                busy = true; error = null; quality = null
                scope.launch {
                    apiCall { summarize(note.id, SummaryRequest(style)) }
                        .onSuccess { onSummary(it.summary, it.style) }
                        .onFailure { error = it.message }
                    busy = false
                }
            },
            enabled = !busy,
            shape = RoundedCornerShape(6.dp),
        ) { Text(if (busy) "Summarising…" else if (note.summary != null) "Summarise again" else "Summarise") }
        ErrorText(error)

        val summary = note.summary
        if (summary.isNullOrBlank()) {
            if (!busy) Muted("No summary yet. Pick a style and select Summarise.")
        } else {
            MarkdownText(summary)
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            OutlinedButton(
                onClick = {
                    checking = true; error = null
                    scope.launch {
                        apiCall { evaluateSummary(note.id) }.onSuccess { quality = it }.onFailure { error = it.message }
                        checking = false
                    }
                },
                enabled = !checking,
                shape = RoundedCornerShape(6.dp),
            ) { Text(if (checking) "Checking against your notes…" else "Check accuracy") }

            quality?.let { q ->
                Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    Metric("Faithful to notes", pct(q.faithfulness))
                    Metric("Key points covered", pct(q.coverage))
                }
                val unsupported = q.details?.claims.orEmpty().filter { !it.supported }
                if (unsupported.isNotEmpty()) {
                    Text("These statements aren't backed by your notes:", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
                    unsupported.forEach { Text("•  ${it.claim}", style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ===================== Quiz =====================

private val LEVELS = listOf("easy" to "Recall", "medium" to "Understand", "hard" to "Apply")

class QuizViewModel(private val noteId: String) : ViewModel() {
    var quizzes by mutableStateOf<List<QuizListItem>>(emptyList())
        private set
    var quiz by mutableStateOf<Quiz?>(null)
        private set
    val answers = mutableStateListOf<Int>()
    var result by mutableStateOf<GradeResult?>(null)
        private set
    var quality by mutableStateOf<QuizQuality?>(null)
        private set
    var count by mutableStateOf(5)
    var level by mutableStateOf("medium")
    var busy by mutableStateOf<String?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    init { loadList() }

    private fun loadList() {
        viewModelScope.launch { apiCall { quizzes(noteId) }.onSuccess { quizzes = it.quizzes }.onFailure { error = it.message } }
    }

    private fun open(q: Quiz) {
        quiz = q
        answers.clear()
        answers.addAll(List(q.questions.size) { -1 })
        result = null
        quality = null
        error = null
    }

    fun close() { quiz = null; result = null }
    fun retry() { quiz?.let { open(it) } }

    fun create() {
        busy = "create"; error = null
        viewModelScope.launch {
            apiCall { createQuiz(noteId, CreateQuizRequest(count, level)) }
                .onSuccess { open(it.quiz); loadList() }
                .onFailure { error = it.message }
            busy = null
        }
    }

    fun openExisting(id: String) {
        busy = id
        viewModelScope.launch {
            apiCall { quiz(id) }.onSuccess { open(it.quiz) }.onFailure { error = it.message }
            busy = null
        }
    }

    fun choose(question: Int, option: Int) {
        if (result == null && question in answers.indices) answers[question] = option
    }

    fun submit() {
        val q = quiz ?: return
        busy = "submit"; error = null
        viewModelScope.launch {
            apiCall { submitQuiz(q.id, AttemptRequest(answers.toList())) }
                .onSuccess { result = it; loadList() }
                .onFailure { error = it.message }
            busy = null
        }
    }

    fun evaluate() {
        val q = quiz ?: return
        busy = "eval"
        viewModelScope.launch {
            apiCall { evaluateQuiz(q.id) }.onSuccess { quality = it }.onFailure { error = it.message }
            busy = null
        }
    }
}

@Composable
fun QuizTab(noteId: String) {
    val vm: QuizViewModel = viewModel(key = "quiz-$noteId") { QuizViewModel(noteId) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val quiz = vm.quiz
        if (quiz == null) QuizSetup(vm) else TakeQuiz(vm, quiz)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun QuizSetup(vm: QuizViewModel) {
    Text("Questions", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    ChoiceChips(listOf(3, 5, 10, 15).map { it to "$it" }, vm.count, { vm.count = it })
    Text("Difficulty", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    ChoiceChips(LEVELS, vm.level, { vm.level = it })
    Button(
        onClick = vm::create,
        enabled = vm.busy == null,
        shape = RoundedCornerShape(6.dp),
        modifier = Modifier.fillMaxWidth().height(50.dp),
    ) { Text(if (vm.busy == "create") "Writing questions…" else "Create quiz") }
    ErrorText(vm.error)

    if (vm.quizzes.isEmpty()) {
        Muted("No quizzes yet. Create one to test yourself on this note.")
    } else {
        Text("Earlier quizzes", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        vm.quizzes.forEach { q ->
            Row(
                Modifier.fillMaxWidth().clickable(enabled = vm.busy == null) { vm.openExisting(q.id) }.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    val levelName = LEVELS.firstOrNull { it.first == q.difficulty }?.second?.lowercase() ?: q.difficulty
                    Text("${q.questionCount} questions, $levelName", style = MaterialTheme.typography.bodyLarge)
                    Text(formatDate(q.createdAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    q.bestScore?.let { "Best $it/${q.questionCount}" } ?: "Not taken",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun TakeQuiz(vm: QuizViewModel, quiz: Quiz) {
    val result = vm.result
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = vm::close, shape = RoundedCornerShape(6.dp)) { Text("Back to quizzes") }
        Spacer(Modifier.width(16.dp))
        if (result != null) {
            Text(
                "You scored ${result.score} of ${result.total}",
                style = MaterialTheme.typography.titleMedium,
                color = OnHighlighter,
                modifier = Modifier.highlighter().padding(horizontal = 6.dp),
            )
        }
    }
    ErrorText(vm.error)

    quiz.questions.forEachIndexed { i, q ->
        val r = result?.results?.getOrNull(i)
        val edge = when {
            r == null -> MaterialTheme.colorScheme.outlineVariant
            r.correct -> Correct
            else -> MaterialTheme.colorScheme.error
        }
        Surface(
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(if (r == null) 1.dp else 1.5.dp, edge),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${i + 1}. ${q.question}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                q.options.forEachIndexed { j, option ->
                    val chosen = vm.answers.getOrNull(i) == j
                    val isKey = r != null && r.answerIndex == j
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = chosen, enabled = result == null, onClick = { vm.choose(i, j) })
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = chosen, onClick = null, enabled = result == null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            option + if (isKey) "  ✓" else "",
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = if (isKey) FontWeight.Bold else FontWeight.Normal,
                                textDecoration = if (r != null && chosen && !r.correct) TextDecoration.LineThrough else null,
                            ),
                            color = if (isKey) Correct else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (r != null) {
                    Text(
                        (if (r.correct) "Correct. " else "Not quite. ") + (r.explanation ?: ""),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (result == null) {
        val answered = vm.answers.count { it >= 0 }
        Button(
            onClick = vm::submit,
            enabled = vm.busy == null,
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier.fillMaxWidth().height(50.dp),
        ) { Text(if (vm.busy == "submit") "Checking…" else "Check answers ($answered/${vm.answers.size} answered)") }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = vm::retry, shape = RoundedCornerShape(6.dp)) { Text("Try again") }
            OutlinedButton(onClick = vm::evaluate, enabled = vm.busy == null, shape = RoundedCornerShape(6.dp)) {
                Text(if (vm.busy == "eval") "Reviewing…" else "Review question quality")
            }
        }
        vm.quality?.let { q ->
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Metric("Key confirmed", pct(q.keyAgreementRate))
                Metric("Answerable", pct(q.answerableRate))
                Metric("Ambiguous", pct(q.ambiguityRate))
            }
        }
    }
}
