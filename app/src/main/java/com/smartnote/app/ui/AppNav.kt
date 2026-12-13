@file:OptIn(ExperimentalMaterial3Api::class)

package com.smartnote.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.smartnote.app.data.Session
import com.smartnote.app.ui.auth.AuthScreen
import com.smartnote.app.ui.chat.ChatListScreen
import com.smartnote.app.ui.chat.ChatScreen
import com.smartnote.app.ui.eval.EvaluationScreen
import com.smartnote.app.ui.note.NoteDetailScreen
import com.smartnote.app.ui.notes.AddNoteScreen
import com.smartnote.app.ui.notes.NotesScreen
import com.smartnote.app.ui.search.SearchScreen
import com.smartnote.app.ui.theme.Highlighter
import com.smartnote.app.ui.theme.OnHighlighter

object Routes {
    const val NOTES = "notes"
    const val SEARCH = "search"
    const val ASK = "ask"
    const val EVAL = "eval"
    const val ADD = "add"
    const val NOTE = "note/{id}?tab={tab}"
    const val CHAT = "chat/{sessionId}"
    fun note(id: String, tab: String = "text") = "note/$id?tab=$tab"
    fun chat(sessionId: String?) = "chat/${sessionId ?: "new"}"
}

/** Shows sign-in until the student has a token, then the app. */
@Composable
fun SmartNoteRoot() {
    val token by Session.token.collectAsState()
    if (token == null) AuthScreen() else MainNav()
}

@Composable
private fun MainNav() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = Routes.NOTES) {
        composable(Routes.NOTES) { NotesScreen(nav) }
        composable(Routes.SEARCH) { SearchScreen(nav) }
        composable(Routes.ASK) { ChatListScreen(nav) }
        composable(Routes.EVAL) { EvaluationScreen(nav) }
        composable(Routes.ADD) { AddNoteScreen(nav) }
        composable(
            Routes.NOTE,
            arguments = listOf(
                navArgument("id") { type = NavType.StringType },
                navArgument("tab") { type = NavType.StringType; defaultValue = "text" },
            ),
        ) { entry ->
            NoteDetailScreen(
                nav = nav,
                noteId = entry.arguments?.getString("id") ?: "",
                initialTab = entry.arguments?.getString("tab") ?: "text",
            )
        }
        composable(Routes.CHAT, arguments = listOf(navArgument("sessionId") { type = NavType.StringType })) { entry ->
            val id = entry.arguments?.getString("sessionId")
            ChatScreen(nav, sessionId = if (id == null || id == "new") null else id)
        }
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab(Routes.NOTES, "Notes", Icons.AutoMirrored.Filled.List),
    Tab(Routes.SEARCH, "Search", Icons.Filled.Search),
    Tab(Routes.ASK, "Ask", Icons.Filled.Face),
    Tab(Routes.EVAL, "Evaluation", Icons.Filled.CheckCircle),
)

@Composable
fun MainBottomBar(nav: NavController, current: String) {
    NavigationBar {
        TABS.forEach { tab ->
            NavigationBarItem(
                selected = current == tab.route,
                onClick = {
                    if (current != tab.route) {
                        nav.navigate(tab.route) {
                            popUpTo(Routes.NOTES) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                },
                icon = { Icon(tab.icon, contentDescription = null) },
                label = { Text(tab.label) },
                colors = NavigationBarItemDefaults.colors(
                    indicatorColor = Highlighter,
                    selectedIconColor = OnHighlighter,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                ),
            )
        }
    }
}

/** Overflow menu on the main tabs: who is signed in, and sign out. */
@Composable
fun AccountMenu() {
    var open by remember { mutableStateOf(false) }
    Box {
    IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Account") }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        DropdownMenuItem(
            text = { Text("Signed in as ${Session.userName.ifBlank { "student" }}") },
            onClick = {},
            enabled = false,
        )
        DropdownMenuItem(
            text = { Text("Server: ${Session.serverUrl}") },
            onClick = {},
            enabled = false,
        )
        DropdownMenuItem(
            text = { Text("Sign out") },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null) },
            onClick = { open = false; Session.signOut() },
        )
    }
    }
}
