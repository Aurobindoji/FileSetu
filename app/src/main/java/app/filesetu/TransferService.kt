package app.filesetu

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import app.filesetu.core.AppContainer
import app.filesetu.transfer.Notifier
import app.filesetu.transfer.TransferServer
import io.ktor.server.engine.EmbeddedServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.ServerSocket

class TransferService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lifecycleLock = Mutex()

    @Volatile
    private var server: EmbeddedServer<*, *>? = null
    private var idleJob: Job? = null
    private var notifJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        AppContainer.init(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                serviceScope.launch {
                    stopServerInternal()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
                return START_NOT_STICKY
            }
            ACTION_ACCEPT_UPLOAD -> {
                val reqId = intent.getStringExtra(EXTRA_REQ_ID)
                if (!reqId.isNullOrBlank()) {
                    AppContainer.transfer.resolveUploadApproval(reqId, accept = true)
                    Notifier.cancelIncomingApproval(this, reqId)
                }
                if (server == null) stopSelf()
                return START_NOT_STICKY
            }
            ACTION_REJECT_UPLOAD -> {
                val reqId = intent.getStringExtra(EXTRA_REQ_ID)
                if (!reqId.isNullOrBlank()) {
                    AppContainer.transfer.resolveUploadApproval(reqId, accept = false)
                    Notifier.cancelIncomingApproval(this, reqId)
                }
                if (server == null) stopSelf()
                return START_NOT_STICKY
            }
        }

        // Start foreground immediately on main thread (Android 12+ requirement)
        val initialPin = AppContainer.transfer.state.value.pin.ifBlank { "...." }
        val initialUrl = firstUrl(AppContainer.transfer.state.value.port)
        goForeground(initialPin, initialUrl)

        serviceScope.launch {
            startServerInternal()
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        serviceScope.launch {
            stopServerInternal()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        val srv = server
        server = null
        idleJob?.cancel()
        notifJob?.cancel()
        releaseLocks()
        AppContainer.transfer.onServerStopped()
        if (srv != null) {
            Thread { runCatching { srv.stop(300, 1000) } }.start()
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private suspend fun startServerInternal() = lifecycleLock.withLock {
        if (server != null) return@withLock

        acquireLocks()
        AppContainer.network.refresh()
        val port = pickFreePort()
        AppContainer.transfer.onServerStarted(port)

        val engine = TransferServer(
            ctx = applicationContext,
            settingsRepo = AppContainer.settings,
            transferRepo = AppContainer.transfer,
            mbRepo = AppContainer.mb,
            idleMinutes = IDLE_MINUTES,
        ).start(port)

        try {
            engine.start(wait = false)
            server = engine
        } catch (_: Throwable) {
            runCatching { engine.stop(200, 500) }
            AppContainer.transfer.onServerStopped()
            releaseLocks()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return@withLock
        }

        val pin = AppContainer.transfer.state.value.pin
        Notifier.updateOngoing(this, pin, firstUrl(port), AppContainer.settings.current.lang)

        // Keep ongoing notification live-updated when network interface or language changes
        notifJob?.cancel()
        notifJob = serviceScope.launch {
            combine(
                AppContainer.network.endpoints,
                AppContainer.settings.settings,
            ) { endpoints, cfg ->
                val url = endpoints.firstOrNull()?.url(port) ?: ""
                url to cfg.lang
            }.collect { (url, lang) ->
                if (server != null) {
                    Notifier.updateOngoing(this@TransferService, pin, url, lang)
                }
            }
        }

        // Accurate 15-minute idle auto-stop (SSE keepalives and passive reads do not reset lastActivityMs)
        idleJob?.cancel()
        idleJob = serviceScope.launch {
            while (isActive && server != null) {
                delay(30_000L)
                val s = AppContainer.transfer.state.value
                val busy = s.incoming != null ||
                    s.pendingUploads.isNotEmpty() ||
                    s.outbox.any { it.transferring }
                if (!busy && System.currentTimeMillis() - AppContainer.transfer.lastActivityMs >= IDLE_MS) {
                    stopServerInternal()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    break
                }
            }
        }
    }

    private suspend fun stopServerInternal() = lifecycleLock.withLock {
        idleJob?.cancel()
        idleJob = null
        notifJob?.cancel()
        notifJob = null
        val srv = server
        server = null
        if (srv != null) {
            runCatching { srv.stop(300, 1000) }
        }
        releaseLocks()
        AppContainer.transfer.onServerStopped()
    }

    private fun goForeground(pin: String, url: String) {
        val notif = Notifier.ongoing(this, pin, url, AppContainer.settings.current.lang)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(Notifier.ONGOING_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(Notifier.ONGOING_ID, notif)
        }
    }

    private fun firstUrl(port: Int): String =
        AppContainer.network.endpoints.value.firstOrNull()?.url(port) ?: ""

    private fun pickFreePort(): Int {
        for (p in PREFERRED_PORTS) {
            if (isPortAvailable(p)) return p
        }
        return runCatching { ServerSocket(0).use { it.localPort } }.getOrDefault(8080)
    }

    private fun isPortAvailable(port: Int): Boolean =
        runCatching { ServerSocket(port).use { true } }.getOrDefault(false)

    private fun acquireLocks() {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (wakeLock == null && pm != null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FileSetu:Transfer").apply {
                    setReferenceCounted(false)
                    acquire(6 * 60 * 60 * 1000L)
                }
            }
        }
        runCatching {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (wifiLock == null && wm != null) {
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm.createWifiLock(mode, "FileSetu:Wifi").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        }
    }

    private fun releaseLocks() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        wifiLock = null
    }

    companion object {
        const val ACTION_STOP = "app.filesetu.STOP"
        const val ACTION_ACCEPT_UPLOAD = "app.filesetu.ACCEPT_UPLOAD"
        const val ACTION_REJECT_UPLOAD = "app.filesetu.REJECT_UPLOAD"
        const val EXTRA_REQ_ID = "req_id"

        const val IDLE_MINUTES = 15
        private const val IDLE_MS = IDLE_MINUTES * 60_000L
        private val PREFERRED_PORTS = listOf(8080, 8081, 8082, 8090, 8888)

        fun start(ctx: Context) {
            ContextCompat.startForegroundService(ctx, Intent(ctx, TransferService::class.java))
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, TransferService::class.java).setAction(ACTION_STOP))
        }
    }
}
