package app.filesetu.transfer

import kotlinx.coroutines.CompletableDeferred

enum class EndpointKind { HOTSPOT, USB, WIFI, OTHER }

data class NetEndpoint(val host: String, val iface: String, val kind: EndpointKind) {
    fun url(port: Int, https: Boolean = false): String = "${if (https) "https" else "http"}://$host:$port"
}

/** A file waiting on the phone for the PC. */
data class OutFile(
    val id: String,
    val uri: String,
    val name: String,
    /** Bytes, or 0 when the app that owns the file does not tell. */
    val size: Long,
    val mime: String,
    val sourcePath: String = "",
    /** Set for a private copy of a shared file; deleted with the row. */
    val stagedFilePath: String? = null,
    val activeStreams: Int = 0,
    val sentBytes: Long = 0,
    val downloadedCount: Int = 0,
    val lastDownloadedAt: Long = 0,
    /** The file could not be opened: moved, deleted, or the permission is gone. */
    val missing: Boolean = false,
) {
    val transferring: Boolean get() = activeStreams > 0

    fun streamStarted(from: Long): OutFile = copy(
        activeStreams = activeStreams + 1,
        // A new download starts when no stream runs; a resumed one has the bytes before [from] already.
        sentBytes = if (activeStreams == 0) from.coerceAtLeast(0) else sentBytes,
        missing = false,
    )

    /**
     * A download may come as one stream or as several parts, so it counts once: when its last
     * stream ends with the whole size delivered.
     */
    fun streamEnded(delta: Long, completed: Boolean, now: Long): OutFile {
        val left = (activeStreams - 1).coerceAtLeast(0)
        val sent = sentBytes + delta.coerceAtLeast(0)
        val done = left == 0 && if (size > 0) sent >= size else completed
        return copy(
            activeStreams = left,
            sentBytes = if (size > 0) sent.coerceAtMost(size) else sent,
            downloadedCount = downloadedCount + if (done) 1 else 0,
            lastDownloadedAt = if (done) now else lastDownloadedAt,
        )
    }
}

/** A file that came from the PC. */
data class InFile(val name: String, val uri: String, val size: Long, val time: Long)

data class TextNote(
    val id: String,
    val text: String,
    val fromPc: Boolean,
    val time: Long,
    val sourcePath: String = "",
    val linkedOutboxId: String? = null,
)

data class IncomingProgress(val name: String, val received: Long, val total: Long, val files: Int = 1)

data class UploadFile(val name: String, val size: Long)

/** One question to the user: may the PC send these files? */
class PendingUpload(val id: String, val files: List<UploadFile>, val from: String) {
    val decision = CompletableDeferred<Boolean>()
    val totalSize: Long get() = files.sumOf { it.size }
}

/** A PC that entered the PIN. */
data class PcSession(val token: String, val label: String, val ip: String, val since: Long)

data class TransferUiState(
    val running: Boolean = false,
    val starting: Boolean = false,
    val port: Int = 8080,
    val https: Boolean = false,
    /** Start of the certificate's SHA-256, to compare with the one the browser shows. */
    val fingerprint: String = "",
    val pin: String = "",
    val statusLine: String = "",
    /** Why the server is not running, if it failed. */
    val error: String = "",
    val stagingCount: Int = 0,
    val outbox: List<OutFile> = emptyList(),
    val received: List<InFile> = emptyList(),
    val notes: List<TextNote> = emptyList(),
    val incoming: IncomingProgress? = null,
    val pendingUploads: List<PendingUpload> = emptyList(),
    val pcs: List<PcSession> = emptyList(),
) {
    val busy: Boolean
        get() = incoming != null || stagingCount > 0 || pendingUploads.isNotEmpty() || outbox.any { it.transferring }
}
