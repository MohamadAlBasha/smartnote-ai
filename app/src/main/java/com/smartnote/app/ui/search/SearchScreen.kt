@file:OptIn(ExperimentalMaterial3Api::class)

package com.smartnote.app.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.smartnote.app.data.SearchResult
import com.smartnote.app.data.apiCall
import com.smartnote.app.ui.AccountMenu
import com.smartnote.app.ui.MainBottomBar
import com.smartnote.app.ui.Routes
import com.smartnote.app.ui.components.ChoiceChips
import com.smartnote.app.ui.components.ErrorText
import com.smartnote.app.ui.components.Muted
import com.smartnote.app.ui.components.SubjectTag
import com.smartnote.app.ui.components.highlightedSnippet
import kotlinx.coroutines.launch

private val MODES = listOf("hybrid" to "Smart", "keyword" to "Exact words", "semantic" to "By meaning")

class SearchViewModel : ViewModel() {
    var query by mutableStateOf("")
    var mode by mutableStateOf("hybrid")
        private set
    var results by mutableStateOf<List<SearchResult>?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun changeMode(m: String) {
        mode = m
        if (results != null) run()
    }

    fun run() {
        val q = query.trim()
        if (q.isEmpty()) return
        busy = true; error = null
        viewModelScope.launch {
            apiCall { search(q, mode) }.onSuccess { results = it.results }.onFailure { error = it.message }
            busy = false
        }
    }
}

@Composable
fun SearchScreen(nav: NavController, vm: SearchViewModel = viewModel()) {
    val focus = LocalFocusManager.current
    Scaffold(
        topBar = { TopAppBar(title = { Text("Search", style = MaterialTheme.typography.headlineSmall) }, actions = { AccountMenu() }) },
        bottomBar = { MainBottomBar(nav, Routes.SEARCH) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                OutlinedTextField(
                    value = vm.query,
                    onValueChange = { vm.query = it },
                    placeholder = { Text("Search handwritten and typed notes") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = { focus.clearFocus(); vm.run() }) { Icon(Icons.Filled.Search, contentDescription = "Search") }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); vm.run() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item { ChoiceChips(MODES, vm.mode, vm::changeMode) }
            item {
                Muted(
                    when (vm.mode) {
                        "keyword" -> "Matches the words you type, and tolerates small misspellings from handwriting recognition."
                        "semantic" -> "Finds passages with the same meaning even when the words differ, across English and Arabic."
                        else -> "Combines exact words and meaning for the most relevant results."
                    }
                )
            }
            item { ErrorText(vm.error) }
            if (vm.busy) item { Muted("Searching…") }
            val results = vm.results
            if (results != null && results.isEmpty() && !vm.busy) {
                item { Muted("No notes match “${vm.query}”. Try fewer words or switch to By meaning.") }
            }
            items(results.orEmpty(), key = { it.noteId }) { r ->
                Column(
                    Modifier.fillMaxWidth().clickable { nav.navigate(Routes.note(r.noteId)) }.padding(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(r.title ?: "Untitled note", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SubjectTag(r.subjectName, r.subjectColor)
                        if (!r.topic.isNullOrBlank()) Text(r.topic, style = MaterialTheme.typography.bodySmall)
                    }
                    Text(highlightedSnippet((r.snippet ?: "") + "…"), style = MaterialTheme.typography.bodyMedium)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}
