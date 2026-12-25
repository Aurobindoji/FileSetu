package app.filesetu.transfer

import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Where a received file is written. Nothing is visible to other apps before [finish]. */
interface Sink {
    @Throws(IOException::class)
    fun write(buf: ByteArray, off: Int, len: Int)
    fun finish(): Saved
    fun abort()

    data class Saved(val name: String, val uri: String)
}

/**
 * Files on their way from the PC to the phone.
 *
 * A [Ticket] is made for one file with the name and size the user agreed to; the PC can send that
 * file and nothing else. When the connection breaks, the part that arrived is kept for a while and
 * the PC goes on from there.
 */
class UploadDesk(
    private val newSink: (name: String) -> Sink,
    private val clock: () -> Long,
    private val changed: () -> Unit,
) {
    class Ticket internal constructor(val id: String, val file: UploadFile) {
        internal val lock = Mutex()
        internal var sink: Sink? = null
        internal var reader: Job? = null

        @Volatile var received = 0L; internal set
        @Volatile internal var touched = 0L
        @Volatile var saved: Sink.Saved? = null; internal set
        val active: Boolean get() = reader?.isActive == true
    }

    sealed interface Result {
        data class Done(val saved: Sink.Saved, val fresh: Boolean) : Result

        /** The PC must go on from [received]: something was lost, or it asked for another place. */
        data class Resume(val received: Long) : Result
        data class Failed(val cause: Throwable) : Result
    }

    private val tickets = ConcurrentHashMap<String, Ticket>()

    fun issue(files: List<UploadFile>): List<Ticket> = files.map { f ->
        Ticket(UUID.randomUUID().toString(), f).also { it.touched = clock(); tickets[it.id] = it }
    }

    fun find(id: String?): Ticket? = id?.let { tickets[it] }

    /** Reads the rest of the file, starting at [offset], from [source]. */
    suspend fun receive(t: Ticket, offset: Long, source: ByteReadChannel): Result = coroutineScope {
        // The PC came back before the phone noticed that the old connection is dead.
        val mine = coroutineContext.job
        val before = synchronized(t) { t.reader.also { t.reader = mine } }
        before?.cancelAndJoin()
        try {
            t.lock.withLock { read(t, offset, source) }
        } finally {
            t.touched = clock()
            synchronized(t) { if (t.reader === mine) t.reader = null }
            changed()
        }
    }

    private suspend fun read(t: Ticket, offset: Long, source: ByteReadChannel): Result {
        // The file was complete but the answer got lost on the way.
        t.saved?.let { return Result.Done(it, fresh = false) }
        if (offset != t.received) return Result.Resume(t.received)
        return withContext(Dispatchers.IO) {
            try {
                val sink = t.sink ?: newSink(t.file.name).also { t.sink = it }
                val buf = ByteArray(256 * 1024)
                var told = 0L
                while (t.received < t.file.size) {
                    val want = minOf(buf.size.toLong(), t.file.size - t.received).toInt()
                    val n = try {
                        source.readAvailable(buf, 0, want)
                    } catch (_: IOException) {
                        -1 // connection lost
                    }
                    if (n < 0) return@withContext Result.Resume(t.received)
                    sink.write(buf, 0, n)
                    t.received += n
                    val now = clock()
                    t.touched = now
                    if (now - told >= 200) {
                        told = now
                        changed()
                    }
                }
                val saved = sink.finish()
                t.sink = null
                t.saved = saved
                Result.Done(saved, fresh = true)
            } catch (e: IOException) {
                drop(t)
                Result.Failed(e)
            }
        }
    }

    private fun drop(t: Ticket) {
        tickets.remove(t.id)
        t.sink?.let { runCatching { it.abort() } }
        t.sink = null
    }

    /** The PC gave this file up. */
    suspend fun cancel(id: String) {
        val t = tickets.remove(id) ?: return
        synchronized(t) { t.reader }?.cancelAndJoin()
        t.lock.withLock { drop(t) }
        changed()
    }

    /** Throws away parts nobody came back for. */
    suspend fun expire() {
        val now = clock()
        tickets.values.filter { !it.active && now - it.touched > KEEP_MS }.forEach { cancel(it.id) }
    }

    suspend fun clear() = tickets.keys.toList().forEach { cancel(it) }

    /** What the screens show about the files arriving now. */
    fun progress(): IncomingProgress? {
        val now = tickets.values.filter { it.active && it.saved == null }
        val first = now.firstOrNull() ?: return null
        return IncomingProgress(first.file.name, now.sumOf { it.received }, now.sumOf { it.file.size }, now.size)
    }

    companion object {
        const val KEEP_MS = 10 * 60_000L
    }
}
