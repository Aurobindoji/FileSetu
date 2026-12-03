package app.filesetu.core

import android.content.Context
import app.filesetu.mb.MbRepository
import app.filesetu.transfer.NetworkMonitor
import app.filesetu.transfer.TransferRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Process-scoped dependency container initialized once in [app.filesetu.FileSetuApp].
 * Keeps all repositories, background scopes, and monitors cleanly separated from Activity lifecycles.
 */
object AppContainer {
    @Volatile
    private var initialized = false

    lateinit var appContext: Context
        private set
    lateinit var appScope: CoroutineScope
        private set
    lateinit var settings: SettingsRepository
        private set
    lateinit var transfer: TransferRepository
        private set
    lateinit var mb: MbRepository
        private set
    lateinit var network: NetworkMonitor
        private set
    lateinit var sound: SoundAlerts
        private set
    lateinit var updater: AppUpdater
        private set

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            appContext = context.applicationContext
            appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            settings = SettingsRepository(appContext)
            transfer = TransferRepository(appContext, appScope)
            mb = MbRepository(appContext, appScope)
            network = NetworkMonitor(appContext)
            sound = SoundAlerts(appScope)
            updater = AppUpdater(appContext, appScope)
            initialized = true
        }
    }
}
