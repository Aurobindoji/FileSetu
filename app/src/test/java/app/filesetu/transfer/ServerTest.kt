package app.filesetu.transfer

import app.filesetu.Answer
import app.filesetu.Pc
import app.filesetu.Phone
import app.filesetu.mb.MbAction
import app.filesetu.mb.MbEntryInput
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.Socket
import java.util.zip.ZipInputStream
import kotlin.random.Random

/** The real web server, asked over real connections the way the PC page does it. */
class ServerTest {
    private val phone = Phone()
    private val pc = Pc(phone)
    private val st get() = phone.repo.state.value

    @After
    fun stop() = phone.close()

    private fun wait(what: String, ok: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (!ok()) {
            assertTrue("timed out: $what", System.nanoTime() < end)
            Thread.sleep(10)
        }
    }

    private fun offer(vararg files: Pair<String, ByteArray>) {
        files.forEach { (n, b) -> phone.files.content[n] = b }
        phone.repo.addPicked(files.map { it.first })
        wait("outbox") { st.outbox.size >= files.size }
    }

    private fun request(vararg files: Pair<String, Long>): Answer {
        val arr = JSONArray(files.map { JSONObject().put("name", it.first).put("size", it.second) })
        return pc.call("POST", "/api/upload-request", JSONObject().put("files", arr).toString().toByteArray())
    }

    private fun tickets(a: Answer): List<String> = JSONObject(a.text).getJSONArray("tickets").let { t -> List(t.length()) { t.getString(it) } }

    // ---- access

    @Test
    fun nothingWithoutThePin() {
        val paths = listOf("/api/state", "/api/events", "/api/file/x", "/api/zip", "/api/mb", "/api/mb/csv", "/api/mb/report", "/api/mb/backup.json", "/api/mb/file/sig_1.png", "/api/upload/x")
        for (p in paths) assertEquals(p, 401, pc.get(p).code)
        assertEquals(401, pc.call("PUT", "/api/upload/x", ByteArray(1)).code)
        assertEquals(401, pc.call("DELETE", "/api/outbox").code)
        assertEquals(401, pc.login("nope").code)
        assertEquals(200, pc.login().code)
        assertEquals("Test Phone", JSONObject(pc.get("/api/state").text).getString("device"))
    }

    @Test
    fun guessingThePinIsSlowedDown() {
        val wrong = if (st.pin == "0000") "1111" else "0000"
        repeat(5) { assertEquals(401, pc.login(wrong).code) }
        val a = pc.login() // even the right PIN has to wait now
        assertEquals(429, a.code)
        assertTrue(JSONObject(a.text).getInt("wait") in 1..60)
    }

    @Test
    fun disconnectingThrowsEveryPcOut() {
        pc.login()
        val old = st.pin
        assertEquals(1, st.pcs.size)
        phone.repo.disconnectAll()
        assertEquals(401, pc.get("/api/state").code)
        assertTrue(st.pin.length == 4 && st.pcs.isEmpty())
        // One in ten thousand times the new PIN is the old one again.
        if (st.pin != old) assertEquals(401, pc.login(old).code)
    }

    @Test
    fun otherWebSitesCannotReachThePhone() {
        fun raw(host: String): String = Socket("127.0.0.1", phone.port).use { s ->
            s.getOutputStream().write("GET / HTTP/1.1\r\nHost: $host\r\nConnection: close\r\n\r\n".toByteArray())
            s.getInputStream().bufferedReader().readLine()
        }
        assertTrue(raw("127.0.0.1:${phone.port}").contains("200"))
        assertTrue(raw("evil.example").contains("403"))
        assertTrue(raw("10.0.0.1.evil.example").contains("403"))
        assertTrue(TransferServer.hostAllowed("192.168.43.1:8080") && TransferServer.hostAllowed("[fe80::1]:8080"))
        assertFalse(TransferServer.hostAllowed(null))
        val page = pc.get("/")
        assertEquals("DENY", page.header("X-Frame-Options"))
        assertTrue(page.header("Content-Security-Policy")!!.contains("default-src 'self'"))
    }

    // ---- phone -> PC

    @Test
    fun downloadsWholeAndInParts() {
        pc.login()
        val data = Random(1).nextBytes(700_000)
        offer("अनुमान 2026.pdf" to data)
        val url = "/api/file/${Names.percent(st.outbox[0].id)}/x"
        val whole = pc.get(url)
        assertArrayEquals(data, whole.bytes)
        assertTrue(whole.header("Content-Disposition")!!.contains("filename*=UTF-8''%E0%A4%85"))
        wait("count") { st.outbox[0].downloadedCount == 1 }

        // Going on after a break needs the tag, or browsers start again from zero.
        val tag = whole.header("ETag")!!
        val rest = pc.get(url, "Range" to "bytes=500000-", "If-Range" to tag)
        assertEquals(206, rest.code)
        assertEquals("bytes 500000-699999/700000", rest.header("Content-Range"))
        assertArrayEquals(data.copyOfRange(500_000, 700_000), rest.bytes)
        assertEquals("another file now: all of it", 200, pc.get(url, "Range" to "bytes=5-", "If-Range" to "\"old\"").code)
        assertEquals(416, pc.get(url, "Range" to "bytes=700000-").code)
    }

