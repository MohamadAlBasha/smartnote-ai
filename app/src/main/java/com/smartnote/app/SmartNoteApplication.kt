package com.smartnote.app

import android.app.Application
import com.smartnote.app.data.Session

class SmartNoteApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Session.init(this)
    }
}
