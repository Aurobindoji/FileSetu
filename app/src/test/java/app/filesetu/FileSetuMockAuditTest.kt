package app.filesetu

import app.filesetu.core.AppLang
import app.filesetu.core.AppSettings
import app.filesetu.core.AppUpdater
import app.filesetu.core.Formatters
import app.filesetu.mb.MbAction
import app.filesetu.mb.MbBook
import app.filesetu.mb.MbCrypto
import app.filesetu.mb.MbExporter
import app.filesetu.mb.MbRecord
import app.filesetu.mb.MbState
import app.filesetu.mb.MbStats
import app.filesetu.mb.PersonProfile
import app.filesetu.transfer.EndpointKind
import app.filesetu.transfer.FileStorage
import app.filesetu.transfer.HttpsTunnelServer
import app.filesetu.transfer.LocalTls
import app.filesetu.transfer.NetEndpoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import java.security.KeyStore
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory

/**
 * Comprehensive mock-data test suite verifying all FileSetu core, MB Register,
 * PIN crypto, exports, formatting, settings, and in-app updater flows.
 */
class FileSetuMockAuditTest {

    private fun buildMockMbState(): MbState {
        val t0 = 1_764_750_000_000L
        val books = listOf(
            MbBook("8L", "Road Repair Ward 4", "01 Dec 2026", "100", t0),
            MbBook("26L", "Drainage Work Sector 2", "01 Dec 2026", "120", t0 + 1000),
            MbBook("101", "School Boundary Wall", "02 Dec 2026", "80", t0 + 2000),
            MbBook("102", "Water Tank Maintenance", "02 Dec 2026", "100", t0 + 3000),
        )
        val vinayHash = MbCrypto.hashPin("vinay", "1234")
        val amitHash = MbCrypto.hashPin("Amit Kumar", "5678")
        val persons = listOf(
            PersonProfile("vinay", "JE", "9876543210", vinayHash, "vinay", t0),
            PersonProfile("Amit Kumar", "AE", "9123456780", amitHash, "Amit Kumar", t0),
            PersonProfile("Ravi", "Contractor", "", "", "", t0),
        )

        // Exact scenario from user screenshot:
        // Vinay was given 26L & 8L and returned BOTH -> holding 0 MB, 4 total handovers
        // Amit was given 101 and has NOT returned it yet -> holding 1 MB
        // 102 was never handed over -> with me
        val records = listOf(
            MbRecord("r5", "8L", "Road Repair Ward 4", MbAction.RETURN, "vinay", "JE", "9876543210", "", t0 + 50_000, null, null, true, MbCrypto.receiptCode("r5", "8L", "vinay", t0 + 50_000)),
            MbRecord("r4", "8L", "Road Repair Ward 4", MbAction.ISSUE, "vinay", "JE", "9876543210", "", t0 + 40_000, null, null, true, MbCrypto.receiptCode("r4", "8L", "vinay", t0 + 40_000)),
            MbRecord("r3", "101", "School Boundary Wall", MbAction.ISSUE, "Amit Kumar", "AE", "9123456780", "Urgent", t0 + 30_000, "sig_r3.png", null, true, MbCrypto.receiptCode("r3", "101", "Amit Kumar", t0 + 30_000)),
            MbRecord("r2", "26L", "Drainage Work Sector 2", MbAction.RETURN, "vinay", "JE", "9876543210", "", t0 + 20_000, "sig_r2.png", null, false, MbCrypto.receiptCode("r2", "26L", "vinay", t0 + 20_000)),
            MbRecord("r1", "26L", "Drainage Work Sector 2", MbAction.ISSUE, "vinay", "JE", "9876543210", "", t0 + 10_000, "sig_r1.png", null, false, MbCrypto.receiptCode("r1", "26L", "vinay", t0 + 10_000)),
        )

        val sorted = records.sortedByDescending { it.timestamp }
        val latestByMb = LinkedHashMap<String, MbRecord>()
        for (r in sorted) {
            val k = MbCrypto.norm(r.mbNumber)
            if (!latestByMb.containsKey(k)) latestByMb[k] = r
        }
        val allBookKeys = HashSet<String>()
        books.forEach { allBookKeys.add(MbCrypto.norm(it.mbNumber)) }
        latestByMb.keys.forEach { allBookKeys.add(it) }
        val givenIds = latestByMb.values.filter { it.action == MbAction.ISSUE }.mapTo(HashSet()) { it.id }

        val stats = MbStats(
            totalBooks = allBookKeys.size,
            givenOutCount = givenIds.size,
            withMeCount = (allBookKeys.size - givenIds.size).coerceAtLeast(0),
            currentlyGivenRecordIds = givenIds,
            latestByMb = latestByMb,
        )
        return MbState(loaded = true, records = sorted, books = books, persons = persons, stats = stats)
    }

