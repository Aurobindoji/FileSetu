package app.filesetu

import app.filesetu.core.AppLang
import app.filesetu.mb.MbRepository
import app.filesetu.transfer.FileAccess
import app.filesetu.transfer.Names
import app.filesetu.transfer.OutFile
import app.filesetu.transfer.PendingUpload
import app.filesetu.transfer.ServerHost
import app.filesetu.transfer.Sink
import app.filesetu.transfer.TextStore
import app.filesetu.transfer.TransferRepository
import app.filesetu.transfer.TransferServer
import io.ktor.server.application.ApplicationCall
import io.ktor.server.engine.EmbeddedServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap

/** The phone's files, in memory. */
class FakeFiles : FileAccess {
    val content = ConcurrentHashMap<String, ByteArray>()
    val saved = ConcurrentHashMap<String, ByteArray>()
    val aborted = ConcurrentHashMap.newKeySet<String>()
    @Volatile var free = 10L shl 30

    override fun open(uri: String, offset: Long): InputStream? =
        content[uri]?.let { ByteArrayInputStream(it, offset.toInt(), it.size - offset.toInt()) }

    override fun newSink(name: String): Sink = object : Sink {
        val out = ByteArrayOutputStream()
        override fun write(buf: ByteArray, off: Int, len: Int) = out.write(buf, off, len)
        override fun abort() { aborted += name }
        override fun finish(): Sink.Saved {
            val final = Names.unique(name, saved::containsKey)
            saved[final] = out.toByteArray()
            return Sink.Saved(final, "mem:$final")
        }
    }

    override fun freeBytes() = free
    override fun release(file: OutFile) {}
    override fun stage(uri: String, mimeHint: String?) = describe(uri)
    override fun describe(uri: String) =
        OutFile(id = "id-${Names.percent(uri)}", uri = uri, name = uri, size = content[uri]?.size?.toLong() ?: 5, mime = "application/octet-stream")
    override fun clearStaged() {}
}

/** The real server with a pretend phone around it. */
class Phone(port: Int = 0) : ServerHost, AutoCloseable {
    val dir: File = Files.createTempDirectory("filesetu").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = { System.nanoTime() / 1_000_000 }
    val files = FakeFiles()
    private var historyText: String? = null
    val repo = TransferRepository(files, object : TextStore {
        override fun read() = historyText
        override fun write(text: String) { historyText = text }
    }, scope, clock)
    val mb = MbRepository(File(dir, "mb"), File(dir, "camera"), scope, clock) { from, to -> from.copyTo(to); true }

    override val lang = AppLang.EN
    override var showMb = true
    override var askFirst = true
    override val deviceName = "Test Phone"
    override val version = "test"
    override val idleMinutes = 15
    val questions = ArrayList<PendingUpload>()
    @Volatile var answer: (PendingUpload) -> Boolean? = { true }

    override fun approvalWanted(req: PendingUpload) {
        questions += req
        answer(req)?.let { repo.answer(req.id, it) }
    }
    override fun approvalAnswered(id: String) {}
    override fun arrived(title: String, body: String) {}
    override fun clientIp(call: ApplicationCall): String = call.request.local.remoteHost

    private val web = mapOf("/" to "index.html", "/web/app.js" to "app.js", "/web/styles.css" to "styles.css", "/web/print.js" to "print.js")
        .mapValues { File("src/main/assets/web/${it.value}").readBytes() }
    private val server: EmbeddedServer<*, *> = TransferServer(repo, mb, this, web, clock).create(port, "127.0.0.1", https = false)
    val port: Int

    init {
        server.start(wait = false)
        this.port = runBlocking { server.engine.resolvedConnectors().first().port }
        repo.serverStarted(this.port, https = false, fingerprint = "")
    }

    override fun close() {
        runBlocking { repo.serverStopped() }
        server.stop(0, 500)
        scope.cancel()
        dir.deleteRecursively()
    }
}

class Answer(val code: Int, val bytes: ByteArray, val header: (String) -> String?) {
    val text get() = bytes.toString(Charsets.UTF_8)
}

/** A browser on the PC. */
class Pc(private val phone: Phone) {
    var cookie: String? = null

    fun call(method: String, path: String, body: ByteArray? = null, headers: Map<String, String> = emptyMap()): Answer {
        val c = URL("http://127.0.0.1:${phone.port}$path").openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 5000
        c.readTimeout = 10_000
        cookie?.let { c.setRequestProperty("Cookie", it) }
        headers.forEach(c::setRequestProperty)
        if (body != null) {
            c.doOutput = true
            c.setFixedLengthStreamingMode(body.size)
            c.outputStream.use { it.write(body) }
        }
        val code = c.responseCode
        c.getHeaderField("Set-Cookie")?.let { cookie = it.substringBefore(';') }
        val bytes = (if (code >= 400) c.errorStream else c.inputStream)?.use { it.readBytes() } ?: ByteArray(0)
        return Answer(code, bytes, c::getHeaderField)
    }

    fun get(path: String, vararg headers: Pair<String, String>) = call("GET", path, headers = headers.toMap())
    fun login(pin: String = phone.repo.state.value.pin) = call("POST", "/api/login", """{"pin":"$pin"}""".toByteArray())
}
