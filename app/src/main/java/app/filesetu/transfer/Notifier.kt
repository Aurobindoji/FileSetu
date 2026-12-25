package app.filesetu.transfer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import app.filesetu.MainActivity
import app.filesetu.R
import app.filesetu.TransferService
import app.filesetu.core.AppLang
import app.filesetu.core.Formatters
import app.filesetu.core.trFor
import java.util.concurrent.atomic.AtomicInteger

class Notifier(private val ctx: Context, private val lang: () -> AppLang) {
    private val nm = ctx.getSystemService(NotificationManager::class.java)
    private val counter = AtomicInteger()

    private fun t(hi: String, en: String) = trFor(lang(), hi, en)

    init {
        fun channel(id: String, name: String, importance: Int) = nm.createNotificationChannel(NotificationChannel(id, name, importance))
        channel(SERVER, "FileSetu Server", NotificationManager.IMPORTANCE_LOW)
        channel(RECEIVED, "Files & Notes", NotificationManager.IMPORTANCE_DEFAULT)
        channel(ASK, "Incoming File Approval", NotificationManager.IMPORTANCE_HIGH)
    }

    private val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    private fun openApp() =
        PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), flags)

    private fun toService(code: Int, action: String, id: String? = null) =
        PendingIntent.getService(ctx, code, Intent(ctx, TransferService::class.java).setAction(action).putExtra(TransferService.EXTRA_ID, id), flags)

    private fun build(channel: String, title: String, text: String = "") = NotificationCompat.Builder(ctx, channel)
        .setSmallIcon(R.drawable.ic_stat_filesetu)
        .setContentTitle(title)
        .setContentText(text)
        .setContentIntent(openApp())

    /** Shown as long as the server runs. */
    fun server(pin: String, url: String): Notification {
        val name = t("FileSetu चालू है", "FileSetu is on")
        return build(SERVER, if (pin.isEmpty()) name else "$name — PIN: $pin", url.ifEmpty { t("Wi-Fi या Hotspot से जुड़ें", "Connect to Wi-Fi or hotspot") })
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .addAction(0, t("बंद करें", "Stop"), toService(1, TransferService.ACTION_STOP))
            // Without the PIN on the lock screen: it is the only key to the files.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(build(SERVER, name).build())
            .build()
    }

    fun showServer(pin: String, url: String) = post(SERVER_ID, server(pin, url))

    private fun askId(id: String) = 1000 + (id.hashCode() and 0x3FFFFF) * 3

    fun ask(req: PendingUpload) {
        val id = askId(req.id)
        val first = req.files.first().name
        val text = if (req.files.size == 1) "$first (${Formatters.bytes(req.totalSize)})" else
            t("${req.files.size} फ़ाइलें (${Formatters.bytes(req.totalSize)}): $first ...", "${req.files.size} files (${Formatters.bytes(req.totalSize)}): $first ...")
        post(id, build(ASK, t("PC फ़ाइल भेजना चाहता है", "A PC wants to send files"), text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setSubText(req.from)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setTimeoutAfter(125_000)
            .addAction(0, t("✓ स्वीकार करें", "✓ Accept"), toService(id + 1, TransferService.ACTION_ACCEPT, req.id))
            .addAction(0, t("✕ अस्वीकार", "✕ Refuse"), toService(id + 2, TransferService.ACTION_REFUSE, req.id))
            .build())
    }

    fun answered(id: String) = nm.cancel(askId(id))

    fun arrived(title: String, text: String) =
        post(100 + counter.getAndIncrement() % 20, build(RECEIVED, title, text).setAutoCancel(true).build())

    /** Without the permission for notifications this does nothing; the app shows everything too. */
    private fun post(id: Int, n: Notification) {
        runCatching { nm.notify(id, n) }
    }

    companion object {
        const val SERVER_ID = 1
        private const val SERVER = "transfer"
        private const val RECEIVED = "received"
        private const val ASK = "incoming_req"
    }
}