    @Test
    fun vinayHoldingZero_allFourRecordsArePastHistoryNotActiveHolding() {
        val st = buildMockMbState()
        assertEquals(4, st.stats.totalBooks)
        assertEquals(1, st.stats.givenOutCount)
        assertEquals(3, st.stats.withMeCount)
        assertEquals(setOf("r3"), st.stats.currentlyGivenRecordIds)

        val vinayRecords = st.records.filter { MbCrypto.norm(it.personName) == MbCrypto.norm("vinay") }
        val vinayActiveHolding = vinayRecords.filter { it.id in st.stats.currentlyGivenRecordIds }
        val vinayPastHistory = vinayRecords.filterNot { it.id in st.stats.currentlyGivenRecordIds }

        assertEquals(4, vinayRecords.size)
        assertEquals(0, vinayActiveHolding.size)
        assertEquals(4, vinayPastHistory.size)

        // Meanwhile Amit holds MB 101 actively
        val amitRecords = st.records.filter { MbCrypto.norm(it.personName) == MbCrypto.norm("Amit Kumar") }
        val amitActiveHolding = amitRecords.filter { it.id in st.stats.currentlyGivenRecordIds }
        assertEquals(1, amitActiveHolding.size)
        assertEquals("101", amitActiveHolding.first().mbNumber)
    }

    @Test
    fun pinCryptoVerify_wrongPinFails_devanagariDigitsNormalize_saltSurvivesRename() {
        val original = PersonProfile(
            name = "vinay",
            designation = "JE",
            phone = "9876543210",
            pinHash = MbCrypto.hashPin("vinay", "1234"),
            pinSalt = "vinay",
            createdAt = 1L,
        )
        assertTrue(MbCrypto.verifyPin(original, "1234"))
        assertFalse(MbCrypto.verifyPin(original, "0000"))
        assertFalse(MbCrypto.verifyPin(original, "123"))

        // Devanagari numerals normalize cleanly to ASCII digits
        assertEquals("1234", MbCrypto.filterPinInput("१२३४"))
        assertEquals("9087", MbCrypto.filterPinInput("9087"))
        assertNull(MbCrypto.filterPinInput("12345"))
        assertNull(MbCrypto.filterPinInput("12a4"))

        // Renaming person while keeping pinSalt preserves existing PIN validity
        val renamed = original.copy(name = "Vinay Sharma")
        assertTrue(MbCrypto.verifyPin(renamed, "1234"))

        // Resetting PIN clears hash and fails verification
        val reset = original.copy(pinHash = "", pinSalt = "")
        assertFalse(reset.hasPin)
        assertFalse(MbCrypto.verifyPin(reset, "1234"))
    }

    @Test
    fun receiptCodeAndExports_workWithMockData() {
        val st = buildMockMbState()
        val rec = st.records.first()
        assertTrue(rec.receiptCode.startsWith("MB-"))
        assertEquals(9, rec.receiptCode.length)

        val waHi = MbExporter.buildWhatsAppReceipt(rec, AppLang.HI)
        assertTrue(waHi.contains("8L"))
        assertTrue(waHi.contains("vinay"))
        assertTrue(waHi.contains(rec.receiptCode))

        val csv = String(MbExporter.buildCsvBytes(st, AppLang.EN), Charsets.UTF_8)
        assertTrue(csv.contains("MB Number,Work Name,Status"))
        assertTrue(csv.contains("101"))
        assertTrue(csv.contains("Amit Kumar"))

        val html = MbExporter.buildPrintableHtml(st, AppLang.HI, embedImages = false)
        assertTrue(html.contains("8L"))
        assertTrue(html.contains("101"))
        assertTrue(html.contains("window.print()"))

        val backup = MbExporter.buildBackupJson(st)
        assertTrue(backup.contains("filesetu_mb_backup_v1"))
        assertTrue(backup.contains("Amit Kumar"))
    }

