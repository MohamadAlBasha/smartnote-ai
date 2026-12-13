@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.smartnote.app.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.smartnote.app.data.ChatMessage
import com.smartnote.app.data.ChatSession
import com.smartnote.app.data.CreateSessionRequest
import com.smartnote.app.data.SendMessageRequest
import com.smartnote.app.data.apiCall
import com.smartnote.app.ui.AccountMenu
import com.smartnote.app.ui.MainBottomBar
import com.smartnote.app.ui.Routes
import com.smartnote.app.ui.components.ErrorText
import com.smartnote.app.ui.components.MarkdownText
import com.smartnote.app.ui.components.Muted
import com.smartnote.app.ui.components.formatDate
import com.smartnote.app.ui.theme.Highlighter
import kotlinx.coroutines.launch

/**
 * A conversation grounded in the student's notes.
 * noteId = only search that note; sessionId = continue an earlier conversation.
 */
class ChatViewModel(private val noteId: String?, initialSession: String?) : ViewModel() {
    var sessionId by mutableStateOf(initialSession)
        private set
    val messages = mutableStateListOf<ChatMessage>()
    var input by mutableStateOf("")
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    init {
        viewModelScope.launch {
            var id = initialSession
            if (id == null && noteId != null) {
                apiCall { chatSessions(noteId) }.onSuccess { id = it.sessions.firstOrNull()?.id }
                sessionId = id
            }
            val sid = id ?: return@launch
            apiCall { chatSession(sid) }
                .onSuccess { messages.clear(); messages.addAll(it.messages) }
                .onFailure { error = it.message }
        }
    }

    fun send(text: String = input) {
        val content = text.trim()
        if (content.isEmpty() || busy) return
        busy = true
        error = null
        input = ""
        val pending = ChatMessage(id = "pending", role = "user", content = content)
        messages.add(pending)
        viewModelScope.launch {
            var id = sessionId
            if (id == null) {
                apiCall { createChatSession(CreateSessionRequest(noteId)) }
                    .onSuccess { id = it.session.id; sessionId = it.session.id }
                    .onFailure { error = it.message }
            }
            val sid = id
            if (sid == null) {
                messages.remove(pending); input = content; busy = false
                return@launch
            }
            apiCall { sendMessage(sid, SendMessageRequest(content)) }
                .onSuccess { messages.remove(pending); messages.addAll(it.messages) }
                .onFailure { messages.remove(pending); input = content; error = it.message }
            busy = false
        }
    }
}

private val NOTE_SUGGESTIONS = listOf("Explain the main idea in simple words", "What are the key definitions?", "What might come up in the exam?")
private val ALL_SUGGESTIONS = listOf("What did I write about this topic?", "Compare two ideas from my notes", "لخّص أهم الأفكار في ملاحظاتي")

@Composable
fun ChatPanel(vm: ChatViewModel, forNote: Boolean, onOpenNote: (String) -> Unit, modifier: Modifier = Modifier) {
    val listState = rememberLazyListState()
    LaunchedEffect(vm.messages.size, vm.busy) {
        val count = vm.messages.size + if (vm.busy) 1 else 0
        if (count > 0) listState.animateScrollToItem(count - 1)
    }
    Column(modifier) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (vm.messages.isEmpty() && !vm.busy) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Muted(
                            if (forNote) "Ask anything about this note. Answers come from what you wrote."
                            else "Ask a question and I'll answer from all of your notes, with sources."
                        )
                        (if (forNote) NOTE_SUGGESTIONS else ALL_SUGGESTIONS).forEach { s ->
                            AssistChip(onClick = { vm.send(s) }, label = { Text(s) })
                        }
                    }
                }
            }
            items(vm.messages, key = { it.id }) { m -> MessageBubble(m, onOpenNote) }
            if (vm.busy) {
                item { Muted("Looking through your notes…", Modifier.padding(start = 14.dp)) }
            }
        }
        ErrorText(vm.error, Modifier.padding(horizontal = 16.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = vm.input,
                onValueChange = { vm.input = it },
                placeholder = { Text("Ask a question…") },
                maxLines = 5,
                modifier = Modifier.weight(1f),
            )
            FilledIconButton(onClick = { vm.send() }, enabled = !vm.busy && vm.input.isNotBlank()) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Ask")
            }
        }
    }
}

