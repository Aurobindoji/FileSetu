package app.filesetu.transfer

import android.content.Context
import android.os.Build
import app.filesetu.BuildConfig
import app.filesetu.core.AppLang
import app.filesetu.core.SettingsRepository
import app.filesetu.core.trFor
import app.filesetu.mb.MbExporter
import app.filesetu.mb.MbRepository
import io.ktor.http.CacheControl
import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.autohead.AutoHeadResponse
import io.ktor.server.request.contentLength
import io.ktor.server.request.contentType
import io.ktor.server.request.header
import io.ktor.server.request.receiveChannel
import io.ktor.server.request.receiveText
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.response.cacheControl
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondBytesWriter
import io.ktor.server.response.respondFile
import io.ktor.server.response.respondText
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.routing
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.writeFully
import io.ktor.utils.io.writeStringUtf8
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class TransferServer(
    private val ctx: Context,
    private val settingsRepo: SettingsRepository,
    private val transferRepo: TransferRepository,
    private val mbRepo: MbRepository,
    private val idleMinutes: Int,
) {
    private val fails = ConcurrentHashMap<String, Pair<Int, Long>>()
    // Wrong PINs from all clients together (in HTTPS mode every client arrives as 127.0.0.1 via the tunnel).
    private val totalFails = java.util.concurrent.atomic.AtomicInteger(0)

    fun start(port: Int, host: String = "0.0.0.0", secureCookie: Boolean = false): EmbeddedServer<*, *> {
        val indexBytes = readAsset("web/index.html")
        val cssBytes = readAsset("web/styles.css")
        val jsBytes = readAsset("web/app.js")

        return embeddedServer(CIO, host = host, port = port) {
            install(AutoHeadResponse)
            // Only requests addressed to an IP address or localhost: stops a web page on another
            // site from reaching this server through a DNS trick (DNS rebinding).
            intercept(ApplicationCallPipeline.Plugins) {
                if (!hostAllowed(context.request.headers[HttpHeaders.Host])) {
                    context.respond(HttpStatusCode.Forbidden)
                    finish()
                }
            }
            routing {
                // Static Web UI assets
                get("/") {
                    call.response.header(HttpHeaders.CacheControl, "no-store")
                    call.respondBytes(indexBytes, ContentType.Text.Html)
                }
                get("/web/styles.css") {
                    call.response.header(HttpHeaders.CacheControl, "no-store")
                    call.respondBytes(cssBytes, ContentType.Text.CSS)
                }
                get("/web/app.js") {
                    call.response.header(HttpHeaders.CacheControl, "no-store")
                    call.respondBytes(jsBytes, ContentType.Application.JavaScript)
                }

                // PIN Login (supports JSON body {"pin":"1234"} and legacy ?pin=1234)
                post("/api/login") {
                    val ip = call.request.local.remoteHost
                    val now = System.currentTimeMillis()
                    val rec = fails[ip]
                    if (rec != null && rec.first >= 5 && now - rec.second < 60_000L) {
                        call.respond(HttpStatusCode.TooManyRequests)
                        return@post
                    }
                    fails.entries.removeIf { now - it.value.second >= 60_000L }
                    val bodyPin = runCatching {
                        val txt = (call.receiveTextLimited(1024) ?: "").trim()
                        if (txt.startsWith("{")) JSONObject(txt).optString("pin", "") else ""
                    }.getOrDefault("")
                    val pin = bodyPin.ifBlank { call.request.queryParameters["pin"] ?: "" }.trim()
                    val expected = transferRepo.state.value.pin
                    if (pin.isNotEmpty() && pin == expected) {
                        fails.remove(ip)
                        transferRepo.touchActivity()
                        val tok = transferRepo.sessionToken
                        call.response.header(
                            HttpHeaders.SetCookie,
                            "fs=$tok; Path=/; HttpOnly; SameSite=Strict" + if (secureCookie) "; Secure" else "",
                        )
                        call.respond(HttpStatusCode.OK)
                    } else {
                        val count = if (rec != null && now - rec.second < 60_000L) rec.first + 1 else 1
                        fails[ip] = count to now
                        // Many wrong PINs in total: show a new PIN on the phone, so guessing has to start over.
                        if (totalFails.incrementAndGet() >= 20) {
                            totalFails.set(0)
                            fails.clear()
                            transferRepo.rotatePin()
                        }
                        call.respond(HttpStatusCode.Unauthorized)
                    }
                }

                // Passive state snapshot (does NOT reset idle timer!)
                get("/api/state") {
                    if (!call.isAuthed()) return@get call.respond(HttpStatusCode.Unauthorized)
                    call.response.cacheControl(CacheControl.NoStore(null))
                    call.respondText(buildStateJson(), ContentType.Application.Json)
                }

                // Real-time Server-Sent Events (instant sync without breaking 15-min idle timeout!)
                get("/api/events") {
                    if (!call.isAuthed()) return@get call.respond(HttpStatusCode.Unauthorized)
                    call.response.cacheControl(CacheControl.NoStore(null))
                    call.response.header("X-Accel-Buffering", "no")
                    call.respondBytesWriter(contentType = ContentType.Text.EventStream) {
                        // Notes (up to a few MB) go out only when the list changed; progress updates
                        // several times a second then stay small. The page keeps the notes it has.
                        var sentNotes: Any? = null
                        fun stateEvent(): String {
                            val notes = transferRepo.state.value.notes
                            val withNotes = notes !== sentNotes
                            sentNotes = notes
                            return "event: state\ndata: ${buildStateJson(includeNotes = withNotes)}\n\n"
                        }
                        try {
                            pumpSseEvents(
                                sources = listOf(transferRepo.sseEvents, mbRepo.changeEvents),
                                keepRunning = { transferRepo.state.value.running },
                                onReady = {
                                    writeStringUtf8(stateEvent())
                                    flush()
                                },
                                onBatch = { wantState, wantMb ->
                                    val mb = wantMb && settingsRepo.current.showMbOnPc
                                    val st = wantState || (wantMb && !mb)
                                    if (!st && !mb) writeStringUtf8(": keepalive\n\n")
                                    if (st) writeStringUtf8(stateEvent())
                                    if (mb) writeStringUtf8("event: mb\ndata: ${buildMbJson()}\n\n")
                                    flush()
                                },
                            )
                        } catch (_: Throwable) {
                            // Client disconnected
                        }
                    }
                }

                // Download a single outbox file (supports HTTP Range + concurrent streams)
                get("/api/file/{id}/{name?}") {
                    if (!call.isAuthed()) return@get call.respond(HttpStatusCode.Unauthorized)
                    val id = call.parameters["id"] ?: return@get call.respond(HttpStatusCode.NotFound)
                    val file = transferRepo.state.value.outbox.firstOrNull { it.id == id }
                        ?: return@get call.respond(HttpStatusCode.NotFound)

                    transferRepo.touchActivity()
                    val total = file.size
                    val rangeHeader = call.request.header(HttpHeaders.Range)
                    val range = if (total > 0 && rangeHeader != null) parseRange(rangeHeader, total) else null

                    call.response.header(
                        HttpHeaders.ContentDisposition,
                        ContentDisposition.Attachment.withParameter(
                            ContentDisposition.Parameters.FileName,
                            file.name,
                        ).toString(),
                    )
                    call.response.header(HttpHeaders.AcceptRanges, "bytes")

                    if (rangeHeader != null && total > 0 && range == null) {
                        call.response.header(HttpHeaders.ContentRange, "bytes */$total")
                        call.respond(HttpStatusCode.RequestedRangeNotSatisfiable)
                        return@get
                    }

                    val start = range?.first ?: 0L
                    val end = range?.last ?: (total - 1L).coerceAtLeast(0L)
                    if (range != null) {
                        call.response.header(HttpHeaders.ContentRange, "bytes $start-$end/$total")
                    }
                    val status = if (range != null) HttpStatusCode.PartialContent else HttpStatusCode.OK
                    val length = if (total > 0) (end - start + 1L) else null
                    val ct = runCatching { ContentType.parse(file.mime) }
                        .getOrDefault(ContentType.Application.OctetStream)

                    call.respond(
                        OutFileStreamContent(
                            ctx = ctx,
                            transferRepo = transferRepo,
                            file = file,
                            start = start,
                            length = length,
                            contentType = ct,
                            status = status,
                            onDone = {
                                val lang = settingsRepo.current.lang
                                transferRepo.setStatusLine(
                                    trFor(lang, "PC ने ले लिया: ${file.name}", "PC got: ${file.name}")
                                )
                            },
                        )
                    )
                }

                // True streaming ZIP download of all outbox files
                get("/api/zip") {
                    if (!call.isAuthed()) return@get call.respond(HttpStatusCode.Unauthorized)
                    val files = transferRepo.state.value.outbox
                    if (files.isEmpty()) return@get call.respond(HttpStatusCode.NotFound)
                    transferRepo.touchActivity()
                    call.response.header(
                        HttpHeaders.ContentDisposition,
                        ContentDisposition.Attachment.withParameter(
                            ContentDisposition.Parameters.FileName,
                            "FileSetu_files.zip",
                        ).toString(),
                    )
                    call.respond(StreamingZipContent(ctx, transferRepo, files))
                }

                // Step 1 of PC -> Phone upload: request user Accept / Reject on phone
                post("/api/upload-request") {
                    if (!call.isAuthed()) return@post call.respond(HttpStatusCode.Unauthorized)
                    transferRepo.touchActivity()
                    val body = runCatching { JSONObject(call.receiveTextLimited(16 * 1024) ?: "") }.getOrNull()
                    val rawName = body?.optString("name", "")?.ifBlank { null }
                        ?: call.request.queryParameters["name"] ?: "file"
                    val size = body?.optLong("size", -1L)
                        ?: call.request.queryParameters["size"]?.toLongOrNull()
                        ?: -1L
                    val cleanName = FileStorage.safeName(rawName)

                    if (!settingsRepo.current.askBeforeReceiving) {
                        val req = transferRepo.requestUploadApproval(cleanName, size)
                        transferRepo.resolveUploadApproval(req.id, accept = true)
                        call.respondText(
                            JSONObject().put("accepted", true).put("reqId", req.id).toString(),
                            ContentType.Application.Json,
                        )
                        return@post
                    }

                    val req = transferRepo.requestUploadApproval(cleanName, size)
                    Notifier.incomingApproval(ctx, req, settingsRepo.current.lang)

                    val accepted = try {
                        withTimeoutOrNull(120_000L) { req.decision.await() } ?: false
                    } finally {
                        Notifier.cancelIncomingApproval(ctx, req.id)
                        if (!req.decision.isCompleted) {
                            transferRepo.cancelUploadApproval(req.id)
                        }
                    }

                    call.respondText(
                        JSONObject().put("accepted", accepted).put("reqId", req.id).toString(),
                        ContentType.Application.Json,
                    )
                }

                // Step 2 of PC -> Phone upload: stream bytes into Download/FileSetu
                put("/api/upload") {
                    if (!call.isAuthed()) return@put call.respond(HttpStatusCode.Unauthorized)
                    val reqId = call.request.queryParameters["reqId"]
                    if (settingsRepo.current.askBeforeReceiving && !transferRepo.consumeApproval(reqId)) {
                        call.respond(HttpStatusCode.Forbidden, "Approval required")
                        return@put
                    }
                    transferRepo.touchActivity()
                    val rawName = call.request.queryParameters["name"] ?: "file"
                    val mime = call.request.contentType().withoutParameters().toString()
                    val total = call.request.contentLength() ?: -1L
                    val clean = FileStorage.safeName(rawName)

                    val sink = withContext(Dispatchers.IO) {
                        FileStorage.openDownloadSink(ctx, clean, mime)
                    }
                    val slotId = transferRepo.startIncoming(clean, total)
                    val channel = call.receiveChannel()
                    var received = 0L
                    var lastReport = 0L

                    try {
                        withContext(Dispatchers.IO) {
                            val buf = ByteArray(256 * 1024)
                            while (!channel.isClosedForRead) {
                                val n = channel.readAvailable(buf, 0, buf.size)
                                if (n <= 0) break
                                sink.stream.write(buf, 0, n)
                                received += n
                                val now = System.currentTimeMillis()
                                if (now - lastReport >= 180L) {
                                    lastReport = now
                                    transferRepo.updateIncoming(slotId, received)
                                }
                            }
                        }
                        // A connection that broke off early (Wi-Fi drop, PC page closed) ends the read
                        // loop like a normal end: only a body of the announced length is a whole file
                        if (total >= 0L && received != total) {
                            withContext(Dispatchers.IO) { sink.abort() }
                            val langNow = settingsRepo.current.lang
                            transferRepo.setStatusLine(trFor(langNow, "अधूरी फ़ाइल हटाई गई: $clean", "Incomplete file discarded: $clean"))
                            return@put call.respond(HttpStatusCode.BadRequest, "incomplete upload ($received of $total bytes)")
                        }
                        val (savedUri, finalName) = withContext(Dispatchers.IO) { sink.finish() }
                        val inFile = InFile(
                            name = finalName,
                            uri = savedUri,
                            size = received,
                            time = System.currentTimeMillis(),
                        )
                        transferRepo.addReceived(inFile)
                        val lang = settingsRepo.current.lang
                        transferRepo.setStatusLine(trFor(lang, "फ़ाइल मिली: $finalName", "Received: $finalName"))
                        Notifier.arrived(ctx, trFor(lang, "फ़ाइल मिली", "File received"), finalName)

                        call.respondText(
                            JSONObject().put("name", finalName).put("size", received).toString(),
                            ContentType.Application.Json,
                        )
                    } catch (e: Throwable) {
                        withContext(Dispatchers.IO) { sink.abort() }
                        throw e
                    } finally {
                        transferRepo.endIncoming(slotId)
                    }
                }

                // Two-way Text / Link Notes
                post("/api/text") {
                    if (!call.isAuthed()) return@post call.respond(HttpStatusCode.Unauthorized)
                    val text = (call.receiveTextLimited(256 * 1024) ?: "").trim()
                    if (text.isEmpty() || text.length > 64_000) {
                        return@post call.respond(HttpStatusCode.BadRequest)
                    }
                    val note = transferRepo.addNote(text, fromPc = true)
                    if (note != null) {
                        val lang = settingsRepo.current.lang
                        transferRepo.setStatusLine(trFor(lang, "PC से टेक्स्ट मिला", "Text received from PC"))
                        Notifier.arrived(ctx, trFor(lang, "PC से टेक्स्ट मिला", "Text from PC"), text.take(120))
                    }
                    call.respond(HttpStatusCode.OK)
                }

                delete("/api/outbox") {
                    if (!call.isAuthed()) return@delete call.respond(HttpStatusCode.Unauthorized)
                    transferRepo.touchActivity()
                    transferRepo.clearOutbox(onlyDownloaded = call.request.queryParameters["done"] == "1")
                    call.respond(HttpStatusCode.OK)
                }

                delete("/api/received") {
                    if (!call.isAuthed()) return@delete call.respond(HttpStatusCode.Unauthorized)
                    transferRepo.touchActivity()
                    transferRepo.clearReceived()
                    call.respond(HttpStatusCode.OK)
                }

                delete("/api/text") {
                    if (!call.isAuthed()) return@delete call.respond(HttpStatusCode.Unauthorized)
                    transferRepo.clearNotes()
                    call.respond(HttpStatusCode.OK)
                }

                delete("/api/text/{id}") {
                    if (!call.isAuthed()) return@delete call.respond(HttpStatusCode.Unauthorized)
                    val id = call.parameters["id"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                    transferRepo.deleteNote(id)
                    call.respond(HttpStatusCode.OK)
                }

                // ---- Measurement Book (MB) Register Endpoints (Privacy Gated) ----

                get("/api/mb") {
                    if (!call.isAuthed()) return@get call.respond(HttpStatusCode.Unauthorized)
                    if (!settingsRepo.current.showMbOnPc) return@get call.respond(HttpStatusCode.Forbidden)
                    call.response.cacheControl(CacheControl.NoStore(null))
                    call.respondText(buildMbJson(), ContentType.Application.Json)
                }

                get("/api/mb/file/{name}") {
                    if (!call.isAuthed()) return@get call.respond(HttpStatusCode.Unauthorized)
                    if (!settingsRepo.current.showMbOnPc) return@get call.respond(HttpStatusCode.Forbidden)
                    val name = call.parameters["name"] ?: return@get call.respond(HttpStatusCode.NotFound)
                    val file = mbRepo.resolveMediaFile(name)
                        ?: return@get call.respond(HttpStatusCode.NotFound)
                    call.respondFile(file)
                }

                get("/api/mb/csv") {
                    if (!call.isAuthed()) return@get call.respond(HttpStatusCode.Unauthorized)
                    if (!settingsRepo.current.showMbOnPc) return@get call.respond(HttpStatusCode.Forbidden)
                    transferRepo.touchActivity()
                    val lang = AppLang.fromKey(call.request.queryParameters["lang"])
                    val mbFilter = call.request.queryParameters["mb"]?.trim().orEmpty()
                    val csvBytes = MbExporter.buildCsvBytes(mbRepo.state.value, lang, mbFilter)
                    val fname = if (mbFilter.isNotEmpty()) "MB_${FileStorage.safeName(mbFilter)}_Register.csv" else "MB_Register.csv"
                    call.response.header(
                        HttpHeaders.ContentDisposition,
                        ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, fname).toString(),
                    )
                    call.respondBytes(csvBytes, ContentType.parse("text/csv; charset=utf-8"))
                }

                get("/api/mb/report") {
                    if (!call.isAuthed()) return@get call.respond(HttpStatusCode.Unauthorized)
                    if (!settingsRepo.current.showMbOnPc) return@get call.respond(HttpStatusCode.Forbidden)
                    transferRepo.touchActivity()
                    val lang = AppLang.fromKey(call.request.queryParameters["lang"])
                    val mbFilter = call.request.queryParameters["mb"]?.trim().orEmpty()
                    val html = MbExporter.buildPrintableHtml(mbRepo.state.value, lang, mbFilter, embedImages = false)
                    call.response.cacheControl(CacheControl.NoStore(null))
                    call.respondText(html, ContentType.Text.Html)
                }

                get("/api/mb/backup.json") {
                    if (!call.isAuthed()) return@get call.respond(HttpStatusCode.Unauthorized)
                    if (!settingsRepo.current.showMbOnPc) return@get call.respond(HttpStatusCode.Forbidden)
                    transferRepo.touchActivity()
                    val json = MbExporter.buildBackupJson(mbRepo.state.value, includePins = false)
                    call.response.header(
                        HttpHeaders.ContentDisposition,
                        ContentDisposition.Attachment.withParameter(
                            ContentDisposition.Parameters.FileName,
                            "FileSetu_MB_Backup.json",
                        ).toString(),
                    )
                    call.respondBytes(json.toByteArray(Charsets.UTF_8), ContentType.Application.Json)
                }
            }
        }
    }

    /** Reads a small request body, or null if it is bigger than [max] bytes (never buffers more). */
    private suspend fun ApplicationCall.receiveTextLimited(max: Int): String? {
        val declared = request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
        if (declared != null && declared > max) return null
        val channel = receiveChannel()
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        while (!channel.isClosedForRead) {
            val n = channel.readAvailable(buf, 0, buf.size)
            if (n <= 0) break
            out.write(buf, 0, n)
            if (out.size() > max) return null
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun hostAllowed(hostHeader: String?): Boolean {
        val h = (hostHeader ?: return false).trim().lowercase()
        if (h.startsWith("[")) return h.substringBefore("]").drop(1).matches(Regex("[0-9a-f:.%]+"))   // IPv6 literal
        val host = h.substringBefore(":")
        return host == "localhost" || host.matches(Regex("(\\d{1,3}\\.){3}\\d{1,3}"))
    }

    private fun ApplicationCall.isAuthed(): Boolean {
        val tok = transferRepo.sessionToken
        if (tok.isEmpty()) return false
        return request.cookies["fs"] == tok
    }

    private fun buildStateJson(includeNotes: Boolean = true): String {
        val st = transferRepo.state.value
        val cfg = settingsRepo.current
        val device = listOf(Build.MANUFACTURER, Build.MODEL)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { "Android" }

        val outArr = JSONArray()
        for (f in st.outbox) {
            outArr.put(
                JSONObject()
                    .put("id", f.id)
                    .put("name", f.name)
                    .put("size", f.size)
                    .put("mime", f.mime)
                    .put("sourcePath", f.sourcePath)
                    .put("transferring", f.transferring)
                    .put("sentBytes", f.sentBytes)
                    .put("downloadedCount", f.downloadedCount)
                    .put("lastDownloadedAt", f.lastDownloadedAt)
            )
        }

        val recArr = JSONArray()
        for (f in st.received.take(30)) {
            recArr.put(
                JSONObject()
                    .put("name", f.name)
                    .put("size", f.size)
                    .put("time", f.time)
            )
        }

        val noteArr = JSONArray()
        if (includeNotes) for (n in st.notes) {
            noteArr.put(
                JSONObject()
                    .put("id", n.id)
                    .put("text", n.text)
                    .put("fromPc", n.fromPc)
                    .put("time", n.time)
                    .put("sourcePath", n.sourcePath)
            )
        }

        val root = JSONObject()
            .put("device", device)
            .put("version", BuildConfig.VERSION_NAME)
            .put("idleMinutes", idleMinutes)
            .put("showMbOnPc", cfg.showMbOnPc)
            .put("askBeforeReceiving", cfg.askBeforeReceiving)
            .put("outbox", outArr)
            .put("received", recArr)

        if (includeNotes) root.put("notes", noteArr)

        val inc = st.incoming
        if (inc != null) {
            root.put(
                "incoming",
                JSONObject()
                    .put("name", inc.name)
                    .put("received", inc.received)
                    .put("total", inc.total)
            )
        } else {
            root.put("incoming", JSONObject.NULL)
        }
        return root.toString()
    }

    private fun buildMbJson(): String {
        val st = mbRepo.state.value
        val booksArr = JSONArray()
        for (b in st.unifiedBooks()) {
            booksArr.put(
                JSONObject()
                    .put("mbNumber", b.mbNumber)
                    .put("workName", b.workName)
                    .put("officeIssueDate", b.officeIssueDate)
                    .put("totalPages", b.totalPages)
                    .put("createdAt", b.createdAt)
            )
        }
        val recArr = JSONArray()
        for (r in st.records) {
            recArr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("mbNumber", r.mbNumber)
                    .put("workName", r.workName)
                    .put("action", r.action.wire)
                    .put("personName", r.personName)
                    .put("designation", r.designation)
                    .put("phone", r.phone)
                    .put("remarks", r.remarks)
                    .put("timestamp", r.timestamp)
                    .put("signatureFile", r.signatureFile ?: JSONObject.NULL)
                    .put("photoFile", r.photoFile ?: JSONObject.NULL)
                    .put("pinVerified", r.pinVerified)
                    .put("receiptCode", r.receiptCode)
            )
        }
        val givenIdsArr = JSONArray()
        for (id in st.stats.currentlyGivenRecordIds) givenIdsArr.put(id)

        return JSONObject()
            .put("totalBooks", st.stats.totalBooks)
            .put("givenCount", st.stats.givenOutCount)
            .put("withMeCount", st.stats.withMeCount)
            .put("givenIds", givenIdsArr)
            .put("books", booksArr)
            .put("records", recArr)
            .toString()
    }

    private fun readAsset(path: String): ByteArray =
        ctx.assets.open(path).use { it.readBytes() }

    private fun parseRange(header: String, total: Long): LongRange? {
        if (!header.startsWith("bytes=")) return null
        val spec = header.removePrefix("bytes=").substringBefore(',').trim()
        val dash = spec.indexOf('-')
        if (dash < 0) return null
        val aStr = spec.substring(0, dash).trim()
        val bStr = spec.substring(dash + 1).trim()
        val start: Long
        val end: Long
        if (aStr.isEmpty()) {
            val suffix = bStr.toLongOrNull() ?: return null
            if (suffix <= 0L) return null
            start = (total - suffix).coerceAtLeast(0L)
            end = total - 1L
        } else {
            start = aStr.toLongOrNull() ?: return null
            end = if (bStr.isEmpty()) total - 1L else (bStr.toLongOrNull() ?: return null).coerceAtMost(total - 1L)
        }
        if (start < 0L || start > end || start >= total) return null
        return start..end
    }
}

/**
 * Streams an OutFile to PC without per-chunk dispatcher switching and always resets transfer flags in finally.
 */
/**
 * Opens [uri] positioned at [offset]. A file descriptor seeks at once; a plain stream (some
 * providers have no descriptor) falls back to skipping.
 */
internal fun openAt(ctx: Context, uri: android.net.Uri, offset: Long): java.io.InputStream? {
    if (offset > 0L) {
        val pfd = runCatching { ctx.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
        if (pfd != null) {
            val fis = java.io.FileInputStream(pfd.fileDescriptor)
            val ok = runCatching { fis.channel.position(offset); true }.getOrDefault(false)
            if (ok) {
                return object : java.io.FilterInputStream(fis) {
                    override fun close() { runCatching { super.close() }; runCatching { pfd.close() } }
                }
            }
            runCatching { fis.close() }; runCatching { pfd.close() }
        }
    }
    val input = ctx.contentResolver.openInputStream(uri) ?: return null
    var toSkip = offset
    while (toSkip > 0L) {
        val skipped = input.skip(toSkip)
        if (skipped <= 0L) {
            if (input.read() < 0) break
            toSkip--
        } else {
            toSkip -= skipped
        }
    }
    return input
}

private class OutFileStreamContent(
    private val ctx: Context,
    private val transferRepo: TransferRepository,
    private val file: OutFile,
    private val start: Long,
    private val length: Long?,
    override val contentType: ContentType,
    override val status: HttpStatusCode,
    private val onDone: () -> Unit,
) : OutgoingContent.WriteChannelContent() {
    override val contentLength: Long? = length

    override suspend fun writeTo(channel: ByteWriteChannel) {
        transferRepo.onOutboxStreamStart(file.id, start)
        var sent = 0L
        var reported = 0L
        var completed = false
        var lastTick = 0L
        try {
            withContext(Dispatchers.IO) {
                openAt(ctx, file.uri, start)?.use { input ->
                    val buf = ByteArray(128 * 1024)
                    var remaining = length ?: Long.MAX_VALUE
                    while (remaining > 0L) {
                        val toRead = minOf(buf.size.toLong(), remaining).toInt()
                        val n = input.read(buf, 0, toRead)
                        if (n <= 0) break
                        channel.writeFully(buf, 0, n)
                        sent += n
                        if (length != null) remaining -= n
                        val now = System.currentTimeMillis()
                        if (now - lastTick >= 180L) {
                            lastTick = now
                            transferRepo.onOutboxStreamProgress(file.id, sent - reported)
                            reported = sent
                        }
                    }
                    completed = (length == null || remaining <= 0L)
                }
            }
            if (completed) onDone()
        } finally {
            transferRepo.onOutboxStreamEnd(file.id, completed = completed, deltaBytes = sent - reported)
        }
    }
}

/**
 * True streaming ZIP writer that flushes directly to the Ktor ByteWriteChannel without
 * per-chunk ByteArrayOutputStream copying and resets active file flags even on client abort.
 */
private class StreamingZipContent(
    private val ctx: Context,
    private val transferRepo: TransferRepository,
    private val files: List<OutFile>,
) : OutgoingContent.WriteChannelContent() {
    override val contentType: ContentType = ContentType.parse("application/zip")

    override suspend fun writeTo(channel: ByteWriteChannel) {
        val bridge = ChannelOutputStream(channel)
        val used = HashSet<String>()
        var activeFileId: String? = null
        var activeSent = 0L
        var activeReported = 0L

        withContext(Dispatchers.IO) {
            try {
                // The deflater writes in 512-byte pieces: buffer them, so the network channel (one
                // runBlocking per write) sees large blocks
                ZipOutputStream(java.io.BufferedOutputStream(bridge, 256 * 1024)).use { zos ->
                    zos.setLevel(Deflater.BEST_SPEED)
                    val buf = ByteArray(128 * 1024)
                    for (f in files) {
                        val entryName = uniqueEntryName(f.name, used)
                        // Photos, videos, APKs, archives are compressed already: store them (no CPU spent)
                        zos.setLevel(if (isAlreadyCompressed(f.name)) Deflater.NO_COMPRESSION else Deflater.BEST_SPEED)
                        zos.putNextEntry(ZipEntry(entryName))
                        activeFileId = f.id
                        activeSent = 0L
                        activeReported = 0L
                        var lastTick = 0L
                        transferRepo.onOutboxStreamStart(f.id)
                        var fileDone = false
                        try {
                            ctx.contentResolver.openInputStream(f.uri)?.use { input ->
                                while (true) {
                                    val n = input.read(buf)
                                    if (n <= 0) break
                                    zos.write(buf, 0, n)
                                    activeSent += n
                                    val now = System.currentTimeMillis()
                                    if (now - lastTick >= 200L) {
                                        lastTick = now
                                        transferRepo.onOutboxStreamProgress(f.id, activeSent - activeReported)
                                        activeReported = activeSent
                                    }
                                }
                            }
                            zos.closeEntry()
                            fileDone = true
                        } finally {
                            transferRepo.onOutboxStreamEnd(f.id, completed = fileDone, deltaBytes = activeSent - activeReported)
                            activeFileId = null
                        }
                    }
                    zos.finish()
                }
                bridge.flush()
            } finally {
                activeFileId?.let { id ->
                    transferRepo.onOutboxStreamEnd(id, completed = false, deltaBytes = activeSent - activeReported)
                }
            }
        }
    }

    private fun uniqueEntryName(name: String, used: MutableSet<String>): String {
        if (used.add(name)) return name
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (true) {
            val cand = "$base ($i)$ext"
            if (used.add(cand)) return cand
            i++
        }
    }
}

private val COMPRESSED_EXT = setOf(
    "jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "avif",
    "mp4", "mkv", "mov", "webm", "3gp", "avi", "mp3", "m4a", "aac", "ogg", "opus", "flac",
    "zip", "rar", "7z", "gz", "xz", "bz2", "apk", "aab", "jar", "pdf", "docx", "xlsx", "pptx", "odt"
)

internal fun isAlreadyCompressed(name: String): Boolean =
    name.substringAfterLast('.', "").lowercase() in COMPRESSED_EXT

private class ChannelOutputStream(private val channel: ByteWriteChannel) : OutputStream() {
    private val single = ByteArray(1)

    override fun write(b: Int) {
        single[0] = b.toByte()
        write(single, 0, 1)
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        if (len <= 0) return
        kotlinx.coroutines.runBlocking {
            channel.writeFully(b, off, off + len)
        }
    }

    override fun flush() {
        kotlinx.coroutines.runBlocking {
            channel.flush()
        }
    }
}

/**
 * Drives one SSE connection. Keeps ONE subscription to every source for the whole connection:
 * re-subscribing per event (flow.first() in a loop) lost every event emitted while a snapshot was
 * being written, e.g. the end of a second small download, leaving the PC row stuck on "0 %".
 * Subscribes before [onReady] so nothing falls between the first snapshot and the stream, and
 * coalesces a burst into one [onBatch] call (wantState / wantMb; both false = keepalive).
 */
internal suspend fun pumpSseEvents(
    sources: List<Flow<String>>,
    keepRunning: () -> Boolean,
    keepaliveMs: Long = 20_000L,
    onReady: suspend () -> Unit,
    onBatch: suspend (wantState: Boolean, wantMb: Boolean) -> Unit,
) = coroutineScope {
    val pending = Channel<String>(Channel.UNLIMITED)
    val collectors = sources.map { flow ->
        launch(start = CoroutineStart.UNDISPATCHED) { flow.collect { pending.send(it) } }
    }
    try {
        onReady()
        while (keepRunning()) {
            val first = withTimeoutOrNull(keepaliveMs) { pending.receive() }
            if (first == null) {
                onBatch(false, false)
                continue
            }
            var wantState = false
            var wantMb = false
            var ev: String? = first
            while (ev != null) {
                if (ev == "mb") wantMb = true else wantState = true
                ev = pending.tryReceive().getOrNull()
            }
            onBatch(wantState, wantMb)
        }
    } finally {
        collectors.forEach { it.cancel() }
        pending.close()
    }
}