    @Test
    fun aFileThatIsGoneIsReportedAndNotCounted() {
        pc.login()
        offer("a.txt" to "hello".toByteArray(), "gone.txt" to ByteArray(9))
        phone.files.content.remove("gone.txt")
        assertEquals(410, pc.get("/api/file/id-gone.txt/x").code)
        val names = HashMap<String, String>()
        ZipInputStream(pc.get("/api/zip").bytes.inputStream()).use { z ->
            while (true) names[(z.nextEntry ?: break).name] = z.readBytes().toString(Charsets.UTF_8)
        }
        assertEquals(setOf("a.txt", "NOT_INCLUDED.txt"), names.keys)
        assertEquals("hello", names["a.txt"])
        assertTrue(names["NOT_INCLUDED.txt"]!!.contains("gone.txt"))
        wait("count") { st.outbox.first { it.name == "a.txt" }.downloadedCount == 1 }
        val gone = st.outbox.first { it.name == "gone.txt" }
        assertTrue(gone.missing && gone.downloadedCount == 0)
        assertEquals(200, pc.call("DELETE", "/api/outbox").code) // keeps what was not downloaded
        assertEquals(listOf("gone.txt"), st.outbox.map { it.name })
    }

    // ---- PC -> phone

    @Test
    fun oneQuestionForManyFiles() {
        pc.login()
        val t = tickets(request("a.txt" to 3, "../../b:1.txt" to 0, "a.txt" to 4))
        assertEquals(1, phone.questions.size)
        assertEquals(listOf("a.txt", "b_1.txt", "a.txt"), phone.questions[0].files.map { it.name })
        assertEquals(200, pc.call("PUT", "/api/upload/${t[0]}", "one".toByteArray()).code)
        assertEquals(200, pc.call("PUT", "/api/upload/${t[1]}", ByteArray(0)).code)
        assertEquals("a (1).txt", JSONObject(pc.call("PUT", "/api/upload/${t[2]}", "four".toByteArray()).text).getString("name"))
        assertEquals(setOf("a.txt", "b_1.txt", "a (1).txt"), phone.files.saved.keys)
        assertEquals(3, st.received.size)
        assertNull(st.incoming)
    }

    @Test
    fun onlyTheApprovedFileCanBeSent() {
        pc.login()
        val t = tickets(request("photo.jpg" to 4)).single()
        // Version 1.0 took any name and any size once something was approved.
        assertEquals(400, pc.call("PUT", "/api/upload/$t?name=evil.apk", ByteArray(5000)).code)
        assertEquals(400, pc.call("PUT", "/api/upload/$t", ByteArray(3)).code)
        assertEquals(403, pc.call("PUT", "/api/upload/made-up?name=evil.apk", ByteArray(4)).code)
        assertTrue(phone.files.saved.isEmpty())
        assertEquals(200, pc.call("PUT", "/api/upload/$t?name=evil.apk", ByteArray(4)).code)
        assertEquals(setOf("photo.jpg"), phone.files.saved.keys)
        // A second time gives the same answer, not a second file.
        assertEquals(200, pc.call("PUT", "/api/upload/$t", ByteArray(4)).code)
        assertEquals(1, st.received.size)
    }

    @Test
    fun refusedAndTooBig() {
        pc.login()
        phone.answer = { false }
        assertFalse(JSONObject(request("a" to 1).text).getBoolean("accepted"))
        phone.files.free = 60L shl 20
        val a = request("big.iso" to (20L shl 20))
        assertEquals(507, a.code)
        assertEquals(10L shl 20, JSONObject(a.text).getLong("free"))
        assertEquals("not even asked", 1, phone.questions.size)
        assertEquals(400, request("bad" to -1).code)
        assertEquals(400, pc.call("POST", "/api/upload-request", "{}".toByteArray()).code)
        assertTrue(st.pendingUploads.isEmpty())
    }