    @Test
    fun updaterSemverComparison_handlesMultiDigitAndPrefix() {
        assertTrue(AppUpdater.isNewerVersion("1.0.10", "1.0.9"))
        assertTrue(AppUpdater.isNewerVersion("v1.0.11", "1.0.10"))
        assertTrue(AppUpdater.isNewerVersion("1.1.0", "1.0.99"))
        assertTrue(AppUpdater.isNewerVersion("2.0.0", "1.9.9"))
        assertFalse(AppUpdater.isNewerVersion("1.0.10", "1.0.10"))
        assertFalse(AppUpdater.isNewerVersion("v1.0.9", "1.0.10"))

        // Daily check gating (runs once per calendar day)
        assertTrue(AppUpdater.shouldRunDailyCheck("", "2026-12-03"))
        assertTrue(AppUpdater.shouldRunDailyCheck("2026-12-02", "2026-12-03"))
        assertFalse(AppUpdater.shouldRunDailyCheck("2026-12-03", "2026-12-03"))
    }

    @Test
    fun formattersSettingsAndTransferModels_behaveCorrectly() {
        assertEquals("0 B", Formatters.formatBytes(0))
        assertEquals("512 B", Formatters.formatBytes(512))
        assertEquals("1.5 KB", Formatters.formatBytes(1536))
        assertEquals("2.0 MB", Formatters.formatBytes(2L * 1024 * 1024))
        assertEquals("&lt;b&gt;&amp;&quot;&#39;", Formatters.escapeHtml("<b>&\"'"))
        assertEquals("\"a,b\"", Formatters.escapeCsv("a,b"))

        assertEquals("report_1.pdf", FileStorage.safeName("../../report:1.pdf"))
        val ep = NetEndpoint("10.185.195.51", "wlan1", EndpointKind.HOTSPOT)
        assertEquals("http://10.185.195.51:8080", ep.url(8080))
        assertEquals("https://10.185.195.51:8443", ep.url(8443, https = true))

        val settings = AppSettings()
        assertFalse(settings.useHttps)
        assertTrue(settings.shouldShowBatteryAlert(isBatteryOptimized = true))
        assertFalse(settings.shouldShowBatteryAlert(isBatteryOptimized = false))
        assertFalse(settings.copy(batteryAlertHiddenForever = true).shouldShowBatteryAlert(true))
        assertFalse(settings.copy(batteryAlertHiddenDay = Formatters.todayKey()).shouldShowBatteryAlert(true))
        assertNotNull(stFindHelper(buildMockMbState(), "8l"))
    }

    @Test
    fun localTlsSelfSignedCert_andHttpsTunnel_serveRealHttpsTraffic() {
        val tls = LocalTls.createSelfSignedTls(listOf("10.185.195.51", "192.168.43.1"))
        val cert = tls.certificate
        assertEquals(3, cert.version)
        cert.verify(tls.keyPair.public)
        val sans = cert.subjectAlternativeNames?.map { it[1].toString() }.orEmpty()
        assertTrue("SAN must contain 127.0.0.1", "127.0.0.1" in sans)
        assertTrue("SAN must contain Hotspot IP", "10.185.195.51" in sans)
        assertTrue("SAN must contain localhost", "localhost" in sans)

        // Spin up a tiny loopback HTTP/1.1 mock backend + HttpsTunnelServer
        val backend = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val publicPort = ServerSocket(0).use { it.localPort }
        val backendThread = Thread {
            runCatching {
                backend.accept().use { s ->
                    val reader = s.getInputStream().bufferedReader()
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                    }
                    val body = "FileSetu-TLS-OK"
                    val resp = "HTTP/1.1 200 OK\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body"
                    s.getOutputStream().write(resp.toByteArray(Charsets.UTF_8))
                    s.getOutputStream().flush()
                }
            }
        }.apply { isDaemon = true; start() }

        val tunnel = HttpsTunnelServer(publicPort, backend.localPort, tls.sslContext)
        tunnel.start()
        try {
            val trustKs = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
                load(null, null)
                setCertificateEntry("filesetu", cert)
            }
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
                init(trustKs)
            }
            val clientCtx = SSLContext.getInstance("TLS").apply { init(null, tmf.trustManagers, null) }

            val conn = (URL("https://127.0.0.1:$publicPort/ping").openConnection() as HttpsURLConnection).apply {
                sslSocketFactory = clientCtx.socketFactory
                connectTimeout = 5_000
                readTimeout = 5_000
            }
            assertEquals(200, conn.responseCode)
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            assertEquals("FileSetu-TLS-OK", body)
            conn.disconnect()
        } finally {
            tunnel.stop()
            runCatching { backend.close() }
            runCatching { backendThread.join(1000) }
        }
    }

    private fun stFindHelper(st: MbState, mb: String): MbBook? = st.findBook(mb)
}
