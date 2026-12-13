package com.smartnote.app.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.smartnote.app.data.LoginRequest
import com.smartnote.app.data.RegisterRequest
import com.smartnote.app.data.Session
import com.smartnote.app.data.apiCall
import com.smartnote.app.ui.components.ErrorText
import com.smartnote.app.ui.components.Muted
import com.smartnote.app.ui.components.highlighter
import com.smartnote.app.ui.theme.OnHighlighter
import kotlinx.coroutines.launch

class AuthViewModel : ViewModel() {
    var registering by mutableStateOf(false)
    var name by mutableStateOf("")
    var email by mutableStateOf("")
    var password by mutableStateOf("")
    var server by mutableStateOf(Session.serverUrl)
    var showServer by mutableStateOf(false)
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun submit() {
        if (email.isBlank() || password.isBlank() || (registering && name.isBlank())) {
            error = "Fill in every field."
            return
        }
        busy = true
        error = null
        Session.setServerUrl(server)
        viewModelScope.launch {
            val result = apiCall {
                if (registering) register(RegisterRequest(name.trim(), email.trim(), password))
                else login(LoginRequest(email.trim(), password))
            }
            result
                .onSuccess { Session.signIn(it.token, it.user.name) }
                .onFailure { error = it.message }
            busy = false
        }
    }
}

@Composable
fun AuthScreen(vm: AuthViewModel = viewModel()) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                "SmartNote",
                style = MaterialTheme.typography.titleLarge,
                color = OnHighlighter,
                modifier = Modifier.highlighter().padding(horizontal = 6.dp),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Your handwritten notes, searchable and ready to revise.",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Muted("Photograph a page. SmartNote reads your handwriting in English or Arabic, files it under the right subject, and turns it into summaries, quizzes and answers with sources.")
            Spacer(Modifier.height(8.dp))

            Text(
                if (vm.registering) "Create your account" else "Sign in",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            if (vm.registering) {
                OutlinedTextField(vm.name, { vm.name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            OutlinedTextField(
                vm.email, { vm.email = it }, label = { Text("Email") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                vm.password, { vm.password = it },
                label = { Text(if (vm.registering) "Password (8+ characters)" else "Password") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            ErrorText(vm.error)
            Button(
                onClick = vm::submit,
                enabled = !vm.busy,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
            ) {
                Text(if (vm.busy) "One moment…" else if (vm.registering) "Create account" else "Sign in")
            }
            TextButton(onClick = { vm.registering = !vm.registering }, modifier = Modifier.fillMaxWidth()) {
                Text(if (vm.registering) "Already have an account? Sign in" else "New here? Create an account")
            }

            TextButton(onClick = { vm.showServer = !vm.showServer }) {
                Text("Server: ${vm.server}")
            }
            if (vm.showServer) {
                OutlinedTextField(
                    vm.server, { vm.server = it },
                    label = { Text("Backend address") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                Muted("Emulator: http://10.0.2.2:4000. Real phone: http://<your computer's Wi-Fi IP>:4000, on the same Wi-Fi.")
            }
        }
    }
}
