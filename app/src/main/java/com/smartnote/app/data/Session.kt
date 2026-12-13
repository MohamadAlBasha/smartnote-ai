package com.smartnote.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Stores the sign-in token and the backend address on the device. */
object Session {
    /** 10.0.2.2 is how the Android emulator reaches "localhost" on your computer. */
    const val DEFAULT_SERVER = "http://10.0.2.2:4000"

    private lateinit var prefs: SharedPreferences
    private val _token = MutableStateFlow<String?>(null)
    val token: StateFlow<String?> = _token.asStateFlow()

    fun init(context: Context) {
        prefs = context.getSharedPreferences("smartnote", Context.MODE_PRIVATE)
        _token.value = prefs.getString("token", null)
    }

    val serverUrl: String
        get() = prefs.getString("server", DEFAULT_SERVER) ?: DEFAULT_SERVER

    val userName: String
        get() = prefs.getString("name", "") ?: ""

    fun setServerUrl(url: String) {
        var clean = url.trim().trimEnd('/')
        if (clean.isNotEmpty() && !clean.startsWith("http://") && !clean.startsWith("https://")) {
            clean = "http://$clean"
        }
        prefs.edit().putString("server", clean.ifEmpty { DEFAULT_SERVER }).apply()
    }

    fun signIn(token: String, name: String) {
        prefs.edit().putString("token", token).putString("name", name).apply()
        _token.value = token
    }

    fun signOut() {
        prefs.edit().remove("token").remove("name").apply()
        _token.value = null
    }

    /** Uploaded pages come back as "/uploads/..." paths on local storage. */
    fun fileUrl(path: String?): String? = when {
        path == null -> null
        path.startsWith("/") -> serverUrl + path
        else -> path
    }
}
