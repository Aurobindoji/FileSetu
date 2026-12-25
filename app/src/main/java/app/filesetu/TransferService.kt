package app.filesetu

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.filesetu.core.AppContainer
import app.filesetu.core.AppLang
import app.filesetu.core.trFor
import app.filesetu.transfer.Notifier
import app.filesetu.transfer.PendingUpload
import app.filesetu.transfer.ServerHost
import app.filesetu.transfer.TlsIdentity
import app.filesetu.transfer.TlsTunnel
import app.filesetu.transfer.TransferServer
import io.ktor.server.application.ApplicationCall
import io.ktor.server.engine.EmbeddedServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket

/** Keeps the web server running while the app is in the background. */
class TransferService : Service() {
    /** One running server and everything that belongs to it. */
    private class Running(val server: EmbeddedServer<*, *>, val tunnel: TlsTunnel?, val watch: Job)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var running: Running? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    private val transfer get() = AppContainer.transfer
    private val notifier get() = AppContainer.notifier

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_ACCEPT, ACTION_REFUSE -> {
                val id = intent.getStringExtra(EXTRA_ID).orEmpty()
                transfer.answer(id, intent.action == ACTION_ACCEPT)
                notifier.answered(id)
                if (!transfer.state.value.running) stopSelf(startId)
            }
            ACTION_STOP -> scope.launch { finish() }
            else -> {
                // Android wants the notification at once, before the server is ready.
                val s = transfer.state.value
                goForeground(s.pin, firstUrl())
                scope.launch {
                    if (intent?.action == ACTION_RESTART) lock.withLock { stopServer() }
                    startServer()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun goForeground(pin: String, url: String) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, Notifier.SERVER_ID, notifier.server(pin, url), type)
    }

    private fun firstUrl(): String {
        val s = transfer.state.value
        return if (s.running) AppContainer.network.endpoints.value.firstOrNull()?.url(s.port, s.https).orEmpty() else ""
    }

    // ---- start and stop, one at a time

    private suspend fun startServer() = lock.withLock {
        if (running != null) return@withLock
        transfer.serverStarting()
        val https = AppContainer.settings.current.useHttps
        var server: EmbeddedServer<*, *>? = null
        var tunnel: TlsTunnel? = null
        try {
            val port = freePort(if (https) HTTPS_PORTS else HTTP_PORTS)
            val inner = if (https) freePort(emptyList()) else port
            val host = Host { tunnel?.clientOf(it) }
            server = TransferServer(transfer, AppContainer.mb, host, webFiles()) { SystemClock.elapsedRealtime() }
                .create(inner, if (https) "127.0.0.1" else "0.0.0.0", https)
            server.start(wait = false)
            var fingerprint = ""
            if (https) {
                val id = TlsIdentity.loadOrCreate(File(filesDir, "tls/filesetu.p12"), AppContainer.network.scan().map { it.host })
                tunnel = TlsTunnel(port, inner, id.context()).also { it.start() }
                fingerprint = id.fingerprint
            }
            takeLocks()
            transfer.serverStarted(port, https, fingerprint)
            AppContainer.network.refresh()
            running = Running(server, tunnel, scope.launch { watch() })
        } catch (e: Throwable) {
            tunnel?.stop()
            runCatching { server?.stop(0, 300) }
            freeLocks()
            // The user pressed "Start": say why nothing happens.
            val lang = AppContainer.settings.current.lang
            transfer.serverStopped(trFor(lang, "सर्वर शुरू नहीं हो सका: ", "The server could not start: ") + (e.message ?: e.javaClass.simpleName))
            leave()
        }
    }

    private suspend fun stopServer() {
        val r = running ?: return
        running = null
        r.watch.cancel()
        transfer.serverStopped() // first: open questions and live connections end by themselves
        r.tunnel?.stop()
        runCatching { r.server.stop(200, 1000) }
        freeLocks()
    }

    private suspend fun finish() {
        withContext(NonCancellable) { lock.withLock { stopServer() } }
        leave()
    }

