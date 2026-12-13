@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.smartnote.app.ui.note

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.smartnote.app.data.Note
import com.smartnote.app.data.ReprocessRequest
import com.smartnote.app.data.Session
import com.smartnote.app.data.fileLabel
import com.smartnote.app.data.isImageUrl
import com.smartnote.app.data.UpdateNoteRequest
import com.smartnote.app.data.apiCall
import com.smartnote.app.ui.Routes
import com.smartnote.app.ui.chat.ChatPanel
import com.smartnote.app.ui.chat.ChatViewModel
import com.smartnote.app.ui.components.Dropdown
import com.smartnote.app.ui.components.ENGINES
import com.smartnote.app.ui.components.ErrorText
import com.smartnote.app.ui.components.Muted
import com.smartnote.app.ui.components.RuledEditor
import com.smartnote.app.ui.components.SubjectTag
import com.smartnote.app.ui.components.TextTabs
import com.smartnote.app.ui.components.engineLabel
import com.smartnote.app.ui.components.formatDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class NoteDetailViewModel(private val noteId: String) : ViewModel() {
    var note by mutableStateOf<Note?>(null)
        private set
    var title by mutableStateOf("")
    var content by mutableStateOf("")
    var subject by mutableStateOf("")
    var engine by mutableStateOf("llm")
    var busy by mutableStateOf<String?>(null)
        private set
    var saved by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)

    val dirty: Boolean
        get() = note?.let { n -> title != n.title || content != (n.content ?: "") || subject != (n.subjectName ?: "") } ?: false

    init {
        viewModelScope.launch {
            refresh(resetDrafts = true)
            // While the AI is still reading the page, check every 2.5 s
            while (isActive) {
                delay(2500)
                if (note?.isProcessing == true) refresh(resetDrafts = false)
            }
        }
    }

    private suspend fun refresh(resetDrafts: Boolean) {
        val wasProcessing = note?.isProcessing == true
        apiCall { note(noteId) }
            .onSuccess {
                note = it.note
                if (resetDrafts || (wasProcessing && !it.note.isProcessing)) resetDrafts(it.note)
            }
            .onFailure { error = it.message }
    }

    private fun resetDrafts(n: Note) {
        title = n.title
        content = n.content ?: ""
        subject = n.subjectName ?: ""
        if (n.ocrProvider != null && ENGINES.any { it.first == n.ocrProvider }) engine = n.ocrProvider
    }

    fun updateSummary(summary: String, style: String) {
        note = note?.copy(summary = summary, summaryStyle = style)
    }

    fun save() {
        val n = note ?: return
        busy = "save"; error = null
        val newSubject = subject.trim().takeIf { it.isNotEmpty() && it != n.subjectName }
        viewModelScope.launch {
            apiCall { updateNote(noteId, UpdateNoteRequest(title.trim().ifEmpty { n.title }, content, newSubject)) }
                .onSuccess {
                    note = it.note
                    resetDrafts(it.note)
                    saved = true
                    delay(2000)
                    saved = false
                }
                .onFailure { error = it.message }
            busy = null
        }
    }

    fun reprocess() {
        busy = "reprocess"; error = null
        viewModelScope.launch {
            apiCall { reprocess(noteId, ReprocessRequest(engine, null)) }
                .onSuccess { note = it.note }
                .onFailure { error = it.message }
            busy = null
        }
    }

    fun delete(onDeleted: () -> Unit) {
        busy = "delete"
        viewModelScope.launch {
            apiCall { deleteNote(noteId) }.onSuccess { onDeleted() }.onFailure { error = it.message }
            busy = null
        }
    }
}

private val TABS = listOf("text" to "Text", "summary" to "Summary", "quiz" to "Quiz", "ask" to "Ask")

