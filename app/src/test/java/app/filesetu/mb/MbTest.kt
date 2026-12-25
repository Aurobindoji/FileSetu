package app.filesetu.mb

import app.filesetu.core.AppLang
import app.filesetu.core.Formatters
import app.filesetu.core.SafeFile
import app.filesetu.transfer.PinGuard.Verdict
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

class MbTest {
    private val root: File = Files.createTempDirectory("mb").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var now = 0L

    private fun open(name: String = "a") =
        MbRepository(File(root, name), File(root, "cam"), scope, { now }) { from, to -> from.copyTo(to); true }

    @After
    fun clean() {
        scope.cancel()
        root.deleteRecursively()
    }

    private fun entry(mb: String, who: String, act: MbAction = MbAction.ISSUE, pin: String? = null, sig: ByteArray? = null) =
        MbEntryInput(mb, "Work $mb", act, who, "JE", "98765", "", pin != null, pin, sig)

    @Test
    fun whoHasWhat() = runBlocking {
        val m = open()
        assertEquals(3, m.addBooks("8L, 26L, 8l\n", "01 Dec"  ) + m.addBooks("101 - School Wall", ""))
        m.addRecord(entry("26l", "vinay"))
        Thread.sleep(2)
        m.addRecord(entry("26L", "Vinay ", MbAction.RETURN))
        m.addRecord(entry("101", "Amit"))
        m.addRecord(entry("55", "Amit"))
        val s = m.state.value
        assertEquals(listOf(4, 2, 2), listOf(s.stats.totalBooks, s.stats.givenOutCount, s.stats.withMeCount))
        assertTrue(s.isOut("101") && !s.isOut("26L") && !s.isOut("8L"))
        assertEquals(listOf("26L", "26l"), s.timeline("26l").map { it.mbNumber })
        assertEquals(2, s.recordsOf("VINAY").size)
        assertEquals(listOf("Amit", "vinay"), s.persons.map { it.name })
        assertTrue(s.duplicateOf("101", MbAction.ISSUE, "amit")!!.samePerson)
        assertNull(s.duplicateOf("101", MbAction.RETURN, "amit"))
        // Everything is there again after a restart.
        val again = open().let { r -> r.state.first { it.loaded } }
        assertEquals(s.records, again.records)
        assertEquals(s.books, again.books)
    }

    @Test
    fun aNewEntryNeverReplacesARegisterThatIsStillLoading() = runBlocking {
        open().addRecord(entry("1", "a"))
        repeat(20) { i ->
            // The first thing the fresh app does is to save an entry.
            open().addRecord(entry("n$i", "a"))
        }
        assertEquals(21, open().state.first { it.loaded }.records.size)
    }

    @Test
    fun aDamagedFileIsNotLost() = runBlocking {
        val m = open()
        m.addRecord(entry("1", "a"))
        m.addRecord(entry("2", "a"))
        val f = File(root, "a/records.json")
        f.writeText("[{\"id\":")
        val m2 = open()
        assertEquals("the backup is one save older", 1, m2.state.first { it.loaded }.records.size)
        assertTrue(f.parentFile!!.list()!!.any { it.startsWith("records.json.damaged-") })
        // The daily copy brings the rest back.
        m2.addRecord(entry("3", "b"))
        assertEquals(2, open().state.first { it.loaded }.records.size)
    }

