package com.jarvis.assistant

import android.app.Application
import com.jarvis.assistant.di.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class JarvisApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(applicationContext)
        appScope.launch {
            val prefs = container.preferencesRepository.getCurrentPreferences()
            container.notificationHelper.ensureChannels(prefs)
            container.backgroundWorkManager.ensurePeriodicWorkersScheduled(prefs.backgroundWorkersEnabled)
        }
    }
}
