package com.ovio.transcription

import android.app.Application
import android.util.Log

class OvioApp : Application() {
    companion object {
        private const val TAG = "OvioApp"
    }

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "Ovio Transcription App initialized")
    }
}

