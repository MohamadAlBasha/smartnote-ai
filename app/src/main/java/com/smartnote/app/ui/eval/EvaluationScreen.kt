@file:OptIn(ExperimentalMaterial3Api::class)

package com.smartnote.app.ui.eval

import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.smartnote.app.data.OcrCompareResult
import com.smartnote.app.data.OcrStat
import com.smartnote.app.data.QuizStat
import com.smartnote.app.data.SummaryStats
import com.smartnote.app.data.apiCall
import com.smartnote.app.data.toTextBody
import com.smartnote.app.data.uriToPart
import com.smartnote.app.ui.AccountMenu
import com.smartnote.app.ui.MainBottomBar
import com.smartnote.app.ui.Routes
import com.smartnote.app.ui.components.ChoiceChips
import com.smartnote.app.ui.components.ENGINES
import com.smartnote.app.ui.components.ErrorText
import com.smartnote.app.ui.components.Metric
import com.smartnote.app.ui.components.Muted
import com.smartnote.app.ui.components.engineLabel
import com.smartnote.app.ui.components.pct
import kotlinx.coroutines.launch

private val WRITING_STYLES = listOf("neat-print", "cursive", "messy", "mixed")

class EvaluationViewModel : ViewModel() {
    var image by mutableStateOf<Uri?>(null)
    var groundTruth by mutableStateOf("")
    var style by mutableStateOf("neat-print")
    var language by mutableStateOf("en")
    val engines = mutableStateListOf("llm", "google")
    var results by mutableStateOf<List<OcrCompareResult>?>(null)
        private set
    var ocrStats by mutableStateOf<List<OcrStat>>(emptyList())
        private set
    var summaryStats by mutableStateOf<SummaryStats?>(null)
        private set
    var quizStats by mutableStateOf<List<QuizStat>>(emptyList())
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun loadStats() {
        viewModelScope.launch {
            apiCall { ocrStats() }.onSuccess { ocrStats = it.stats }
            apiCall { summaryStats() }.onSuccess { summaryStats = it.stats }
            apiCall { quizStats() }.onSuccess { quizStats = it.stats }
        }
    }

    fun toggle(engine: String) {
        if (engine in engines) engines.remove(engine) else engines.add(engine)
    }

    fun run(resolver: ContentResolver) {
        val uri = image
        error = null
        if (uri == null) { error = "Choose a photo of handwriting to test."; return }
        if (groundTruth.isBlank()) { error = "Type exactly what the page says."; return }
        if (engines.isEmpty()) { error = "Choose at least one engine."; return }
        busy = true; results = null
        viewModelScope.launch {
            apiCall {
                compareOcr(
                    file = uriToPart(resolver, uri, "file", 0),
                    groundTruth = groundTruth.toTextBody(),
                    writingStyle = style.toTextBody(),
                    language = language.toTextBody(),
                    providers = engines.joinToString(",").toTextBody(),
                )
            }.onSuccess { results = it.results; loadStats() }.onFailure { error = it.message }
            busy = false
        }
    }
}

