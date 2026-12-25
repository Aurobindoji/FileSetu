package app.filesetu.transfer

import app.filesetu.core.AppLang
import app.filesetu.core.trFor
import app.filesetu.mb.MbExporter
import app.filesetu.mb.MbRepository
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.autohead.AutoHeadResponse
import io.ktor.server.request.contentLength
import io.ktor.server.request.header
import io.ktor.server.request.httpMethod
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondBytesWriter
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.routing
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.writeStringUtf8
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/** What the server needs from the app around it. */
interface ServerHost {
    val lang: AppLang
    val showMb: Boolean
    val askFirst: Boolean
    val deviceName: String
    val version: String
    val idleMinutes: Int

    fun approvalWanted(req: PendingUpload)
    fun approvalAnswered(id: String)
    fun arrived(title: String, body: String)

    /** The PC's address: behind the HTTPS tunnel every call seems to come from the phone itself. */
    fun clientIp(call: ApplicationCall): String
}

/**
 * The web server for the PC page. Rules:
 * * Everything except the page itself needs a session, which needs the PIN.
 * * The PC can only send files the user agreed to (`UploadDesk`).
 * * Only calls addressed to an IP address or localhost are answered, and no call that another web
 *   site makes, so such a site cannot reach the phone through the user's browser.
 */
