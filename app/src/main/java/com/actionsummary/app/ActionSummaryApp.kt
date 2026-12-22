package com.actionsummary.app

import android.app.Application
import com.actionsummary.app.data.db.AppDatabase
import com.actionsummary.app.data.prefs.SettingsStore
import com.actionsummary.app.data.repo.DigestRepository
import com.actionsummary.app.data.repo.WebDiagnosticsStore
import com.actionsummary.app.ocr.ImageOcrScanner
import com.actionsummary.app.worker.DigestScheduler
import com.actionsummary.app.worker.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val database: AppDatabase = AppDatabase.getInstance(application)
    val settingsStore: SettingsStore = SettingsStore(application)
    val imageOcrScanner: ImageOcrScanner = ImageOcrScanner(application, settingsStore)
    val digestRepository: DigestRepository = DigestRepository(
        database = database,
        settingsStore = settingsStore,
        imageOcrScanner = imageOcrScanner
    )
    val webDiagnosticsStore: WebDiagnosticsStore = WebDiagnosticsStore()
}

class ActionSummaryApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        NotificationHelper.ensureChannels(this)
        appScope.launch {
            val settings = container.settingsStore.current()
            DigestScheduler.scheduleNextAlarm(this@ActionSummaryApp, settings.digestHour, settings.digestMinute)
        }
    }
}
