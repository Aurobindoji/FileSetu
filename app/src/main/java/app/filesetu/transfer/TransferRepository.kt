package app.filesetu.transfer

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.security.SecureRandom
import java.util.UUID

/** The phone's files, as the server needs them. The app's version is `AndroidFiles`. */
interface FileAccess {
    /** The file at [uri] from byte [offset] on, or null when it cannot be opened. */
    fun open(uri: String, offset: Long): InputStream?
    fun newSink(name: String): Sink
    fun freeBytes(): Long

    /** The row is gone: delete its private copy, give back the permission. */
    fun release(file: OutFile)

    /** Files that other apps shared, copied so that they stay readable. */
    fun stage(uri: String, mimeHint: String?): OutFile
    fun describe(uri: String): OutFile
    fun clearStaged()
}

/** A place for one small text, e.g. a preference. */
interface TextStore {
    fun read(): String?
    fun write(text: String)
}

/** Everything about transfers that the screens, the notifications and the PC page show. */
class TransferRepository(
    private val files: FileAccess,
    private val history: TextStore,
    private val scope: CoroutineScope,
    /** Runs on while the phone sleeps and does not jump when the clock is set. */
    private val uptime: () -> Long,
) {
    private val rng = SecureRandom()
    private val _state = MutableStateFlow(TransferUiState())
    val state: StateFlow<TransferUiState> = _state.asStateFlow()

    private val _changes = MutableSharedFlow<Unit>(extraBufferCapacity = 32, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Tells the PC pages that there is something new. */
    val changes: SharedFlow<Unit> = _changes.asSharedFlow()

    val uploads = UploadDesk(files::newSink, uptime) { publishIncoming() }

    @Volatile
    private var lastActivity = uptime()

    /** Old private copies must be gone before new ones are made in the same folder. */
    private val ready = scope.launch(start = CoroutineStart.DEFAULT) {
        files.clearStaged()
        val old = readHistory()
        _state.update { it.copy(received = it.received + old) }
    }

    private fun change(f: (TransferUiState) -> TransferUiState) {
        _state.update(f)
        _changes.tryEmit(Unit)
    }

    /** For settings that the PC page shows too. */
    fun poke() {
        _changes.tryEmit(Unit)
    }

    private fun newId() = UUID.randomUUID().toString().take(8)

    // ---- server

    /** Only for what the user does, never for a page that just listens: the idle stop counts from here. */
    fun touch() {
        lastActivity = uptime()
    }

    fun idleMs(): Long = uptime() - lastActivity

    fun serverStarting() = change { it.copy(starting = true, error = "") }

    fun serverStarted(port: Int, https: Boolean, fingerprint: String) {
        touch()
        change {
            it.copy(
                running = true, starting = false, port = port, https = https, fingerprint = fingerprint,
                pin = PinGuard.newPin(rng), statusLine = "", error = "", pcs = emptyList(),
            )
        }
    }

    suspend fun serverStopped(error: String = "") {
        uploads.clear()
        val before = _state.getAndUpdate {
            it.copy(
                running = false, starting = false, https = false, fingerprint = "", pin = "", statusLine = "",
                error = error, incoming = null, pendingUploads = emptyList(), pcs = emptyList(),
            )
        }
        before.pendingUploads.forEach { it.decision.complete(false) }
        _changes.tryEmit(Unit)
    }

    /** After many wrong PINs. PCs that are connected stay connected. */
    fun rotatePin() = change { if (it.running) it.copy(pin = PinGuard.newPin(rng)) else it }

    fun login(label: String, ip: String): String {
        val token = ByteArray(24).also(rng::nextBytes).joinToString("") { "%02x".format(it) }
        touch()
        // The oldest go first: a page that logs in again and again must not fill the list.
        change { it.copy(pcs = (it.pcs + PcSession(token, label, ip, System.currentTimeMillis())).takeLast(10)) }
        return token
    }

    fun session(token: String?): PcSession? =
        token?.let { t -> _state.value.pcs.firstOrNull { PinGuard.same(it.token, t) } }

    /** Every PC has to enter the (new) PIN again. */
    fun disconnectAll() {
        scope.launch { uploads.clear() }
        change { it.copy(pcs = emptyList(), pin = if (it.running) PinGuard.newPin(rng) else "") }
    }

    fun status(line: String) = change { it.copy(statusLine = line) }

    // ---- phone -> PC

    fun addShared(uris: List<String>, mimeHint: String?, text: String = "") {
        if (uris.isEmpty()) return
        change { it.copy(stagingCount = it.stagingCount + uris.size) }
        scope.launch {
            ready.join()
            val linked = text.trim()
            uris.forEachIndexed { i, uri ->
                // One by one: with many large files the first ones are ready for the PC early.
                val file = runCatching { files.stage(uri, mimeHint) }.getOrNull()
                change { s ->
                    val note = if (i == 0 && linked.isNotEmpty()) {
                        TextNote(newId(), linked, false, System.currentTimeMillis(), file?.sourcePath.orEmpty(), file?.id)
                    } else null
                    s.copy(
                        stagingCount = (s.stagingCount - 1).coerceAtLeast(0),
                        outbox = listOfNotNull(file) + s.outbox,
                        notes = (listOfNotNull(note) + s.notes).take(MAX_NOTES),
                    )
                }
                touch()
            }
        }
    }

    fun addPicked(uris: List<String>) {
        scope.launch {
            val picked = uris.map { files.describe(it) }
            touch()
            change { s ->
                val have = s.outbox.mapTo(HashSet()) { it.uri }
                s.copy(outbox = picked.filter { have.add(it.uri) } + s.outbox)
            }
        }
    }

    fun removeOutbox(id: String) = dropOutbox { it.id == id }

    /** The PC page's "Clear" keeps the files that are still waiting. */
    fun clearOutbox(onlyDownloaded: Boolean = false) =
        dropOutbox { !onlyDownloaded || (it.downloadedCount > 0 && !it.transferring) }

    private fun dropOutbox(which: (OutFile) -> Boolean) {
        val before = _state.getAndUpdate { s -> s.copy(outbox = s.outbox.filterNot(which)) }
        _changes.tryEmit(Unit)
        val gone = before.outbox.filter(which)
        if (gone.isNotEmpty()) scope.launch { gone.forEach { runCatching { files.release(it) } } }
    }

    private fun changeFile(id: String, f: (OutFile) -> OutFile) {
        touch()
        change { s -> s.copy(outbox = s.outbox.map { if (it.id == id) f(it) else it }) }
    }

    fun streamStarted(id: String, from: Long) = changeFile(id) { it.streamStarted(from) }
    fun streamMoved(id: String, delta: Long) = changeFile(id) { it.copy(sentBytes = it.sentBytes + delta) }
    fun streamEnded(id: String, delta: Long, completed: Boolean) =
        changeFile(id) { it.streamEnded(delta, completed, System.currentTimeMillis()) }

    fun markMissing(id: String) = changeFile(id) { it.copy(missing = true) }

    // ---- PC -> phone

    fun askUser(files: List<UploadFile>, from: String): PendingUpload {
        touch()
        val req = PendingUpload(newId(), files, from)
        change { it.copy(pendingUploads = it.pendingUploads + req) }
        return req
    }

    fun answer(id: String, accept: Boolean) {
        val req = _state.value.pendingUploads.firstOrNull { it.id == id } ?: return
        change { s -> s.copy(pendingUploads = s.pendingUploads.filterNot { it.id == id }) }
        if (accept) touch()
        req.decision.complete(accept)
    }

    private fun publishIncoming() {
        val now = uploads.progress()
        if (now != null) touch()
        change { it.copy(incoming = now) }
    }

    fun addReceived(file: InFile) {
        touch()
        change { it.copy(received = (listOf(file) + it.received).take(MAX_HISTORY)) }
        scope.launch { saveHistory() }
    }

    fun clearReceived() {
        change { it.copy(received = emptyList()) }
        scope.launch { saveHistory() }
    }

    // ---- text, both ways

    fun addNote(text: String, fromPc: Boolean): Boolean {
        val t = text.trim().ifEmpty { return false }
        touch()
        change { it.copy(notes = (listOf(TextNote(newId(), t, fromPc, System.currentTimeMillis())) + it.notes).take(MAX_NOTES)) }
        return true
    }

    fun deleteNote(id: String) = change { s -> s.copy(notes = s.notes.filterNot { it.id == id }) }
    fun clearNotes() = change { it.copy(notes = emptyList()) }

    // ---- history of received files; the format of version 1.0

    private fun readHistory(): List<InFile> = runCatching {
        val arr = JSONArray(history.read() ?: return emptyList())
        (0 until arr.length()).mapNotNull { i ->
            runCatching {
                val o = arr.getJSONObject(i)
                InFile(o.getString("name"), o.getString("uri"), o.getLong("size"), o.getLong("time"))
            }.getOrNull()
        }
    }.getOrDefault(emptyList())

    @Synchronized
    private fun saveHistory() {
        val arr = JSONArray()
        // Read here, not by the caller: of two saves the later one must win.
        for (f in _state.value.received) {
            arr.put(JSONObject().put("name", f.name).put("uri", f.uri).put("size", f.size).put("time", f.time))
        }
        history.write(arr.toString())
    }

    fun freeBytes(): Long = files.freeBytes()
    fun open(file: OutFile, offset: Long): InputStream? = runCatching { files.open(file.uri, offset) }.getOrNull()

    companion object {
        private const val MAX_HISTORY = 200
        private const val MAX_NOTES = 50
    }
}
