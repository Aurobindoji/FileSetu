package app.filesetu.transfer

import android.content.Context
import android.net.Uri
import app.filesetu.core.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class TransferRepository(
    private val ctx: Context,
    private val scope: CoroutineScope,
) {
    private val prefs = ctx.getSharedPreferences(SettingsRepository.PREFS_NAME, Context.MODE_PRIVATE)
    private val rng = SecureRandom()

    private val _state = MutableStateFlow(TransferUiState())
    val state: StateFlow<TransferUiState> = _state.asStateFlow()

    /** Instant SSE push channel ("state" or "mb"). */
    private val _sseEvents = MutableSharedFlow<String>(
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val sseEvents: SharedFlow<String> = _sseEvents.asSharedFlow()

    @Volatile
    var sessionToken: String = ""
        private set

    @Volatile
    var lastActivityMs: Long = System.currentTimeMillis()
        private set

    /** Concurrent-safe map of active PC -> Phone uploads. */
    private val activeIncoming = ConcurrentHashMap<String, IncomingProgress>()

    /** One-time approved upload request IDs -> expiry epoch ms. */
    private val approvedUploadIds = ConcurrentHashMap<String, Long>()

    init {
        scope.launch(Dispatchers.IO) {
            FileStorage.cleanupStagedDir(ctx)
            val history = loadHistory()
            _state.update { it.copy(received = history) }
        }
    }

    fun emitSse(event: String = "state") {
        _sseEvents.tryEmit(event)
    }

    /**
     * Only call on real user actions (login, upload, download, ZIP, notes) — NEVER on
     * passive state reads or SSE keepalives, so the 15-minute idle auto-stop works accurately!
     */
    fun touchActivity() {
        lastActivityMs = System.currentTimeMillis()
    }

    fun onServerStarted(port: Int, https: Boolean = false) {
        val pin = "%04d".format(rng.nextInt(10_000))
        sessionToken = UUID.randomUUID().toString()
        touchActivity()
        _state.update {
            it.copy(
                running = true,
                port = port,
                https = https,
                pin = pin,
                statusLine = "",
            )
        }
        emitSse("state")
    }

    /** New PIN while the server keeps running (after many wrong PINs); logged-in PCs stay logged in. */
    fun rotatePin() {
        if (!_state.value.running) return
        val pin = "%04d".format(rng.nextInt(10_000))
        _state.update { it.copy(pin = pin) }
        emitSse("state")
    }

    fun onServerStopped() {
        sessionToken = ""
        activeIncoming.clear()
        approvedUploadIds.clear()
        val pending = _state.value.pendingUploads
        pending.forEach { it.decision.complete(false) }
        _state.update {
            it.copy(
                running = false,
                https = false,
                pin = "",
                statusLine = "",
                incoming = null,
                pendingUploads = emptyList(),
            )
        }
    }

    fun setStatusLine(line: String) {
        _state.update { it.copy(statusLine = line) }
    }

    // ---- Outbox (Phone -> PC) ----

    fun stageAndAddSharedUris(
        uris: List<Uri>,
        hintMime: String?,
        linkedText: String = "",
        onDone: (Int) -> Unit = {},
    ) {
        if (uris.isEmpty()) return
        _state.update { it.copy(stagingCount = it.stagingCount + uris.size) }
        scope.launch(Dispatchers.IO) {
            val added = mutableListOf<OutFile>()
            for (u in uris) {
                added += FileStorage.stageSharedUri(ctx, u, hintMime)
            }
            val trimmedNote = linkedText.trim()
            val linkedFile = added.firstOrNull()
            val extraNote = if (trimmedNote.isNotEmpty()) {
                TextNote(
                    id = UUID.randomUUID().toString().take(8),
                    text = trimmedNote,
                    fromPc = false,
                    time = System.currentTimeMillis(),
                    sourcePath = linkedFile?.sourcePath.orEmpty(),
                    linkedOutboxId = linkedFile?.id,
                )
            } else null

            _state.update { s ->
                val existingUris = s.outbox.mapTo(HashSet()) { it.uri }
                val fresh = added.filter { existingUris.add(it.uri) }
                s.copy(
                    stagingCount = (s.stagingCount - uris.size).coerceAtLeast(0),
                    outbox = fresh + s.outbox,
                    notes = if (extraNote != null) (listOf(extraNote) + s.notes).take(MAX_NOTES) else s.notes,
                )
            }
            touchActivity()
            emitSse("state")
            onDone(added.size)
        }
    }

    fun addPickedUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            val resolved = uris.map { FileStorage.resolvePickedUri(ctx, it) }
            _state.update { s ->
                val existing = s.outbox.mapTo(HashSet()) { it.uri }
                val fresh = resolved.filter { existing.add(it.uri) }
                s.copy(outbox = fresh + s.outbox)
            }
            touchActivity()
            emitSse("state")
        }
    }

    fun removeOutbox(id: String) {
        var removedPath: String? = null
        _state.update { s ->
            removedPath = s.outbox.firstOrNull { it.id == id }?.stagedFilePath
            s.copy(outbox = s.outbox.filterNot { it.id == id })
        }
        removedPath?.let { path -> scope.launch(Dispatchers.IO) { runCatching { File(path).delete() } } }
        emitSse("state")
    }

    /** [onlyDownloaded]: the PC page's Clear removes only files already downloaded and keeps the ones still waiting. */
    fun clearOutbox(onlyDownloaded: Boolean = false) {
        val gone = _state.value.outbox.filter { !onlyDownloaded || (it.downloadedCount > 0 && !it.transferring) }
        if (gone.isEmpty()) return
        val goneIds = gone.map { it.id }.toSet()
        val paths = gone.mapNotNull { it.stagedFilePath }
        _state.update { s -> s.copy(outbox = s.outbox.filter { it.id !in goneIds }) }
        if (paths.isNotEmpty()) {
            scope.launch(Dispatchers.IO) {
                paths.forEach { runCatching { File(it).delete() } }
            }
        }
        emitSse("state")
    }

    /**
     * A download may come as one stream or as several Range streams (resume, download managers
     * with parallel parts). [OutFile.sentBytes] adds up the bytes of ALL streams of one download;
     * a new download starts when no stream is active (a resume from [startOffset] counts the
     * bytes before it as already received). It counts as downloaded once, when its last stream
     * ends with the whole size delivered.
     */
    fun onOutboxStreamStart(id: String, startOffset: Long = 0L) {
        touchActivity()
        _state.update { s ->
            s.copy(outbox = s.outbox.map {
                if (it.id == id) it.copy(
                    activeStreams = it.activeStreams + 1,
                    transferring = true,
                    sentBytes = if (it.activeStreams == 0) startOffset.coerceAtLeast(0L) else it.sentBytes,
                ) else it
            })
        }
        emitSse("state")
    }

    fun onOutboxStreamProgress(id: String, deltaBytes: Long) {
        if (deltaBytes <= 0L) return
        touchActivity()
        _state.update { s ->
            s.copy(outbox = s.outbox.map {
                if (it.id == id) it.copy(transferring = true, sentBytes = it.sentBytes + deltaBytes) else it
            })
        }
        emitSse("state")
    }

    fun onOutboxStreamEnd(id: String, completed: Boolean, deltaBytes: Long) {
        touchActivity()
        val now = System.currentTimeMillis()
        _state.update { s ->
            s.copy(outbox = s.outbox.map {
                if (it.id != id) it else outboxAfterStreamEnd(it, completed, deltaBytes, now)
            })
        }
        emitSse("state")
    }

    // ---- Incoming Uploads & Approval (PC -> Phone) ----

    fun requestUploadApproval(name: String, size: Long): PendingUpload {
        val req = PendingUpload(
            id = UUID.randomUUID().toString().take(10),
            name = name,
            size = size,
            createdAt = System.currentTimeMillis(),
        )
        _state.update { it.copy(pendingUploads = it.pendingUploads + req) }
        return req
    }

    fun resolveUploadApproval(id: String, accept: Boolean) {
        val req = _state.value.pendingUploads.firstOrNull { it.id == id }
        _state.update { it.copy(pendingUploads = it.pendingUploads.filterNot { p -> p.id == id }) }
        if (accept) {
            pruneExpiredApprovals()
            approvedUploadIds[id] = System.currentTimeMillis() + APPROVAL_TTL_MS
            touchActivity()
        }
        req?.decision?.complete(accept)
    }

    fun cancelUploadApproval(id: String) {
        val req = _state.value.pendingUploads.firstOrNull { it.id == id }
        _state.update { it.copy(pendingUploads = it.pendingUploads.filterNot { p -> p.id == id }) }
        req?.decision?.complete(false)
    }

    fun consumeApproval(reqId: String?): Boolean {
        if (reqId.isNullOrBlank()) return false
        pruneExpiredApprovals()
        val exp = approvedUploadIds.remove(reqId) ?: return false
        return exp >= System.currentTimeMillis()
    }

    private fun pruneExpiredApprovals() {
        val now = System.currentTimeMillis()
        approvedUploadIds.entries.removeIf { it.value < now }
    }

    fun startIncoming(name: String, total: Long): String {
        val id = UUID.randomUUID().toString().take(8)
        activeIncoming[id] = IncomingProgress(id, name, 0L, total)
        publishIncomingSnapshot()
        return id
    }

    fun updateIncoming(id: String, received: Long) {
        touchActivity()
        activeIncoming.computeIfPresent(id) { _, cur -> cur.copy(received = received) }
        publishIncomingSnapshot()
    }

    fun endIncoming(id: String) {
        activeIncoming.remove(id)
        publishIncomingSnapshot()
    }

    private fun publishIncomingSnapshot() {
        val values = activeIncoming.values.toList()
        val snap = when {
            values.isEmpty() -> null
            values.size == 1 -> values.first()
            else -> IncomingProgress(
                id = "multi",
                name = "${values.first().name} (+${values.size - 1})",
                received = values.sumOf { it.received },
                total = values.sumOf { it.total.coerceAtLeast(0L) },
            )
        }
        _state.update { it.copy(incoming = snap) }
        emitSse("state")
    }

    fun addReceived(file: InFile) {
        touchActivity()
        var snapshot: List<InFile> = emptyList()
        _state.update { s ->
            snapshot = (listOf(file) + s.received).take(MAX_HISTORY)
            s.copy(received = snapshot)
        }
        scope.launch(Dispatchers.IO) { saveHistory(snapshot) }
        emitSse("state")
    }

    fun clearReceived() {
        _state.update { it.copy(received = emptyList()) }
        scope.launch(Dispatchers.IO) { saveHistory(emptyList()) }
        emitSse("state")
    }

    // ---- Two-Way Text / Link Notes ----

    fun addNote(text: String, fromPc: Boolean): TextNote? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        touchActivity()
        val note = TextNote(
            id = UUID.randomUUID().toString().take(8),
            text = trimmed,
            fromPc = fromPc,
            time = System.currentTimeMillis(),
        )
        _state.update { s -> s.copy(notes = (listOf(note) + s.notes).take(MAX_NOTES)) }
        emitSse("state")
        return note
    }

    fun deleteNote(id: String) {
        touchActivity()
        _state.update { s -> s.copy(notes = s.notes.filterNot { it.id == id }) }
        emitSse("state")
    }

    fun clearNotes() {
        touchActivity()
        _state.update { it.copy(notes = emptyList()) }
        emitSse("state")
    }

    // ---- History Persistence (Compatible with existing "history" SharedPreferences JSON) ----

    private fun loadHistory(): List<InFile> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        val out = mutableListOf<InFile>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                runCatching {
                    val o = arr.getJSONObject(i)
                    out += InFile(
                        name = o.getString("name"),
                        uri = Uri.parse(o.getString("uri")),
                        size = o.getLong("size"),
                        time = o.getLong("time"),
                    )
                }
            }
        }
        return out
    }

    private fun saveHistory(list: List<InFile>) {
        val arr = JSONArray()
        for (f in list) {
            arr.put(
                JSONObject()
                    .put("name", f.name)
                    .put("uri", f.uri.toString())
                    .put("size", f.size)
                    .put("time", f.time)
            )
        }
        prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    companion object {
        /** (streams left, bytes so far, counts as one finished download) after one stream ends */
        internal fun streamEnd(size: Long, activeStreams: Int, sentBytes: Long, deltaBytes: Long, completed: Boolean): Triple<Int, Long, Boolean> {
            val left = (activeStreams - 1).coerceAtLeast(0)
            val sent = sentBytes + deltaBytes.coerceAtLeast(0L)
            val whole = if (size > 0L) sent >= size else completed
            return Triple(left, if (size > 0L) sent.coerceAtMost(size) else sent, left == 0 && whole)
        }

        internal fun outboxAfterStreamEnd(f: OutFile, completed: Boolean, deltaBytes: Long, now: Long): OutFile {
            val (left, sent, done) = streamEnd(f.size, f.activeStreams, f.sentBytes, deltaBytes, completed)
            return f.copy(
                activeStreams = left,
                transferring = left > 0,
                sentBytes = sent,
                downloadedCount = if (done) f.downloadedCount + 1 else f.downloadedCount,
                lastDownloadedAt = if (done) now else f.lastDownloadedAt,
            )
        }

        private const val KEY_HISTORY = "history"
        private const val MAX_HISTORY = 200
        private const val MAX_NOTES = 50
        private const val APPROVAL_TTL_MS = 5 * 60_000L
    }
}
