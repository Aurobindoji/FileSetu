package app.filesetu.core

import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * A text file that must not get lost. A save is flushed to the storage and then takes the place of
 * the old file in one step; the old one stays as `.bak`. A file that makes no sense is put aside as
 * `.damaged-<time>`, never overwritten, and the backup is used.
 */
class SafeFile(private val file: File) {
    private val bak = beside(".bak")

    private fun beside(suffix: String) = File(file.parentFile, file.name + suffix)

    /** [parse] must throw on text that is not the expected file. Null when there is nothing at all. */
    fun <T> load(parse: (String) -> T): T? {
        if (file.exists()) {
            runCatching { parse(file.readText()) }.onSuccess { return it }
            file.renameTo(beside(".damaged-${System.currentTimeMillis()}"))
        }
        return if (bak.exists()) runCatching { parse(bak.readText()) }.getOrNull() else null
    }

    @Throws(IOException::class)
    fun save(text: String) {
        file.parentFile?.mkdirs()
        val tmp = beside(".tmp")
        FileOutputStream(tmp).use {
            it.write(text.toByteArray())
            it.fd.sync()
        }
        // The only moment without the file; `load` then takes the backup.
        if (file.exists()) replace(file, bak)
        replace(tmp, file)
    }

    private fun replace(from: File, to: File) {
        if (from.renameTo(to)) return
        to.delete() // Windows does not rename over an existing file
        if (!from.renameTo(to)) throw IOException("cannot write ${to.name}")
    }
}
