package com.example.paperpilot

import android.app.Application
import android.util.Log
import com.example.paperpilot.engine.PdfEngineCore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Crash-resilient Application class for Mr PaperPilot.
 * Keeps cold launch minimal and initializes PDFBox resources safely off the main thread.
 */
class PaperPilotApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            runCatching {
                PdfEngineCore.ensureInitialized(applicationContext)
            }.onFailure { err ->
                Log.w(TAG, "Deferred PDFBox resource initialization skipped: ${err.localizedMessage}")
            }
        }
    }

    companion object {
        private const val TAG = "PaperPilotApplication"
    }
}
