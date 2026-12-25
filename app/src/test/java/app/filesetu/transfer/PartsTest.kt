package app.filesetu.transfer

import app.filesetu.transfer.PinGuard.Verdict
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import java.nio.file.Files
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import kotlin.concurrent.thread

class PartsTest {
    @Test
    fun names() {
        assertEquals("report_1.pdf", Names.safe("../../report:1.pdf"))
        assertEquals("b.txt", Names.safe("C:\\x\\b.txt"))
        assertEquals("file", Names.safe(" .. "))
        assertTrue(Names.safe("क".repeat(400) + ".docx").let { it.length == 150 && it.endsWith(".docx") })
        val used = setOf("a.tar.gz", "a.tar (1).gz", "x")
        assertEquals("a.tar (2).gz", Names.unique("a.tar.gz", used::contains))
        assertEquals("x (1)", Names.unique("x", used::contains))
        assertEquals("attachment; filename=\"_ _b_.txt\"; filename*=UTF-8''%E0%A4%85%20%22b%22.txt", Names.attachment("अ \"b\".txt"))
        assertTrue(Names.isCompressed("IMG.JPG") && !Names.isCompressed("plan.dwg") && !Names.isCompressed("README"))
    }

    @Test
    fun ranges() {
        fun r(h: String?) = ByteRange.parse(h, 1000)
        assertEquals(ByteRange.Part(0, 499), r("bytes=0-499"))
        assertEquals(ByteRange.Part(900, 999), r("bytes=900-5000"))
        assertEquals(ByteRange.Part(990, 999), r("bytes=-10"))
        assertEquals(ByteRange.Part(0, 999), r("bytes=-5000"))
        assertEquals(ByteRange.Impossible, r("bytes=1000-"))
        for (whole in listOf(null, "bytes=0-1,5-6", "items=1-2", "bytes=x-", "bytes=9-3")) assertEquals(ByteRange.Whole, r(whole))
        assertEquals(ByteRange.Whole, ByteRange.parse("bytes=5-", 0))
    }

    @Test
    fun aDownloadInPartsCountsOnce() {
        val f = OutFile("1", "u", "n", 1000, "m")
        var x = f.streamStarted(0).streamStarted(500).copy(sentBytes = 600).streamEnded(0, true, 1)
        assertEquals(listOf(1, 0), listOf(x.activeStreams, x.downloadedCount))
        x = x.streamEnded(400, true, 2)
        assertEquals(listOf(0, 1), listOf(x.activeStreams, x.downloadedCount))
        assertEquals("broken off", 0, f.streamStarted(0).streamEnded(300, false, 1).downloadedCount)
        assertEquals("the rest after a break", 1, f.streamStarted(700).streamEnded(300, true, 1).downloadedCount)
    }

    @Test
    fun pinDigitsAreTheSameOnEveryPhone() {
        val before = Locale.getDefault()
        try {
            // Version 1.0 showed १२३४ here, which no PC could type.
            Locale.setDefault(Locale.forLanguageTag("mr-IN-u-nu-deva"))
            repeat(50) { assertTrue(PinGuard.newPin(SecureRandom()).matches(Regex("[0-9]{4}"))) }
        } finally {
            Locale.setDefault(before)
        }
        assertEquals("1234", PinGuard.asciiDigits(" १२ 34"))
    }

    @Test
    fun guessing() {
        var now = 0L
        var rotated = 0
        val g = PinGuard({ now }) { rotated++ }
        fun wrong(who: String) = g.check(who, "0", "1")
        repeat(5) { assertEquals(Verdict.WRONG, wrong("a")) }
        assertEquals(Verdict.WAIT, g.check("a", "1", "1"))
        assertEquals("others are not held up", Verdict.OK, g.check("b", "1", "1"))
        now += 60_000
        repeat(5) { assertEquals(Verdict.WRONG, wrong("a")) }
        assertEquals("twice as long", 120, g.secondsToWait("a"))
        repeat(10) { wrong("c$it") }
        assertEquals(1, rotated)
        assertEquals("a new PIN does not end the waiting", Verdict.WAIT, wrong("a"))
        assertEquals("no PIN yet", Verdict.WRONG, g.check("z", "", ""))
    }

    /** The end of a second small download used to get lost while the first picture was being sent. */
    @Test
    fun noChangeIsMissedWhileSending() = runBlocking {
        val a = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
        val b = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
        val ready = CompletableDeferred<Unit>()
        var version = 0
        var running = true
        val seen = ArrayList<Pair<Int, Set<Int>>>()
        val pump = launch {
            pumpEvents(listOf(a, b), { running }, 5000, { ready.complete(Unit) }) { changed ->
                val v = version
                delay(60) // a slow line
                seen += v to changed
            }
        }
        ready.await()
        repeat(3) { version++; a.emit(Unit) }
        delay(20)
        version++
        a.emit(Unit)
        b.emit(Unit)
        delay(250)
        running = false
        a.emit(Unit)
        pump.join()
        assertEquals(4 to setOf(0, 1), seen.last())
        assertTrue("sent together: $seen", seen.size <= 3)
    }

    @Test
    fun httpsKeepsItsCertificateAndTellsWhoIsThere() {
        val dir = Files.createTempDirectory("tls").toFile()
        val file = File(dir, "id.p12")
        val id = TlsIdentity.loadOrCreate(file, listOf("10.185.195.51", "not an ip"))
        assertEquals("the same one next time", id.fingerprint, TlsIdentity.loadOrCreate(file, emptyList()).fingerprint)
        assertTrue(id.fingerprint.matches(Regex("([0-9A-F]{2}:){5}[0-9A-F]{2}")))
        val names = id.certificate.subjectAlternativeNames.map { it[1].toString() }
        assertTrue(names.containsAll(listOf("127.0.0.1", "10.185.195.51", "localhost")))
        file.writeText("broken")
        assertFalse(id.fingerprint == TlsIdentity.loadOrCreate(file, emptyList()).fingerprint)

        val inner = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        val port = ServerSocket(0).use { it.localPort }
        val tunnel = TlsTunnel(port, inner.localPort, id.context())
        val client = CompletableDeferred<String?>()
        thread(isDaemon = true) {
            inner.accept().use { s ->
                val r = s.getInputStream().bufferedReader()
                while (!r.readLine().isNullOrEmpty()) Unit
                client.complete(tunnel.clientOf(s.port))
                s.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nOK".toByteArray())
            }
        }
        tunnel.start()
        try {
            val trust = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null); setCertificateEntry("x", id.certificate) }
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(trust) }
            val c = URL("https://127.0.0.1:$port/").openConnection() as HttpsURLConnection
            c.sslSocketFactory = SSLContext.getInstance("TLS").apply { init(null, tmf.trustManagers, null) }.socketFactory
            c.connectTimeout = 5000
            c.readTimeout = 5000
            assertEquals("OK", c.inputStream.reader().readText())
            assertEquals("127.0.0.1", runBlocking { client.await() })
        } finally {
            tunnel.stop()
            inner.close()
            dir.deleteRecursively()
        }
    }
}