class TransferServer(
    private val repo: TransferRepository,
    private val mb: MbRepository,
    private val host: ServerHost,
    /** The page's files by path. */
    private val web: Map<String, ByteArray>,
    clock: () -> Long,
) {
    private val guard = PinGuard(clock) { repo.rotatePin() }

    fun create(port: Int, bind: String, https: Boolean): EmbeddedServer<*, *> =
        embeddedServer(CIO, port = port, host = bind) { module(https) }

    private fun Application.module(https: Boolean) {
        install(AutoHeadResponse)
        intercept(ApplicationCallPipeline.Plugins) {
            val call = context
            for ((k, v) in SAFETY_HEADERS) call.response.header(k, v)
            if (!hostAllowed(call.request.header(HttpHeaders.Host)) || !sameSite(call)) {
                call.respond(HttpStatusCode.Forbidden)
                finish()
            }
        }
        routing {
            for ((path, bytes) in web) get(path) {
                call.response.header(HttpHeaders.CacheControl, "no-store")
                call.respondBytes(bytes, typeOf(path))
            }
            login(https)
            state()
            downloads()
            uploads()
            notes()
            register()
        }
    }

    // ------------------------------------------------------------------ access

    private suspend fun RoutingContext.allowed(touch: Boolean = true): Boolean {
        if (repo.session(call.request.cookies[COOKIE]) == null) {
            call.respond(HttpStatusCode.Unauthorized)
            return false
        }
        if (touch) repo.touch()
        return true
    }

    private suspend fun RoutingContext.mbAllowed(): Boolean {
        if (!allowed()) return false
        if (!host.showMb) call.respond(HttpStatusCode.Forbidden)
        return host.showMb
    }

    private fun sameSite(call: ApplicationCall): Boolean {
        if (call.request.httpMethod in listOf(HttpMethod.Get, HttpMethod.Head)) return true
        val origin = call.request.header(HttpHeaders.Origin) ?: return true
        return origin.substringAfter("://") == call.request.header(HttpHeaders.Host)
    }

    private fun Route.login(https: Boolean) = post("/api/login") {
        val ip = host.clientIp(call)
        val pin = runCatching { JSONObject(readText(1024) ?: "").getString("pin") }.getOrDefault("")
        when (guard.check(ip, PinGuard.asciiDigits(pin), repo.state.value.pin)) {
            PinGuard.Verdict.OK -> {
                val token = repo.login(pcLabel(call.request.header(HttpHeaders.UserAgent)), ip)
                val secure = if (https) "; Secure" else ""
                call.response.header(HttpHeaders.SetCookie, "$COOKIE=$token; Path=/; HttpOnly; SameSite=Strict$secure")
                call.respond(HttpStatusCode.OK)
            }
            PinGuard.Verdict.WRONG -> call.respond(HttpStatusCode.Unauthorized)
            PinGuard.Verdict.WAIT -> {
                val json = JSONObject().put("wait", guard.secondsToWait(ip))
                call.respondText(json.toString(), ContentType.Application.Json, HttpStatusCode.TooManyRequests)
            }
        }
    }

    // ------------------------------------------------------------- state, live

    private fun Route.state() {
        // Reading the state is not "use": a page left open must not keep the server on.
        get("/api/state") {
            if (allowed(touch = false)) json(stateJson())
        }
        get("/api/events") {
            if (!allowed(touch = false)) return@get
            val token = call.request.cookies[COOKIE]
            call.response.header("Cache-Control", "no-store")
            call.respondBytesWriter(ContentType.Text.EventStream) {
                // The texts can be long: they go out only when they changed. The page keeps its own.
                var sentNotes: Any? = null
                suspend fun event(name: String, data: Any) = writeStringUtf8("event: $name\ndata: $data\n\n")
                suspend fun state() {
                    val notes = repo.state.value.notes
                    event("state", stateJson(withNotes = notes !== sentNotes))
                    sentNotes = notes
                }
                pumpEvents(
                    sources = listOf(repo.changes, mb.changes),
                    keepRunning = { repo.session(token) != null },
                    ready = { state(); flush() },
                    send = { changed ->
                        if (changed.isEmpty()) writeStringUtf8(": alive\n\n")
                        if (0 in changed) state()
                        if (1 in changed && host.showMb) event("mb", mbJson())
                        flush()
                    },
                )
            }
        }
    }

    private fun stateJson(withNotes: Boolean = true): JSONObject {
        val s = repo.state.value
        val o = JSONObject()
            .put("device", host.deviceName)
            .put("version", host.version)
            .put("idleMinutes", host.idleMinutes)
            .put("showMbOnPc", host.showMb)
            .put("outbox", array(s.outbox) {
                put("id", it.id).put("name", it.name).put("size", it.size).put("sourcePath", it.sourcePath)
                put("transferring", it.transferring).put("sentBytes", it.sentBytes).put("missing", it.missing)
                put("downloadedCount", it.downloadedCount).put("lastDownloadedAt", it.lastDownloadedAt)
            })
            .put("received", array(s.received.take(30)) { put("name", it.name).put("size", it.size).put("time", it.time) })
            .put("incoming", s.incoming?.let {
                JSONObject().put("name", it.name).put("received", it.received).put("total", it.total).put("files", it.files)
            } ?: JSONObject.NULL)
        if (withNotes) o.put("notes", array(s.notes) {
            put("id", it.id).put("text", it.text).put("fromPc", it.fromPc).put("time", it.time).put("sourcePath", it.sourcePath)
        })
        return o
    }

    // ------------------------------------------------------------ phone -> PC

    private fun Route.downloads() {
        get("/api/file/{id}/{name?}") {
            if (!allowed()) return@get
            val file = repo.state.value.outbox.firstOrNull { it.id == call.parameters["id"] }
                ?: return@get call.respond(HttpStatusCode.NotFound)
            // Browsers only resume a download when they can tell that the file is still the same.
            val tag = "\"${file.id}-${file.size}\""
            val ifRange = call.request.header(HttpHeaders.IfRange)
            val asked = call.request.header(HttpHeaders.Range).takeIf { ifRange == null || ifRange == tag }
            val range = ByteRange.parse(asked, file.size)
            if (range == ByteRange.Impossible) {
                call.response.header(HttpHeaders.ContentRange, "bytes */${file.size}")
                return@get call.respond(HttpStatusCode.RequestedRangeNotSatisfiable)
            }
            val part = range as? ByteRange.Part
            val from = part?.first ?: 0
            // Opened before anything is promised to the PC.
            val input = repo.open(file, from) ?: run {
                repo.markMissing(file.id)
                return@get call.respond(HttpStatusCode.Gone)
            }
            call.response.header(HttpHeaders.ContentDisposition, Names.attachment(file.name))
            call.response.header(HttpHeaders.AcceptRanges, "bytes")
            call.response.header(HttpHeaders.ETag, tag)
            if (part != null) call.response.header(HttpHeaders.ContentRange, "bytes $from-${part.last}/${file.size}")
            call.respond(FileContent(
                repo, file, input, from,
                contentLength = part?.let { it.last - it.first + 1 } ?: file.size.takeIf { it > 0 },
                contentType = runCatching { ContentType.parse(file.mime) }.getOrDefault(ContentType.Application.OctetStream),
                status = if (part != null) HttpStatusCode.PartialContent else HttpStatusCode.OK,
            ) { repo.status(trFor(host.lang, "PC ने ले लिया: ${file.name}", "PC got: ${file.name}")) })
        }
        get("/api/zip") {
            if (!allowed()) return@get
            val files = repo.state.value.outbox
            if (files.isEmpty()) return@get call.respond(HttpStatusCode.NotFound)
            call.response.header(HttpHeaders.ContentDisposition, Names.attachment("FileSetu_files.zip"))
            call.respond(ZipContent(repo, files))
        }
        delete("/api/outbox") {
            if (!allowed()) return@delete
            repo.clearOutbox(onlyDownloaded = true)
            call.respond(HttpStatusCode.OK)
        }
    }

    // ------------------------------------------------------------ PC -> phone

    private fun Route.uploads() {
        // Step 1: all files of one drop, as one question to the user. The answer is a ticket per file.
        post("/api/upload-request") {
            if (!allowed()) return@post
            val files = runCatching { wantedFiles(readText(512 * 1024) ?: "") }.getOrNull()
            if (files.isNullOrEmpty() || files.size > MAX_FILES) return@post call.respond(HttpStatusCode.BadRequest)
            val need = files.sumOf { it.size }
            val free = repo.freeBytes()
            if (need > free - SPARE_BYTES) {
                val o = JSONObject().put("error", "space").put("need", need).put("free", (free - SPARE_BYTES).coerceAtLeast(0))
                return@post call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.InsufficientStorage)
            }
            val ok = !host.askFirst || ask(files, repo.session(call.request.cookies[COOKIE])?.label.orEmpty())
            val answer = JSONObject().put("accepted", ok)
            if (ok) answer.put("tickets", JSONArray(repo.uploads.issue(files).map { it.id }))
            json(answer)
        }
        // Step 2, once per ticket; after a broken connection again, from where the phone is.
        put("/api/upload/{ticket}") {
            if (!allowed()) return@put
            val t = repo.uploads.find(call.parameters["ticket"]) ?: return@put call.respond(HttpStatusCode.Forbidden)
            val offset = call.request.queryParameters["offset"]?.toLongOrNull() ?: 0
            // More or fewer bytes than the user agreed to are refused before a single one is read.
            if (call.request.contentLength() != t.file.size - offset) return@put call.respond(HttpStatusCode.BadRequest)
            when (val r = repo.uploads.receive(t, offset, call.receiveChannel())) {
                is UploadDesk.Result.Done -> {
                    if (r.fresh) arrived(r.saved, t.file.size)
                    json(JSONObject().put("name", r.saved.name).put("size", t.file.size))
                }
                is UploadDesk.Result.Resume -> json(progress(t), HttpStatusCode.Conflict)
                is UploadDesk.Result.Failed -> {
                    repo.status(trFor(host.lang, "सेव नहीं हुई: ${t.file.name}", "Not saved: ${t.file.name}"))
                    call.respond(HttpStatusCode.InsufficientStorage)
                }
            }
        }
        get("/api/upload/{ticket}") {
            if (!allowed()) return@get
            val t = repo.uploads.find(call.parameters["ticket"]) ?: return@get call.respond(HttpStatusCode.NotFound)
            json(progress(t))
        }
        delete("/api/upload/{ticket}") {
            if (!allowed()) return@delete
            repo.uploads.cancel(call.parameters["ticket"].orEmpty())
            call.respond(HttpStatusCode.OK)
        }
        delete("/api/received") {
            if (!allowed()) return@delete
            repo.clearReceived()
            call.respond(HttpStatusCode.OK)
        }
    }

    private fun wantedFiles(body: String): List<UploadFile> {
        val arr = JSONObject(body).getJSONArray("files")
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            UploadFile(Names.safe(o.getString("name")), o.getLong("size").also { require(it >= 0) })
        }
    }

    private suspend fun ask(files: List<UploadFile>, from: String): Boolean {
        val req = repo.askUser(files, from)
        host.approvalWanted(req)
        try {
            return withTimeoutOrNull(ANSWER_MS) { req.decision.await() } ?: false
        } finally {
            // Also when the PC gave up while the question was open.
            repo.answer(req.id, accept = false)
            host.approvalAnswered(req.id)
        }
    }

    private fun arrived(saved: Sink.Saved, size: Long) {
        repo.addReceived(InFile(saved.name, saved.uri, size, System.currentTimeMillis()))
        repo.status(trFor(host.lang, "फ़ाइल मिली: ${saved.name}", "Received: ${saved.name}"))
        host.arrived(trFor(host.lang, "फ़ाइल मिली", "File received"), saved.name)
    }

    private fun progress(t: UploadDesk.Ticket) =
        JSONObject().put("received", t.received).put("size", t.file.size).put("done", t.saved != null)

    // ------------------------------------------------------------------- text

    private fun Route.notes() {
        post("/api/text") {
            if (!allowed()) return@post
            val text = readText(256 * 1024)?.trim().orEmpty()
            if (text.length > 64_000 || !repo.addNote(text, fromPc = true)) {
                return@post call.respond(HttpStatusCode.BadRequest)
            }
            val title = trFor(host.lang, "PC से टेक्स्ट मिला", "Text from PC")
            repo.status(title)
            host.arrived(title, text.take(120))
            call.respond(HttpStatusCode.OK)
        }
        delete("/api/text/{id?}") {
            if (!allowed()) return@delete
            call.parameters["id"]?.let(repo::deleteNote) ?: repo.clearNotes()
            call.respond(HttpStatusCode.OK)
        }
    }

    // ------------------------------------------------------------ MB register

    private fun Route.register() {
        get("/api/mb") {
            if (!allowed(touch = false)) return@get
            if (host.showMb) json(mbJson()) else call.respond(HttpStatusCode.Forbidden)
        }
        get("/api/mb/file/{name}") {
            if (!mbAllowed()) return@get
            val f = mb.mediaFile(call.parameters["name"].orEmpty()) ?: return@get call.respond(HttpStatusCode.NotFound)
            val type = if (f.extension == "png") ContentType.Image.PNG else ContentType.Image.JPEG
            call.respondBytes(f.readBytes(), type)
        }
        get("/api/mb/csv") {
            if (!mbAllowed()) return@get
            val only = call.request.queryParameters["mb"].orEmpty().trim()
            val name = if (only.isEmpty()) "MB_Register.csv" else "MB_${Names.safe(only)}_Register.csv"
            call.response.header(HttpHeaders.ContentDisposition, Names.attachment(name))
            val csv = MbExporter.csv(mb.state.value, langOf(call), only)
            call.respondBytes(csv, ContentType.parse("text/csv; charset=utf-8"))
        }
        get("/api/mb/report") {
            if (!mbAllowed()) return@get
            val only = call.request.queryParameters["mb"].orEmpty().trim()
            val page = MbExporter.html(mb.state.value, langOf(call), only, script = "<script src=\"/web/print.js\"></script>") {
                "/api/mb/file/${Names.percent(it)}"
            }
            call.respondText(page, ContentType.Text.Html)
        }
        get("/api/mb/backup.json") {
            if (!mbAllowed()) return@get
            call.response.header(HttpHeaders.ContentDisposition, Names.attachment("FileSetu_MB_Backup.json"))
            // The hashes of the 4-digit PINs never leave the phone this way.
            call.respondText(MbExporter.json(mb.state.value, withPins = false), ContentType.Application.Json)
        }
    }

    private fun langOf(call: ApplicationCall) = AppLang.fromKey(call.request.queryParameters["lang"])

    private fun mbJson(): JSONObject {
        val s = mb.state.value
        return JSONObject()
            .put("totalBooks", s.stats.totalBooks)
            .put("givenCount", s.stats.givenOutCount)
            .put("withMeCount", s.stats.withMeCount)
            .put("givenIds", JSONArray(s.stats.givenIds))
            .put("books", array(s.allBooks) { put("mbNumber", it.mbNumber).put("workName", it.workName) })
            .put("records", array(s.records) { r ->
                put("id", r.id).put("mbNumber", r.mbNumber).put("workName", r.workName).put("action", r.action.wire)
                put("personName", r.personName).put("designation", r.designation).put("phone", r.phone)
                put("remarks", r.remarks).put("timestamp", r.timestamp).put("receiptCode", r.receiptCode)
                put("signatureFile", r.signatureFile ?: JSONObject.NULL).put("photoFile", r.photoFile ?: JSONObject.NULL)
                put("pinVerified", r.pinVerified).put("edited", r.editedAt > 0)
            })
    }

    // ---------------------------------------------------------------- helpers

    private fun <T> array(items: Iterable<T>, fill: JSONObject.(T) -> Unit): JSONArray =
        JSONArray().also { a -> items.forEach { a.put(JSONObject().apply { fill(it) }) } }

    private suspend fun RoutingContext.json(o: JSONObject, status: HttpStatusCode = HttpStatusCode.OK) {
        call.response.header(HttpHeaders.CacheControl, "no-store")
        call.respondText(o.toString(), ContentType.Application.Json, status)
    }

    /** A small request body, or null when it is larger than [max] bytes. */
    private suspend fun RoutingContext.readText(max: Int): String? {
        if ((call.request.contentLength() ?: 0) > max) return null
        val channel = call.receiveChannel()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        while (true) {
            val n = channel.readAvailable(buf, 0, buf.size)
            if (n < 0) return out.toString("UTF-8")
            out.write(buf, 0, n)
            if (out.size() > max) return null
        }
    }

    companion object {
        private const val COOKIE = "fs"
        private const val ANSWER_MS = 120_000L
        private const val MAX_FILES = 2000

        /** Never fill the phone to the last byte. */
        const val SPARE_BYTES = 50L * 1024 * 1024

        private val SAFETY_HEADERS = mapOf(
            "X-Content-Type-Options" to "nosniff",
            "X-Frame-Options" to "DENY",
            "Referrer-Policy" to "no-referrer",
            "Content-Security-Policy" to "default-src 'self'; img-src 'self' data: blob:; style-src 'self' 'unsafe-inline'; " +
                "object-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'",
        )

        internal fun hostAllowed(header: String?): Boolean {
            val h = header?.trim()?.lowercase() ?: return false
            if (h.startsWith("[")) return Regex("""\[[0-9a-f:.%]+](:\d+)?""").matches(h)
            return Regex("""(localhost|(\d{1,3}\.){3}\d{1,3})(:\d+)?""").matches(h)
        }

        internal fun typeOf(path: String): ContentType = when (path.substringAfterLast('.', "html")) {
            "css" -> ContentType.Text.CSS
            "js" -> ContentType.Application.JavaScript
            else -> ContentType.Text.Html
        }

        /** "Chrome · Windows" from the browser's long self-description. */
        internal fun pcLabel(userAgent: String?): String {
            val ua = userAgent.orEmpty()
            val browser = listOf("Edg/" to "Edge", "OPR/" to "Opera", "Firefox/" to "Firefox", "Chrome/" to "Chrome", "Safari/" to "Safari")
                .firstOrNull { it.first in ua }?.second ?: "Browser"
            val system = listOf("Windows" to "Windows", "Android" to "Android", "Mac OS" to "Mac", "CrOS" to "ChromeOS", "Linux" to "Linux")
                .firstOrNull { it.first in ua }?.second
            return listOfNotNull(browser, system).joinToString(" · ")
        }
    }
}
