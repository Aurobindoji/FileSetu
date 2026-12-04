package app.filesetu.transfer

import android.net.Uri
import kotlinx.coroutines.CompletableDeferred

enum class EndpointKind { HOTSPOT, USB, WIFI, OTHER }

data class NetEndpoint(
    val host: String,
    val iface: String,
    val kind: EndpointKind,
) {
    fun url(port: Int, https: Boolean = false): String =
        "${if (https) "https" else "http"}://$host:$port"
}

data class OutFile(
    val id: String,
    val uri: Uri,
    val name: String,
    val size: Long,
    val mime: String,
    val sourcePath: String = "",
    val stagedFilePath: String? = null,
    val transferring: Boolean = false,
    val activeStreams: Int = 0,
    val sentBytes: Long = 0L,
    val downloadedCount: Int = 0,
    val lastDownloadedAt: Long = 0L,
)

data class InFile(
    val name: String,
    val uri: Uri,
    val size: Long,
    val time: Long,
)

data class TextNote(
    val id: String,
    val text: String,
    val fromPc: Boolean,
    val time: Long,
    val sourcePath: String = "",
    val linkedOutboxId: String? = null,
)

data class IncomingProgress(
    val id: String,
    val name: String,
    val received: Long,
    val total: Long,
)

data class PendingUpload(
    val id: String,
    val name: String,
    val size: Long,
    val createdAt: Long,
    val decision: CompletableDeferred<Boolean> = CompletableDeferred(),
)

data class TransferUiState(
    val running: Boolean = false,
    val port: Int = 8080,
    val https: Boolean = false,
    val pin: String = "",
    val statusLine: String = "",
    val stagingCount: Int = 0,
    val outbox: List<OutFile> = emptyList(),
    val received: List<InFile> = emptyList(),
    val notes: List<TextNote> = emptyList(),
    val incoming: IncomingProgress? = null,
    val pendingUploads: List<PendingUpload> = emptyList(),
)
