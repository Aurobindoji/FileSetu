package app.filesetu

import app.filesetu.mb.MbAction
import app.filesetu.mb.MbEntryInput
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The PC page without a phone: the real server with some sample files, for as long as
 * `FILESETU_DEV_SECONDS` says. See "Building from source" in the README.
 */
class DevServer {
    @Test
    fun run() {
        val seconds = System.getenv("FILESETU_DEV_SECONDS")?.toLongOrNull() ?: 0
        assumeTrue(seconds > 0)
        Phone(port = 8765).use { phone ->
            phone.files.content["अनुमान_2026.pdf"] = ByteArray(3_000_000)
            phone.files.content["photo 01.jpg"] = ByteArray(1200) { it.toByte() }
            phone.repo.addPicked(phone.files.content.keys.toList())
            phone.repo.addNote("देखें: https://example.com/a?b=1 <script>alert(1)</script>", fromPc = false)
            runBlocking {
                phone.mb.addBooks("8L - Road Repair Ward 4\n26L - Drainage", "")
                phone.mb.addRecord(MbEntryInput("8L", "", MbAction.ISSUE, "Vinay", "JE", "9876543210", "", true, "1234"))
                phone.mb.addRecord(MbEntryInput("101", "School Wall", MbAction.ISSUE, "Amit", "AE", "", "Urgent", false))
                phone.mb.addRecord(MbEntryInput("101", "", MbAction.RETURN, "Amit", "AE", "", "", false))
            }
            // A file called "no..." is refused, everything else accepted after a moment.
            phone.answer = { req ->
                Thread { Thread.sleep(700); phone.repo.answer(req.id, req.files.none { it.name.startsWith("no") }) }.start()
                null
            }
            val info = File("build/dev-server.txt")
            info.writeText("http://localhost:${phone.port} PIN ${phone.repo.state.value.pin}")
            println(info.readText())
            Thread.sleep(seconds * 1000)
            info.delete()
        }
    }
}
