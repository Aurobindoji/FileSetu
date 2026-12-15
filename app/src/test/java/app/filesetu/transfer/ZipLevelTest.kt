package app.filesetu.transfer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZipLevelTest {
    @Test
    fun alreadyCompressedFilesAreStored() {
        assertTrue(isAlreadyCompressed("IMG_0001.JPG"))
        assertTrue(isAlreadyCompressed("video.mp4"))
        assertTrue(isAlreadyCompressed("app-release.apk"))
        assertFalse(isAlreadyCompressed("notes.txt"))
        assertFalse(isAlreadyCompressed("drawing.dwg"))
        assertFalse(isAlreadyCompressed("README"))
    }
}
