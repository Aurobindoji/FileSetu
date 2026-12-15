package app.filesetu.transfer

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * Two small files downloaded together: the "stream end" of the second one is emitted while the
 * SSE loop is still writing the snapshot for an earlier event. That event must not be lost, or the
 * PC row stays on "Downloading 0 %" forever.
 */
class SseEventPumpTest {

    private fun repoLikeFlow() = MutableSharedFlow<String>(
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    @Test
    fun eventEmittedDuringSlowWriteIsDelivered() = runBlocking {
        val events = repoLikeFlow()
        val version = AtomicInteger(0)          // stands for the phone's outbox state
        val written = mutableListOf<Int>()      // snapshots the PC received
        val ready = CompletableDeferred<Unit>()
        var running = true

        val pump = launch {
            pumpSseEvents(
                sources = listOf(events, repoLikeFlow()),
                keepRunning = { running },
                keepaliveMs = 5_000L,
                onReady = { written += version.get(); ready.complete(Unit) },
                onBatch = { wantState, _ ->
                    if (wantState) {
                        val snap = version.get()
                        delay(100)              // slow write of the snapshot
                        written += snap
                    }
                },
            )
        }
        ready.await()
        // file 1 start + end, file 2 start, then file 2 end arrives mid-write.
        repeat(3) { version.incrementAndGet(); events.emit("state") }
        delay(30)
        version.incrementAndGet(); events.emit("state")   // file 2 end
        delay(400)
        running = false
        events.emit("state")
        pump.join()

        assertTrue("PC never saw the final state: $written", written.contains(4))
    }

    @Test
    fun mbAndStateBurstIsCoalesced() = runBlocking {
        val state = repoLikeFlow()
        val mb = repoLikeFlow()
        val batches = mutableListOf<Pair<Boolean, Boolean>>()
        val ready = CompletableDeferred<Unit>()
        var running = true
        val pump = launch {
            pumpSseEvents(
                sources = listOf(state, mb),
                keepRunning = { running },
                keepaliveMs = 5_000L,
                onReady = { ready.complete(Unit) },
                onBatch = { s, m -> batches += s to m; delay(50) },
            )
        }
        ready.await()
        state.emit("state"); delay(10)
        repeat(5) { state.emit("state"); mb.emit("mb") }
        delay(200)
        running = false
        state.emit("state")
        pump.join()
        assertEquals(true to false, batches.first())
        assertTrue("burst not coalesced: $batches", batches.size <= 3)
        assertTrue(batches.any { it.second })
    }

    /** The old loop (first() per event) — kept to show the loss this pump fixes. */
    @Test
    fun oldFirstPerEventLoopLosesTheEvent() = runBlocking {
        val events = repoLikeFlow()
        val version = AtomicInteger(0)
        val written = mutableListOf<Int>()
        var running = true
        val loop = launch {
            while (running) {
                withTimeoutOrNull(600) { events.first() } ?: break
                val snap = version.get()
                delay(100)
                written += snap
            }
        }
        delay(50)
        repeat(3) { version.incrementAndGet(); events.emit("state") }
        delay(30)
        version.incrementAndGet(); events.emit("state")
        loop.join()
        running = false
        assertTrue("expected the old loop to miss state 4: $written", !written.contains(4))
    }
}
