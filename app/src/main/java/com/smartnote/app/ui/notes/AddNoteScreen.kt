@file:OptIn(ExperimentalMaterial3Api::class)

package com.smartnote.app.ui.notes

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.smartnote.app.data.DOCX_MIME
import com.smartnote.app.data.Subject
import com.smartnote.app.data.TextNoteRequest
import com.smartnote.app.data.apiCall
import com.smartnote.app.data.toTextBody
import com.smartnote.app.data.uriToPart
import com.smartnote.app.ui.Routes
import com.smartnote.app.ui.components.ChoiceChips
import com.smartnote.app.ui.components.Dropdown
import com.smartnote.app.ui.components.ENGINES
import com.smartnote.app.ui.components.ErrorText
import com.smartnote.app.ui.components.Muted
import com.smartnote.app.ui.components.RuledEditor
import kotlinx.coroutines.launch
import java.io.File

class AddNoteViewModel : ViewModel() {
    var mode by mutableStateOf("scan")
    val pages = mutableStateListOf<Uri>()
    var title by mutableStateOf("")
    var content by mutableStateOf("")
    var language by mutableStateOf("")
    var engine by mutableStateOf("llm")
    var subjectId by mutableStateOf("")
    var subjects by mutableStateOf<List<Subject>>(emptyList())
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)

    init {
        viewModelScope.launch { apiCall { subjects() }.onSuccess { subjects = it.subjects } }
    }

    fun addPages(uris: List<Uri>) {
        pages.addAll(uris.take(20 - pages.size))
        error = null
    }

    fun submit(resolver: ContentResolver, onCreated: (String) -> Unit) {
        error = null
        if (mode == "scan" && pages.isEmpty()) { error = "Add at least one photo of your notes."; return }
        if (mode == "type" && content.isBlank()) { error = "Write something first."; return }
        busy = true
        viewModelScope.launch {
            val result = if (mode == "scan") {
                apiCall {
                    val parts = ArrayList<okhttp3.MultipartBody.Part>()
                    for ((i, uri) in pages.toList().withIndex()) parts.add(uriToPart(resolver, uri, "files", i))
                    uploadNote(
                        files = parts,
                        title = title.trim().toTextBody(),
                        ocrProvider = engine.toTextBody(),
                        languageHint = language.takeIf { it.isNotEmpty() }?.toTextBody(),
                        subjectId = subjectId.takeIf { it.isNotEmpty() }?.toTextBody(),
                    )
                }
            } else {
                apiCall { createTextNote(TextNoteRequest(title.trim(), content, subjectId.takeIf { it.isNotEmpty() })) }
            }
            busy = false
            result.onSuccess { onCreated(it.note.id) }.onFailure { error = it.message }
        }
    }
}

private fun newPhotoUri(context: Context): Uri {
    val dir = File(context.cacheDir, "photos").apply { mkdirs() }
    val file = File(dir, "page_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.files", file)
}

@Composable
fun AddNoteScreen(nav: NavController, vm: AddNoteViewModel = viewModel()) {
    val context = LocalContext.current
    var pendingPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val uri = pendingPhoto
        if (saved && uri != null) vm.addPages(listOf(Uri.parse(uri)))
    }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        vm.addPages(uris)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Add notes") },
                navigationIcon = {
                    IconButton(onClick = { nav.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ChoiceChips(
                options = listOf("scan" to "Scan handwriting", "type" to "Type or paste"),
                selected = vm.mode,
                onSelect = { vm.mode = it },
            )

            if (vm.mode == "scan") {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Muted("Photograph each page in good light, in reading order. Photos, PDFs and Word (.docx) files all work.")
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    val uri = newPhotoUri(context)
                                    pendingPhoto = uri.toString()
                                    takePicture.launch(uri)
                                },
                                shape = RoundedCornerShape(6.dp),
                            ) { Text("Take a photo") }
                            OutlinedButton(
                                onClick = { pickFiles.launch(arrayOf("image/*", "application/pdf", DOCX_MIME)) },
                                shape = RoundedCornerShape(6.dp),
                            ) { Text("Choose files") }
                        }
                    }
                }

                if (vm.pages.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        itemsIndexed(vm.pages) { i, uri ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                val type = context.contentResolver.getType(uri) ?: ""
                                if (!type.startsWith("image/")) {
                                    Surface(
                                        Modifier.size(96.dp, 128.dp),
                                        shape = RoundedCornerShape(3.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) { Text(if (type == DOCX_MIME) "Word" else "PDF", style = MaterialTheme.typography.titleMedium) }
                                    }
                                } else {
                                    AsyncImage(
                                        model = uri,
                                        contentDescription = "Page ${i + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(96.dp, 128.dp).clip(RoundedCornerShape(3.dp)),
                                    )
                                }
                                Text("Page ${i + 1}", style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = { vm.pages.removeAt(i) }) { Text("Remove") }
                            }
                        }
                    }
                }

                Dropdown(
                    label = "Language on the page",
                    options = listOf("" to "Detect automatically", "en" to "English", "ar" to "Arabic"),
                    selected = vm.language,
                    onSelect = { vm.language = it },
                )
                Dropdown(
                    label = "Reading engine",
                    options = listOf(
                        "llm" to "AI vision (best for messy writing and Arabic)",
                        "google" to "Google Vision (cloud OCR)",
                        "trocr" to "TrOCR (open-source, English)",
                    ),
                    selected = vm.engine,
                    onSelect = { vm.engine = it },
                )
            } else {
                Text("Your notes", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                RuledEditor(value = vm.content, onValueChange = { vm.content = it }, placeholder = "Type or paste your notes…")
            }

            OutlinedTextField(
                value = vm.title,
                onValueChange = { vm.title = it },
                label = { Text("Title (optional, AI suggests one)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Dropdown(
                label = "Subject",
                options = listOf("" to "Sort automatically") + vm.subjects.map { it.id to it.name },
                selected = vm.subjectId,
                onSelect = { vm.subjectId = it },
            )

            ErrorText(vm.error)
            Button(
                onClick = {
                    vm.submit(context.contentResolver) { id ->
                        nav.navigate(Routes.note(id)) { popUpTo(Routes.ADD) { inclusive = true } }
                    }
                },
                enabled = !vm.busy,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) {
                Text(
                    when {
                        vm.busy -> "Uploading…"
                        vm.mode == "scan" -> "Read my notes"
                        else -> "Save note"
                    }
                )
            }
        }
    }
}