    private fun leave() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** Keeps the notification up to date (also a changed PIN) and stops an idle server. */
    private suspend fun watch() = coroutineScope {
        launch {
            combine(transfer.state, AppContainer.network.endpoints, AppContainer.settings.settings) { s, _, cfg ->
                Triple(s.pin, firstUrl(), cfg.lang)
            }.distinctUntilChanged().collect { (pin, url) -> if (pin.isNotEmpty()) notifier.showServer(pin, url) }
        }
        do {
            delay(20_000)
            transfer.uploads.expire()
        } while (transfer.state.value.busy || transfer.idleMs() < IDLE_MINUTES * 60_000L)
        scope.launch { finish() } // which also ends this
    }
    /** Android 15 ends this kind of service after six hours. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        scope.launch { finish() }
    }

    override fun onDestroy() {
        val r = running
        // The scope ends with the service, the clean-up must not.
        CoroutineScope(Dispatchers.IO).launch {
            if (r != null) lock.withLock { stopServer() }
            scope.cancel()
        }
        freeLocks()
        super.onDestroy()
    }

    // ---- small things

    private fun webFiles(): Map<String, ByteArray> {
        fun read(name: String) = assets.open("web/$name").use { it.readBytes() }
        return mapOf("/" to read("index.html")) + listOf("app.js", "styles.css", "print.js").associate { "/web/$it" to read(it) }
    }

    /** The first free port of [wanted], or any free one. */
    private fun freePort(wanted: List<Int>): Int = (wanted + 0).firstNotNullOf { p ->
        runCatching {
            val s = if (wanted.isEmpty()) ServerSocket(p, 1, InetAddress.getByName("127.0.0.1")) else ServerSocket(p)
            s.use { it.localPort }
        }.getOrNull()
    }

    private fun takeLocks() {
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FileSetu:Transfer")
            .apply { setReferenceCounted(false); acquire(6 * 3_600_000L) }
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else WifiManager.WIFI_MODE_FULL_HIGH_PERF
        wifiLock = runCatching {
            applicationContext.getSystemService(WifiManager::class.java).createWifiLock(mode, "FileSetu:Wifi")
                .apply { setReferenceCounted(false); acquire() }
        }.getOrNull()
    }

    private fun freeLocks() {
        runCatching { wakeLock?.release() }
        runCatching { wifiLock?.release() }
        wakeLock = null
        wifiLock = null
    }

    private class Host(private val behindTunnel: (Int) -> String?) : ServerHost {
        private val cfg get() = AppContainer.settings.current
        override val lang: AppLang get() = cfg.lang
        override val showMb: Boolean get() = cfg.showMbOnPc
        override val askFirst: Boolean get() = cfg.askBeforeReceiving
        override val deviceName: String =
            listOf(Build.MANUFACTURER, Build.MODEL).filter { it.isNotBlank() }.distinct().joinToString(" ").ifEmpty { "Android" }
        override val version: String = BuildConfig.VERSION_NAME
        override val idleMinutes: Int = IDLE_MINUTES
        override fun approvalWanted(req: PendingUpload) = AppContainer.notifier.ask(req)
        override fun approvalAnswered(id: String) = AppContainer.notifier.answered(id)
        override fun arrived(title: String, body: String) = AppContainer.notifier.arrived(title, body)
        override fun clientIp(call: ApplicationCall): String =
            behindTunnel(call.request.local.remotePort) ?: call.request.local.remoteAddress
    }

    companion object {
        const val ACTION_STOP = "app.filesetu.STOP"
        const val ACTION_RESTART = "app.filesetu.RESTART"
        const val ACTION_ACCEPT = "app.filesetu.ACCEPT_UPLOAD"
        const val ACTION_REFUSE = "app.filesetu.REJECT_UPLOAD"
        const val EXTRA_ID = "req_id"
        const val IDLE_MINUTES = 15
        private val HTTP_PORTS = listOf(8080, 8081, 8082, 8090, 8888)
        private val HTTPS_PORTS = listOf(8443, 8444, 8445, 8446, 8843)

        fun start(ctx: Context) = ContextCompat.startForegroundService(ctx, Intent(ctx, TransferService::class.java))

        fun restart(ctx: Context) =
            ContextCompat.startForegroundService(ctx, Intent(ctx, TransferService::class.java).setAction(ACTION_RESTART))

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, TransferService::class.java).setAction(ACTION_STOP))
        }
    }
}