    @Test
    fun anUploadGoesOnAfterTheConnectionBreaks() {
        pc.login()
        val data = Random(2).nextBytes(900_000)
        val t = tickets(request("film.mp4" to data.size.toLong())).single()
        // 300 000 bytes arrive, then the Wi-Fi is gone.
        val s = Socket("127.0.0.1", phone.port)
        s.getOutputStream().apply {
            write("PUT /api/upload/$t?offset=0 HTTP/1.1\r\nHost: 127.0.0.1\r\nCookie: ${pc.cookie}\r\nContent-Length: ${data.size}\r\n\r\n".toByteArray())
            write(data, 0, 300_000)
            flush()
        }
        fun received() = JSONObject(pc.get("/api/upload/$t").text).getInt("received")
        wait("first part") { received() == 300_000 }
        assertEquals("film.mp4", st.incoming!!.name)
        // The PC comes back while the phone still believes in the old connection.
        val rest = data.copyOfRange(300_000, data.size)
        assertEquals("wrong place", 409, pc.call("PUT", "/api/upload/$t?offset=100", ByteArray(data.size - 100)).code)
        assertEquals(200, pc.call("PUT", "/api/upload/$t?offset=300000", rest).code)
        s.close()
        assertArrayEquals(data, phone.files.saved["film.mp4"])
        assertNull(st.incoming)
    }

    @Test
    fun aCancelledUploadLeavesNothing() {
        pc.login()
        val t = tickets(request("x.bin" to 1000)).single()
        Socket("127.0.0.1", phone.port).use { s ->
            s.getOutputStream().apply {
                write("PUT /api/upload/$t HTTP/1.1\r\nHost: 127.0.0.1\r\nCookie: ${pc.cookie}\r\nContent-Length: 1000\r\n\r\n".toByteArray())
                write(ByteArray(400))
                flush()
            }
            wait("part") { JSONObject(pc.get("/api/upload/$t").text).getInt("received") == 400 }
            assertEquals(200, pc.call("DELETE", "/api/upload/$t").code)
        }
        assertEquals(setOf("x.bin"), phone.files.aborted.toSet())
        assertEquals(404, pc.get("/api/upload/$t").code)
        assertTrue(phone.files.saved.isEmpty() && st.incoming == null)
    }

    // ---- live updates, texts

    @Test
    fun thePageHearsAboutChanges() {
        pc.login()
        Socket("127.0.0.1", phone.port).use { s ->
            s.soTimeout = 5000
            s.getOutputStream().write("GET /api/events HTTP/1.1\r\nHost: 127.0.0.1\r\nCookie: ${pc.cookie}\r\n\r\n".toByteArray())
            val lines = s.getInputStream().bufferedReader()
            fun next(): JSONObject {
                while (true) lines.readLine().let { if (it.startsWith("data: ")) return JSONObject(it.removePrefix("data: ")) }
            }
            assertEquals(0, next().getJSONArray("notes").length())
            assertEquals(200, pc.call("POST", "/api/text", "नमस्ते <b>".toByteArray()).code)
            var got = next()
            while (!got.has("notes")) got = next()
            assertEquals("नमस्ते <b>", got.getJSONArray("notes").getJSONObject(0).getString("text"))
            phone.repo.status("x")
            assertFalse("unchanged texts stay at home", next().has("notes"))
        }
        assertEquals(400, pc.call("POST", "/api/text", "   ".toByteArray()).code)
        assertEquals(200, pc.call("DELETE", "/api/text/${st.notes[0].id}").code)
        assertTrue(st.notes.isEmpty())
    }

    // ---- MB register

    @Test
    fun theRegisterIsShownOnlyWhenAllowed() {
        pc.login()
        runBlocking { phone.mb.addRecord(MbEntryInput("007", "Road", MbAction.ISSUE, "<i>Vinay</i>", "JE", "+91987", "=1+1", true, "1234", byteArrayOf(1))) }
        val o = JSONObject(pc.get("/api/mb").text)
        assertEquals(1, o.getInt("givenCount"))
        val sig = o.getJSONArray("records").getJSONObject(0).getString("signatureFile")
        assertArrayEquals(byteArrayOf(1), pc.get("/api/mb/file/$sig").bytes)
        assertEquals(404, pc.get("/api/mb/file/records.json").code)
        val html = pc.get("/api/mb/report?lang=en").text
        assertTrue(html.contains("&lt;i&gt;Vinay&lt;/i&gt;") && html.contains("/web/print.js"))
        val backup = pc.get("/api/mb/backup.json").text
        val hash = phone.mb.state.value.persons[0].pinHash
        assertNotEquals("", hash)
        assertFalse("PIN hashes stay on the phone", backup.contains(hash))
        phone.showMb = false
        for (p in listOf("/api/mb", "/api/mb/csv", "/api/mb/report", "/api/mb/backup.json", "/api/mb/file/$sig")) assertEquals(p, 403, pc.get(p).code)
    }
}