    @Test
    fun filesOfOlderVersionsAreRead() = runBlocking {
        File(root, "a").mkdirs()
        File(root, "a/records.json").writeText(
            """[{"id":"r1","mbNumber":"8L","workName":"Road","action":"ISSUE","personName":"vinay","designation":"JE","phone":"9","remarks":"","timestamp":1764750040000,"signatureFile":"sig_r1.png","photoFile":"","pinVerified":true,"receiptCode":"MB-ABCDEF"},
               {"broken":true},{"id":"r2","mbNumber":"9","personName":"x","timestamp":5,"signatureFile":"../records.json"}]""",
        )
        File(root, "a/persons.json").writeText("""[{"name":"Vinay Sharma","pinHash":"${MbCrypto.hashPin("vinay", "1234")}","pinSalt":"vinay"}]""")
        val m = open()
        val s = m.state.first { it.loaded }
        assertEquals(listOf("r1", "r2"), s.records.map { it.id })
        assertEquals(listOf("sig_r1.png", null), s.records.map { it.signatureFile })
        assertEquals("MB-ABCDEF", s.records[0].receiptCode)
        assertEquals("renamed, but the old PIN works", Verdict.OK, m.checkPin(s.persons[0], "1234"))
        // Fixed values: a change here would break every PIN and receipt in use.
        assertEquals("7bd1fc5da3a80497066dc4d9b1b6aeb8058f9b09427600c4045f0f2a3436a206", MbCrypto.hashPin("Amit Kumar", "5678"))
        assertEquals("MB-A420A6", MbCrypto.receiptCode("r1", "8L", "vinay", 1764750040000))
    }

    @Test
    fun pins() = runBlocking {
        val m = open()
        m.addRecord(entry("1", "Amit", pin = "1234"))
        fun amit() = m.state.value.findPerson("amit")!!
        assertEquals(Verdict.OK, m.checkPin(amit(), "1234"))
        repeat(5) { assertEquals(Verdict.WRONG, m.checkPin(amit(), "0000")) }
        assertEquals("no endless guessing", Verdict.WAIT, m.checkPin(amit(), "1234"))
        now += 60_000
        assertEquals(Verdict.OK, m.checkPin(amit(), "1234"))

        assertTrue(m.savePerson("Amit", "Amit Kumar", "AE", ""))
        assertEquals(Verdict.OK, m.checkPin(m.state.value.findPerson("Amit Kumar")!!, "1234"))
        assertEquals("Amit Kumar", m.state.value.records[0].personName)
        assertTrue(m.savePerson(null, "Ravi", "", "", newPin = "9999"))
        assertFalse("taken", m.savePerson("Ravi", "amit kumar", "", ""))
        assertFalse("taken", m.savePerson(null, "RAVI", "", ""))
        m.resetPin("Ravi")
        assertFalse(m.state.value.findPerson("Ravi")!!.hasPin)
        assertEquals("1234", MbCrypto.pinInput("१२३४"))
        assertNull(MbCrypto.pinInput("12a"))
        assertNull(MbCrypto.pinInput("12345"))
    }

    @Test
    fun changedEntriesSaySo() = runBlocking {
        val m = open()
        val r = m.addRecord(entry("1", "Amit", pin = "1234", sig = byteArrayOf(1)))
        assertTrue(m.updateRecord(r))
        assertEquals("nothing changed", 0L, m.state.value.records[0].editedAt)
        assertTrue(m.updateRecord(r.copy(personName = "Ravi")))
        val e = m.state.value.records[0]
        assertTrue(e.editedAt > 0)
        assertTrue(MbExporter.receipt(e, AppLang.EN).contains("Entry changed on"))
        assertEquals(e, open().state.first { it.loaded }.records[0])
        assertFalse(m.updateRecord(r.copy(personName = " ")))
    }

    @Test
    fun books() = runBlocking {
        val m = open()
        m.addRecord(entry("1", "a", sig = byteArrayOf(1)))
        m.addBooks("2", "")
        assertFalse("number in use", m.saveBook("2", MbBook("1", "")))
        assertTrue(m.saveBook("1", MbBook("1A", "New name")))
        assertEquals("1A", m.state.value.records[0].mbNumber)
        val sig = m.state.value.records[0].signatureFile!!
        assertTrue(m.mediaFile(sig)!!.exists())
        m.deleteBook("1A", withHistory = false)
        assertEquals("still in the history", listOf("2", "1A"), m.state.value.allBooks.map { it.mbNumber })
        m.deleteBook("1A", withHistory = true)
        assertEquals(listOf("2"), m.state.value.allBooks.map { it.mbNumber })
        assertNull(m.mediaFile(sig))
        assertEquals(listOf("101" to "", "102" to "", "7" to "Road: north", "8" to "x"), MbRepository.parseBooks("101, 102,\n\n7 - Road: north\n8|x"))
    }