@Composable
private fun MessageBubble(m: ChatMessage, onOpenNote: (String) -> Unit) {
    if (m.role == "user") {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Surface(
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp),
                modifier = Modifier.widthIn(max = 320.dp),
            ) {
                Text(m.content, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyLarge)
            }
        }
        return
    }
    var showSources by remember { mutableStateOf(false) }
    // A highlighter rule down the left marks the assistant's answers
    Row {
        Column(
            Modifier
                .weight(1f)
                .drawBehind { drawRect(Highlighter, size = Size(3.dp.toPx(), size.height)) }
                .padding(start = 15.dp)
        ) {
            MarkdownText(m.content)
            val sources = m.sources.orEmpty()
            if (sources.isNotEmpty()) {
                TextButton(onClick = { showSources = !showSources }, contentPadding = PaddingValues(0.dp)) {
                    Text(
                        (if (showSources) "Hide" else "From") + " ${sources.size} passage${if (sources.size > 1) "s" else ""} in your notes",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                if (showSources) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        sources.forEach { s ->
                            Column(Modifier.fillMaxWidth().clickable { onOpenNote(s.noteId) }.padding(vertical = 4.dp)) {
                                Text("${s.id}  ${s.title ?: ""}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                Text(
                                    (s.snippet ?: "") + "…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------- Global "Ask my notes" ----------

class ChatListViewModel : ViewModel() {
    var sessions by mutableStateOf<List<ChatSession>?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun load() {
        viewModelScope.launch {
            apiCall { chatSessions() }.onSuccess { sessions = it.sessions; error = null }.onFailure { error = it.message }
        }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            apiCall { deleteChatSession(id) }.onSuccess { load() }.onFailure { error = it.message }
        }
    }
}

@Composable
fun ChatListScreen(nav: NavController, vm: ChatListViewModel = viewModel()) {
    LaunchedEffect(Unit) { vm.load() }
    Scaffold(
        topBar = { TopAppBar(title = { Text("Ask my notes", style = MaterialTheme.typography.headlineSmall) }, actions = { AccountMenu() }) },
        bottomBar = { MainBottomBar(nav, Routes.ASK) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { nav.navigate(Routes.chat(null)) },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("New question") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 96.dp)) {
            item { ErrorText(vm.error, Modifier.padding(horizontal = 16.dp)) }
            val sessions = vm.sessions
            if (sessions != null && sessions.isEmpty()) {
                item {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Ask anything you've written down", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                        Muted("Answers come only from your notes, with the passages they're based on. You can ask in English or Arabic.")
                    }
                }
            }
            items(sessions.orEmpty(), key = { it.id }) { s ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (s.noteId != null) nav.navigate(Routes.note(s.noteId, tab = "ask"))
                            else nav.navigate(Routes.chat(s.id))
                        }
                        .padding(start = 16.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(s.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            (if (s.noteTitle != null) "In ${s.noteTitle}" else "All notes") + ", " + formatDate(s.createdAt),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { vm.delete(s.id) }) { Icon(Icons.Filled.Delete, contentDescription = "Delete conversation") }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
fun ChatScreen(nav: NavController, sessionId: String?) {
    val vm: ChatViewModel = viewModel(key = "chat-${sessionId ?: "new"}") { ChatViewModel(null, sessionId) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ask my notes") },
                navigationIcon = {
                    IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
            )
        },
    ) { padding ->
        ChatPanel(
            vm = vm,
            forNote = false,
            onOpenNote = { nav.navigate(Routes.note(it)) },
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(),
        )
    }
}
