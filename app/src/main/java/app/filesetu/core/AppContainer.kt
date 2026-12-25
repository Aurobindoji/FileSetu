package app.filesetu.core

import android.content.Context
import android.os.SystemClock
import app.filesetu.mb.MbRepository
import app.filesetu.mb.Pictures
import app.filesetu.transfer.AndroidFiles
import app.filesetu.transfer.NetworkMonitor
import app.filesetu.transfer.Notifier
import app.filesetu.transfer.TextStore
import app.filesetu.transfer.TransferRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

/** Everything that lives as long as the app's process. Made once, in [app.filesetu.FileSetuApp]. */
object AppContainer {
    lateinit var context: Context private set
    lateinit var settings: SettingsRepository private set
    lateinit var transfer: TransferRepository private set
    lateinit var mb: MbRepository private set
    lateinit var network: NetworkMonitor private set
    lateinit var notifier: Notifier private set
    lateinit var sound: SoundAlerts private set
    lateinit var updater: AppUpdater private set

    fun init(app: Context) {
        context = app
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val uptime = { SystemClock.elapsedRealtime() }
        settings = SettingsRepository(app)
        val prefs = app.getSharedPreferences(SettingsRepository.PREFS, Context.MODE_PRIVATE)
        transfer = TransferRepository(AndroidFiles(app), object : TextStore {
            override fun read(): String? = prefs.getString("history", null)
            override fun write(text: String) = prefs.edit().putString("history", text).apply()
        }, scope, uptime)
        mb = MbRepository(File(app.filesDir, "mb"), File(app.cacheDir, "mb_camera"), scope, uptime, Pictures::shrink)
        network = NetworkMonitor(app, scope)
        notifier = Notifier(app) { settings.current.lang }
        sound = SoundAlerts(scope)
        updater = AppUpdater(app, prefs, scope)
    }
}
