package com.smartnote.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.smartnote.app.ui.SmartNoteRoot
import com.smartnote.app.ui.theme.SmartNoteTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SmartNoteTheme {
                SmartNoteRoot()
            }
        }
    }
}