@Composable
fun NoteDetailScreen(nav: NavController, noteId: String, initialTab: String) {
    val vm: NoteDetailViewModel = viewModel(key = "note-$noteId") { NoteDetailViewModel(noteId) }
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    var confirmDelete by remember { mutableStateOf(false) }
    val note = vm.note
    val processing = note?.isProcessing == true

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(note?.title ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    IconButton(onClick = { confirmDelete = true }, enabled = note != null) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete note")
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            if (note == null) {
                ErrorText(vm.error, Modifier.padding(16.dp))
                if (vm.error == null) Muted("Opening note…", Modifier.padding(16.dp))
                return@Column
            }
            NoteHeader(note)
            if (processing) ProcessingBanner()
            if (note.isFailed) FailedBanner(note)
            TextTabs(TABS, tab, { tab = it }, enabled = { it == "text" || !processing })
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    "summary" -> SummaryTab(note, onSummary = vm::updateSummary)
                    "quiz" -> QuizTab(note.id)
                    "ask" -> {
                        val chat: ChatViewModel = viewModel(key = "note-chat-${note.id}") { ChatViewModel(note.id, null) }
                        ChatPanel(chat, forNote = true, onOpenNote = { id -> if (id != note.id) nav.navigate(Routes.note(id)) }, modifier = Modifier.fillMaxSize())
                    }
                    else -> TextTab(vm, note)
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this note?") },
            text = { Text("Its quizzes and conversations are deleted too. This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.delete { nav.popBackStack() }
                }) { Text("Delete note", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Keep it") } },
        )
    }
}

@Composable
private fun NoteHeader(note: Note) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            SubjectTag(note.subjectName, note.subjectColor)
            if (!note.topic.isNullOrBlank()) Text(note.topic, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val tags = note.tags.orEmpty()
        if (tags.isNotEmpty()) Muted(tags.joinToString("  ") { "#$it" })
    }
}

@Composable
private fun ProcessingBanner() {
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Reading your notes", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Muted("Transcribing handwriting, sorting it into a subject, indexing it for search and writing a summary. This usually takes under a minute.")
        }
    }
}

@Composable
private fun FailedBanner(note: Note) {
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.error),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("This note couldn't be read.", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
            Text(note.error ?: "", style = MaterialTheme.typography.bodyMedium)
            if (!note.imageUrls.isNullOrEmpty()) Muted("Try another reading engine below, or retake the photo in brighter light.")
        }
    }
}

@Composable
private fun TextTab(vm: NoteDetailViewModel, note: Note) {
    var zoomed by remember { mutableStateOf<String?>(null) }
    val pages = note.imageUrls.orEmpty()
    val processing = note.isProcessing

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (pages.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(pages) { i, url ->
                    if (!isImageUrl(url)) {
                        Surface(Modifier.size(110.dp, 146.dp), shape = RoundedCornerShape(3.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                            Box(contentAlignment = Alignment.Center) { Text("${fileLabel(url)} file ${i + 1}") }
                        }
                    } else {
                        AsyncImage(
                            model = Session.fileUrl(url),
                            contentDescription = "Original page ${i + 1}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(110.dp, 146.dp).clip(RoundedCornerShape(3.dp)).clickable { zoomed = Session.fileUrl(url) },
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Dropdown(
                    label = "Read again with",
                    options = ENGINES,
                    selected = vm.engine,
                    onSelect = { vm.engine = it },
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = vm::reprocess, enabled = !processing && vm.busy == null, shape = RoundedCornerShape(6.dp)) {
                    Text("Read again")
                }
            }
            if (note.ocrProvider != null) {
                val bits = buildList {
                    add("Read by ${engineLabel(note.ocrProvider)}")
                    note.ocrConfidence?.let { add("${(it * 100).toInt()}% confidence") }
                    note.ocrMs?.let { add(String.format("in %.1fs", it / 1000.0)) }
                }
                Muted(bits.joinToString(", "))
            }
        }

        OutlinedTextField(vm.title, { vm.title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(vm.subject, { vm.subject = it }, label = { Text("Subject") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        RuledEditor(
            value = vm.content,
            onValueChange = { vm.content = it },
            enabled = !processing,
            placeholder = if (processing) "Your text will appear here…" else "",
        )
        Muted("Fix any misread words here. Search, chat and quizzes use this corrected text.")
        ErrorText(vm.error)
        Button(
            onClick = vm::save,
            enabled = vm.dirty && vm.busy == null,
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier.fillMaxWidth().height(50.dp),
        ) {
            Text(
                when {
                    vm.busy == "save" -> "Saving…"
                    vm.saved -> "Saved"
                    else -> "Save changes"
                }
            )
        }
        Spacer(Modifier.height(24.dp))
    }

    val zoom = zoomed
    if (zoom != null) {
        Dialog(onDismissRequest = { zoomed = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color(0xEE0A0E18))) {
                AsyncImage(
                    model = zoom,
                    contentDescription = "Original page, enlarged",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                )
                IconButton(onClick = { zoomed = null }, modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White)
                }
            }
        }
    }
}
