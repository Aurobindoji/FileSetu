package app.filesetu.transfer

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.jvm.javaio.toOutputStream
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Reports the progress of one outgoing stream, a few times a second. */
private class Meter(private val repo: TransferRepository, private val id: String, from: Long) {
    private var pending = 0L
    private var told = System.nanoTime()

    init {
        repo.streamStarted(id, from)
    }

    fun add(n: Int) {
        pending += n
        if (System.nanoTime() - told >= 200_000_000L) {
            told = System.nanoTime()
            repo.streamMoved(id, pending)
            pending = 0
        }
    }

    fun end(completed: Boolean) = repo.streamEnded(id, pending, completed)
}

/** Sends [input], already placed at byte [from], to the PC. */
class FileContent(
    private val repo: TransferRepository,
    private val file: OutFile,
    private val input: InputStream,
    private val from: Long,
    override val contentLength: Long?,
    override val contentType: ContentType,
    override val status: HttpStatusCode,
    private val onDone: () -> Unit,
) : OutgoingContent.WriteChannelContent() {
    override suspend fun writeTo(channel: ByteWriteChannel) {
        val meter = Meter(repo, file.id, from)
        var complete = false
        try {
            withContext(Dispatchers.IO) {
                input.use {
                    val buf = ByteArray(128 * 1024)
                    var left = contentLength ?: Long.MAX_VALUE
                    while (left > 0) {
                        val n = it.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                        if (n < 0) break
                        channel.writeFully(buf, 0, n)
                        meter.add(n)
                        left -= n
                    }
                    complete = contentLength == null || left == 0L
                }
            }
            // The announced length cannot be taken back: break off, so the PC sees a failed download.
            if (!complete) throw IOException("${file.name}: the file is shorter than expected")
            onDone()
        } finally {
            meter.end(complete)
        }
    }
}

/** All [files] as one ZIP, packed while it is sent. */
class ZipContent(private val repo: TransferRepository, private val files: List<OutFile>) :
    OutgoingContent.WriteChannelContent() {
    override val contentType: ContentType = ContentType.Application.Zip

    override suspend fun writeTo(channel: ByteWriteChannel) = withContext(Dispatchers.IO) {
        // The packer writes tiny pieces: collect them for the network.
        ZipOutputStream(channel.toOutputStream().buffered(256 * 1024)).use { writeZip(it) }
    }

    private fun writeZip(zip: ZipOutputStream) {
        val used = HashSet<String>()
        val failed = ArrayList<String>()
        for (f in files) {
            val input = repo.open(f, 0)
            if (input == null) {
                repo.markMissing(f.id)
                failed += f.name
                continue
            }
            zip.setLevel(if (Names.isCompressed(f.name)) Deflater.NO_COMPRESSION else Deflater.BEST_SPEED)
            zip.putNextEntry(ZipEntry(Names.unique(f.name, used::contains).also(used::add)))
            if (!input.use { copy(it, zip, Meter(repo, f.id, 0)) }) failed += f.name
            zip.closeEntry()
        }
        // The ZIP itself says what is not in it, instead of looking complete.
        if (failed.isNotEmpty()) {
            zip.putNextEntry(ZipEntry(Names.unique("NOT_INCLUDED.txt", used::contains)))
            val text = "ये फ़ाइलें फ़ोन पर पढ़ी नहीं जा सकीं:\r\nThese files could not be read on the phone:\r\n\r\n"
            zip.write((text + failed.joinToString("\r\n")).toByteArray())
            zip.closeEntry()
        }
    }

    /** False when the phone could not read the file to its end; a lost PC still throws. */
    private fun copy(input: InputStream, out: OutputStream, meter: Meter): Boolean {
        val buf = ByteArray(128 * 1024)
        var complete = false
        try {
            while (true) {
                val n = try {
                    input.read(buf)
                } catch (_: IOException) {
                    return false
                }
                if (n < 0) break
                out.write(buf, 0, n)
                meter.add(n)
            }
            complete = true
        } finally {
            meter.end(complete)
        }
        return true
    }
}

/**
 * Drives one live connection to a PC page. It listens to [sources] all the time, also while
 * [send] is writing, so no change is ever missed; changes that come together are sent together.
 * [send] gets the numbers of the sources that changed (none: just show that the line is alive).
 */
internal suspend fun pumpEvents(
    sources: List<Flow<*>>,
    keepRunning: () -> Boolean,
    keepAliveMs: Long = 20_000,
    ready: suspend () -> Unit,
    send: suspend (Set<Int>) -> Unit,
) = coroutineScope {
    val news = Channel<Int>(Channel.UNLIMITED)
    // Undispatched: all sources are being listened to before the first picture is sent.
    val listeners = sources.mapIndexed { i, flow ->
        launch(start = CoroutineStart.UNDISPATCHED) { flow.collect { news.send(i) } }
    }
    try {
        ready()
        while (keepRunning()) {
            val changed = HashSet<Int>()
            withTimeoutOrNull(keepAliveMs) { changed += news.receive() }
            while (true) changed += news.tryReceive().getOrNull() ?: break
            if (keepRunning()) send(changed)
        }
    } finally {
        listeners.forEach { it.cancel() }
    }
}