@Composable
fun EvaluationScreen(nav: NavController, vm: EvaluationViewModel = viewModel()) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { vm.loadStats() }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) vm.image = uri }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Evaluation", style = MaterialTheme.typography.headlineSmall) }, actions = { AccountMenu() }) },
        bottomBar = { MainBottomBar(nav, Routes.EVAL) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Muted("Measure how well each part of SmartNote works. Results are saved and added up below for your report.")

            SectionTitle("Compare reading engines")
            Muted("Pick one handwritten page and type exactly what it says. Each engine reads the page and is scored by character error rate (CER) and word error rate (WER). Lower is better.")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { pick.launch("image/*") }, shape = RoundedCornerShape(6.dp)) {
                    Text(if (vm.image == null) "Choose photo" else "Change photo")
                }
                vm.image?.let {
                    AsyncImage(it, contentDescription = "Test page", contentScale = ContentScale.Crop, modifier = Modifier.size(56.dp, 72.dp).clip(RoundedCornerShape(3.dp)))
                }
            }
            OutlinedTextField(
                vm.groundTruth, { vm.groundTruth = it },
                label = { Text("What the page actually says") },
                minLines = 4,
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Writing style", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            ChoiceChips(WRITING_STYLES.map { it to it }, vm.style, { vm.style = it })
            Text("Language", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            ChoiceChips(listOf("en" to "English", "ar" to "Arabic"), vm.language, { vm.language = it })
            Text("Engines to test", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Column {
                ENGINES.forEach { (id, label) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = id in vm.engines, onCheckedChange = { vm.toggle(id) })
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            ErrorText(vm.error)
            Button(
                onClick = { vm.run(context.contentResolver) },
                enabled = !vm.busy,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) { Text(if (vm.busy) "Running engines…" else "Run comparison") }

            vm.results?.let { results ->
                Table(
                    header = listOf("Engine", "CER", "WER", "Time"),
                    rows = results.map { r ->
                        if (r.error != null) listOf(engineLabel(r.provider), r.error, "", "")
                        else listOf(engineLabel(r.provider), pct(r.cer), pct(r.wer), r.latencyMs?.let { String.format("%.1fs", it / 1000.0) } ?: "—")
                    },
                )
                results.filter { it.error == null }.forEach { r ->
                    var open by androidx.compose.runtime.remember { mutableStateOf(false) }
                    TextButton(onClick = { open = !open }) { Text((if (open) "Hide" else "Show") + " ${engineLabel(r.provider)} text") }
                    if (open) Text(r.text ?: "", style = MaterialTheme.typography.bodyMedium)
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            SectionTitle("Handwriting accuracy so far")
            if (vm.ocrStats.isEmpty()) {
                Muted("No comparisons yet. Run one above to start building your results table.")
            } else {
                Table(
                    header = listOf("Engine", "Style", "Lang", "n", "CER", "WER", "Time"),
                    rows = vm.ocrStats.map {
                        listOf(
                            engineLabel(it.provider), it.writingStyle ?: "", it.language ?: "", "${it.samples}",
                            pct(it.avgCer), pct(it.avgWer), it.avgLatencyMs?.let { ms -> String.format("%.1fs", ms / 1000.0) } ?: "—",
                        )
                    },
                )
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            SectionTitle("Summary quality")
            Muted("From Check accuracy on a note's Summary tab.")
            val s = vm.summaryStats
            if (s == null || s.samples == 0) Muted("No summaries checked yet.")
            else Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Metric("Checked", "${s.samples}")
                Metric("Faithful", pct(s.avgFaithfulness))
                Metric("Covered", pct(s.avgCoverage))
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            SectionTitle("Quiz quality")
            Muted("From Review question quality after taking a quiz.")
            if (vm.quizStats.isEmpty()) Muted("No quizzes yet.")
            else Table(
                header = listOf("Level", "Quizzes", "Quoted", "Key confirmed", "Ambiguous"),
                rows = vm.quizStats.map { listOf(it.difficulty, "${it.quizzes}", pct(it.avgGrounded), pct(it.avgKeyAgreement), pct(it.avgAmbiguity)) },
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
}

/** A simple scrollable table for results. */
@Composable
private fun Table(header: List<String>, rows: List<List<String>>) {
    val widths = header.indices.map { col ->
        val longest = (rows.map { it.getOrElse(col) { "" } } + header[col]).maxOf { it.length }
        (longest * 8 + 24).coerceIn(56, 220).dp
    }
    Column(Modifier.horizontalScroll(rememberScrollState())) {
        Row {
            header.forEachIndexed { i, h ->
                Text(h, modifier = Modifier.width(widths[i]).padding(vertical = 6.dp), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
            }
        }
        HorizontalDivider(Modifier.width(widths.fold(0.dp) { a, b -> a + b }), color = MaterialTheme.colorScheme.outlineVariant)
        rows.forEach { row ->
            Row {
                row.forEachIndexed { i, cell ->
                    Text(cell, modifier = Modifier.width(widths.getOrElse(i) { 80.dp }).padding(vertical = 6.dp), style = MaterialTheme.typography.bodyMedium)
                }
            }
            HorizontalDivider(Modifier.width(widths.fold(0.dp) { a, b -> a + b }), color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}
