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
import app.filesetu.transfer.HttpsTunnelServer
import app.filesetu.transfer.LocalTls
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
import java.net.InetAddress
import java.net.ServerSocket

class TransferService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lifecycleLock = Mutex()

    @Volatile
    private var server: EmbeddedServer<*, *>? = null
    @Volatile
    private var tlsTunnel: HttpsTunnelServer? = null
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
            ACTION_RESTART -> {
                val wantHttps = AppContainer.settings.current.useHttps
                val initialPin = AppContainer.transfer.state.value.pin.ifBlank { "...." }
                val initialUrl = firstUrl(AppContainer.transfer.state.value.port, wantHttps)
                goForeground(initialPin, initialUrl)
                serviceScope.launch {
                    stopServerInternal()
                    startServerInternal()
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
        val wantHttps = AppContainer.settings.current.useHttps
        val initialPin = AppContainer.transfer.state.value.pin.ifBlank { "...." }
        val initialUrl = firstUrl(AppContainer.transfer.state.value.port, wantHttps)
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
        val tun = tlsTunnel
        tlsTunnel = null
        idleJob?.cancel()
        notifJob?.cancel()
        releaseLocks()
        AppContainer.transfer.onServerStopped()
        runCatching { tun?.stop() }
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
        val useHttps = AppContainer.settings.current.useHttps
        val publicPort = pickFreePort(if (useHttps) PREFERRED_HTTPS_PORTS else PREFERRED_PORTS)
        val bindHost = if (useHttps) "127.0.0.1" else "0.0.0.0"
        val ktorPort = if (useHttps) pickFreeLoopbackPort() else publicPort

        val engine = TransferServer(
            ctx = applicationContext,
            settingsRepo = AppContainer.settings,
            transferRepo = AppContainer.transfer,
            mbRepo = AppContainer.mb,
            idleMinutes = IDLE_MINUTES,
        ).start(port = ktorPort, host = bindHost, secureCookie = useHttps)

        try {
            engine.start(wait = false)
            if (useHttps) {
                val ips = AppContainer.network.endpoints.value.map { it.host }
                val tls = LocalTls.createSelfSignedTls(ips)
                val tun = HttpsTunnelServer(
                    publicPort = publicPort,
                    internalPort = ktorPort,
                    sslContext = tls.sslContext,
                )
                tun.start()
                tlsTunnel = tun
            }
            server = engine
            AppContainer.transfer.onServerStarted(publicPort, https = useHttps)
        } catch (_: Throwable) {
            runCatching { tlsTunnel?.stop() }
            tlsTunnel = null
            runCatching { engine.stop(200, 500) }
            AppContainer.transfer.onServerStopped()
            releaseLocks()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return@withLock
        }

        val pin = AppContainer.transfer.state.value.pin
        Notifier.updateOngoing(this, pin, firstUrl(publicPort, useHttps), AppContainer.settings.current.lang)

        // Keep ongoing notification live-updated when network interface or language changes
        notifJob?.cancel()
        notifJob = serviceScope.launch {
            combine(
                AppContainer.network.endpoints,
                AppContainer.settings.settings,
            ) { endpoints, cfg ->
                val url = endpoints.firstOrNull()?.url(publicPort, useHttps) ?: ""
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
        val tun = tlsTunnel
        tlsTunnel = null
        runCatching { tun?.stop() }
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

    private fun firstUrl(port: Int, https: Boolean): String =
        AppContainer.network.endpoints.value.firstOrNull()?.url(port, https) ?: ""

    private fun pickFreePort(candidates: List<Int>): Int {
        for (p in candidates) {
            if (isPortAvailable(p)) return p
        }
        return runCatching { ServerSocket(0).use { it.localPort } }.getOrDefault(candidates.first())
    }

    private fun pickFreeLoopbackPort(): Int =
        runCatching { ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort } }.getOrDefault(18080)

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
        const val ACTION_RESTART = "app.filesetu.RESTART"
        const val ACTION_ACCEPT_UPLOAD = "app.filesetu.ACCEPT_UPLOAD"
        const val ACTION_REJECT_UPLOAD = "app.filesetu.REJECT_UPLOAD"
        const val EXTRA_REQ_ID = "req_id"

        const val IDLE_MINUTES = 15
        private const val IDLE_MS = IDLE_MINUTES * 60_000L
        private val PREFERRED_PORTS = listOf(8080, 8081, 8082, 8090, 8888)
        private val PREFERRED_HTTPS_PORTS = listOf(8443, 8444, 8445, 8446, 8843)

        fun start(ctx: Context) {
            ContextCompat.startForegroundService(ctx, Intent(ctx, TransferService::class.java))
        }

        fun restart(ctx: Context) {
            ContextCompat.startForegroundService(ctx, Intent(ctx, TransferService::class.java).setAction(ACTION_RESTART))
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, TransferService::class.java).setAction(ACTION_STOP))
        }
    }
}
