package app.filesetu.transfer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamCountTest {
    @Test
    fun parallelRangePartsCountOnce() {
        // 1000-byte file in two parallel parts of 500
        var r = TransferRepository.streamEnd(1000, activeStreams = 2, sentBytes = 600, deltaBytes = 0, completed = true)
        assertEquals(1, r.first); assertFalse("first part ending is not a whole download", r.third)
        r = TransferRepository.streamEnd(1000, activeStreams = 1, sentBytes = r.second, deltaBytes = 400, completed = true)
        assertEquals(0, r.first); assertEquals(1000L, r.second); assertTrue(r.third)
    }

    @Test
    fun brokenDownloadDoesNotCount() {
        val r = TransferRepository.streamEnd(1000, activeStreams = 1, sentBytes = 300, deltaBytes = 0, completed = false)
        assertFalse(r.third)
    }

    @Test
    fun resumedDownloadCountsWhenTheRestArrives() {
        // resume from offset 700: the stream start sets sentBytes = 700, then 300 more arrive
        val r = TransferRepository.streamEnd(1000, activeStreams = 1, sentBytes = 700, deltaBytes = 300, completed = true)
        assertTrue(r.third)
    }
}
