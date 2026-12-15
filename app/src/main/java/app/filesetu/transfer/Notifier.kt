package app.filesetu.transfer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import app.filesetu.MainActivity
import app.filesetu.TransferService
import app.filesetu.core.AppLang
import app.filesetu.core.Formatters
import app.filesetu.core.trFor
import java.util.concurrent.atomic.AtomicInteger

object Notifier {
    const val CH_TRANSFER = "transfer"
    const val CH_RECEIVED = "received"
    const val CH_INCOMING_REQ = "incoming_req"
    const val ONGOING_ID = 1

    private val arrivalCounter = AtomicInteger(100)

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CH_TRANSFER, "FileSetu Server", NotificationManager.IMPORTANCE_LOW)
                .apply { setShowBadge(false) }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_RECEIVED, "Files & Notes", NotificationManager.IMPORTANCE_DEFAULT)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_INCOMING_REQ, "Incoming File Approval", NotificationManager.IMPORTANCE_HIGH)
                .apply {
                    enableVibration(true)
                    setShowBadge(true)
                }
        )
    }

    fun ongoing(ctx: Context, pin: String, url: String, lang: AppLang): Notification {
        ensureChannels(ctx)
        val openPi = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopPi = PendingIntent.getService(
            ctx, 1,
            Intent(ctx, TransferService::class.java).setAction(TransferService.ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = trFor(lang, "FileSetu चालू है — PIN: $pin", "FileSetu running — PIN: $pin")
        val text = url.ifBlank { trFor(lang, "Wi-Fi या Hotspot से जुड़ें", "Connect to Wi-Fi or Hotspot") }
        val stopLabel = trFor(lang, "बंद करें", "Stop")

        return NotificationCompat.Builder(ctx, CH_TRANSFER)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPi)
            .addAction(0, stopLabel, stopPi)
            // On the lock screen show it without the PIN (the PIN is the only key to the files).
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(ctx, CH_TRANSFER)
                    .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                    .setContentTitle(trFor(lang, "FileSetu चालू है", "FileSetu running"))
                    .setOngoing(true)
                    .build()
            )
            .build()
    }

    fun updateOngoing(ctx: Context, pin: String, url: String, lang: AppLang) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.notify(ONGOING_ID, ongoing(ctx, pin, url, lang))
    }

    fun incomingApproval(ctx: Context, req: PendingUpload, lang: AppLang) {
        ensureChannels(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val nid = requestNotificationId(req.id)

        val openPi = PendingIntent.getActivity(
            ctx, nid,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val acceptPi = PendingIntent.getService(
            ctx, nid + 1,
            Intent(ctx, TransferService::class.java)
                .setAction(TransferService.ACTION_ACCEPT_UPLOAD)
                .putExtra(TransferService.EXTRA_REQ_ID, req.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val rejectPi = PendingIntent.getService(
            ctx, nid + 2,
            Intent(ctx, TransferService::class.java)
                .setAction(TransferService.ACTION_REJECT_UPLOAD)
                .putExtra(TransferService.EXTRA_REQ_ID, req.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val sizeTxt = if (req.size > 0) Formatters.formatBytes(req.size) else ""
        val title = trFor(lang, "📥 PC से फ़ाइल आ रही है", "📥 File incoming from PC")
        val body = trFor(
            lang,
            "${req.name}${if (sizeTxt.isNotEmpty()) " ($sizeTxt)" else ""} — स्वीकार करें या अस्वीकार?",
            "${req.name}${if (sizeTxt.isNotEmpty()) " ($sizeTxt)" else ""} — Accept or Reject?",
        )

        val notif = NotificationCompat.Builder(ctx, CH_INCOMING_REQ)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(openPi)
            .addAction(0, trFor(lang, "✓ स्वीकार करें", "✓ Accept"), acceptPi)
            .addAction(0, trFor(lang, "✕ अस्वीकार", "✕ Reject"), rejectPi)
            .build()

        runCatching { nm.notify(nid, notif) }
    }

    fun cancelIncomingApproval(ctx: Context, reqId: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.cancel(requestNotificationId(reqId))
    }

    fun arrived(ctx: Context, title: String, body: String) {
        ensureChannels(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val openPi = PendingIntent.getActivity(
            ctx, 2,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notif = NotificationCompat.Builder(ctx, CH_RECEIVED)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .build()
        val id = 100 + (arrivalCounter.getAndIncrement() % 50)
        runCatching { nm.notify(id, notif) }
    }

    private fun requestNotificationId(reqId: String): Int =
        300 + (reqId.hashCode() and 0x7FFF) % 500
}
