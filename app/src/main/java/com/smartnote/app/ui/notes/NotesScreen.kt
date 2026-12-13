@file:OptIn(ExperimentalMaterial3Api::class)

package com.smartnote.app.ui.notes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.smartnote.app.data.Note
import com.smartnote.app.data.Session
import com.smartnote.app.data.isImageUrl
import com.smartnote.app.data.Subject
import com.smartnote.app.data.apiCall
import com.smartnote.app.ui.AccountMenu
import com.smartnote.app.ui.MainBottomBar
import com.smartnote.app.ui.Routes
import com.smartnote.app.ui.components.ChoiceChips
import com.smartnote.app.ui.components.ErrorText
import com.smartnote.app.ui.components.Muted
import com.smartnote.app.ui.components.StatusPill
import com.smartnote.app.ui.components.SubjectTag
import com.smartnote.app.ui.components.formatDate
import com.smartnote.app.ui.components.parseHex
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class NotesViewModel : ViewModel() {
    var notes by mutableStateOf<List<Note>?>(null)
        private set
    var subjects by mutableStateOf<List<Subject>>(emptyList())
        private set
    var subjectId by mutableStateOf<String?>(null)
        private set
    var refreshing by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    init {
        // Keep checking while any page is still being read by the AI
        viewModelScope.launch {
            while (isActive) {
                delay(3000)
                if (notes?.any { it.isProcessing } == true) fetch()
            }
        }
    }

    fun load() {
        viewModelScope.launch {
            apiCall { subjects() }.onSuccess { subjects = it.subjects }
            fetch()
        }
    }

    fun refresh() {
        refreshing = true
        viewModelScope.launch {
            apiCall { subjects() }.onSuccess { subjects = it.subjects }
            fetch()
            refreshing = false
        }
    }

    fun selectSubject(id: String?) {
        subjectId = id
        notes = null
        viewModelScope.launch { fetch() }
    }

    private suspend fun fetch() {
        apiCall { notes(subjectId) }
            .onSuccess { notes = it.notes; error = null }
            .onFailure { error = it.message }
    }
}

@Composable
fun NotesScreen(nav: NavController, vm: NotesViewModel = viewModel()) {
    LaunchedEffect(Unit) { vm.load() }
    val subject = vm.subjects.firstOrNull { it.id == vm.subjectId }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(subject?.name ?: "Notes", style = MaterialTheme.typography.headlineSmall) },
                actions = { AccountMenu() },
            )
        },
        bottomBar = { MainBottomBar(nav, Routes.NOTES) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { nav.navigate(Routes.ADD) },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Add notes") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = vm.refreshing,
            onRefresh = vm::refresh,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            Column(Modifier.fillMaxSize()) {
                if (vm.subjects.isNotEmpty()) {
                    val options = listOf<Pair<String?, String>>(null to "All") + vm.subjects.map { it.id to "${it.name}  ${it.noteCount}" }
                    ChoiceChips(
                        options = options,
                        selected = vm.subjectId,
                        onSelect = vm::selectSubject,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                ErrorText(vm.error, Modifier.padding(horizontal = 16.dp))
                val notes = vm.notes
                when {
                    notes == null && vm.error == null -> Muted("Loading notes…", Modifier.padding(16.dp))
                    notes != null && notes.isEmpty() -> EmptyNotes(subject?.name) { nav.navigate(Routes.ADD) }
                    notes != null -> LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(notes, key = { it.id }) { note ->
                            NoteCard(note) { nav.navigate(Routes.note(note.id)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyNotes(subjectName: String?, onAdd: () -> Unit) {
    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            if (subjectName != null) "Nothing in $subjectName yet" else "Start with one page",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Muted("Take a photo of a handwritten page. SmartNote will read it, sort it into a subject and write a summary.")
        Button(onClick = onAdd, shape = RoundedCornerShape(6.dp)) { Text("Scan a page") }
    }
}

@Composable
private fun NoteCard(note: Note, onClick: () -> Unit) {
    val tab = parseHex(note.subjectColor, MaterialTheme.colorScheme.outlineVariant)
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(topStart = 3.dp, topEnd = 6.dp, bottomStart = 6.dp, bottomEnd = 6.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column {
            // Subject colour as a notebook divider tab
            Box(Modifier.fillMaxWidth().height(5.dp).background(tab))
            Row(Modifier.padding(12.dp)) {
                val thumb = note.thumbnail
                if (thumb != null && isImageUrl(thumb)) {
                    AsyncImage(
                        model = Session.fileUrl(thumb),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(width = 64.dp, height = 84.dp).clip(RoundedCornerShape(3.dp)),
                    )
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(note.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SubjectTag(note.subjectName, note.subjectColor)
                        StatusPill(note.status)
                    }
                    if (!note.topic.isNullOrBlank()) {
                        Text(note.topic, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else if (!note.preview.isNullOrBlank()) {
                        Text(note.preview, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Text(formatDate(note.updatedAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