    @Test
    fun aBackupBringsPicturesToANewPhone() = runBlocking {
        val m = open()
        val photo = File(root, "p.jpg").apply { writeBytes(byteArrayOf(9, 9)) }
        val r = m.addRecord(entry("1", "Amit", pin = "1234", sig = byteArrayOf(1, 2, 3)).copy(photo = photo))
        assertFalse("the camera's file is not needed any more", photo.exists())
        val zip = ByteArrayOutputStream().also { MbExporter.zip(m.state.value, m::mediaFile, it) }.toByteArray()

        val fresh = open("b")
        assertEquals(ImportResult(1, 1, 1, 2), fresh.import(zip.inputStream()))
        assertArrayEquals(byteArrayOf(1, 2, 3), fresh.mediaFile(r.signatureFile!!)!!.readBytes())
        assertArrayEquals(byteArrayOf(9, 9), fresh.mediaFile(r.photoFile!!)!!.readBytes())
        assertEquals(Verdict.OK, fresh.checkPin(fresh.state.value.findPerson("Amit")!!, "1234"))
        assertEquals("twice does no harm", ImportResult(0, 0, 0, 0), fresh.import(zip.inputStream()))

        // The JSON backups of version 1.0 still work.
        val old = open("c")
        assertEquals(ImportResult(1, 1, 1), old.import(MbExporter.json(m.state.value, withPins = true).byteInputStream()))
        for (bad in listOf("hello", "{}", "PK\u0003\u0004 nonsense")) {
            try {
                old.import(bad.byteInputStream())
                fail(bad)
            } catch (_: Exception) {
            }
        }
        assertEquals(1, old.state.value.records.size)
    }

    @Test
    fun dailyCopies() = runBlocking {
        val m = open()
        m.addRecord(entry("1", "Amit"))
        // One register at a time, as in the app: two at once would write the same copy together.
        val again = open()
        again.resetPin("nobody") // waits for the loading and the copy that follows it
        // Written on the first start of a day that has something to keep.
        val days = again.autoBackups()
        assertEquals(listOf(Formatters.todayKey()), days)
        again.deleteBook("1", withHistory = true)
        assertEquals(1, again.restoreAuto(days[0]).records)
    }

    @Test
    fun excelGetsTextNotFormulas() = runBlocking {
        val m = open()
        m.addRecord(MbEntryInput("007", "=HYPERLINK(\"x\")", MbAction.ISSUE, "Amit, JE", "", "+91 98765", "-5\nx", false))
        val row = MbExporter.csv(m.state.value, AppLang.EN).toString(Charsets.UTF_8).lines()[1]
        assertTrue(row, row.startsWith("\"=\"\"007\"\"\",\"'=HYPERLINK(\"\"x\"\")\",Given by me,\"Amit, JE\",,\"=\"\"+91 98765\"\"\","))
        assertTrue(row, row.contains(",Manual,'-5 x,MB-"))
        assertEquals("8L", Formatters.csvCell("8L", exact = true))
        assertEquals("1.5 KB", Formatters.bytes(1536))
        val page = MbExporter.standaloneHtml(m.state.value, AppLang.HI) { null }
        assertTrue(page.contains("window.print()") && page.contains("Amit, JE"))
    }

    @Test
    fun safeFile() {
        val f = File(root, "x.json")
        val s = SafeFile(f)
        assertNull(s.load { JSONArray(it) })
        s.save("[1]")
        s.save("[2]")
        assertEquals(2, s.load { JSONArray(it) }!!.getInt(0))
        f.writeBytes(ByteArray(30))
        assertEquals(1, s.load { JSONArray(it) }!!.getInt(0))
        s.save("[3]")
        assertEquals("the good backup stays", "[1]", File(root, "x.json.bak").readText())
    }
}
