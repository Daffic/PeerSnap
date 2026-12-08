package de.daffic.peersnap.messaging

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlushLoopTest {
    private suspend fun await(timeoutMs: Long = 2000, cond: () -> Boolean) =
        withTimeout(timeoutMs) { while (!cond()) delay(5) }

    @Test fun flushesImmediatelyOnStart(): Unit = runBlocking {
        val calls = AtomicInteger()
        val job = CoroutineScope(Dispatchers.Default).launch { FlushLoop(10_000) { calls.incrementAndGet() }.run() }
        await { calls.get() == 1 }
        job.cancelAndJoin()
    }

    @Test fun flushesPeriodically(): Unit = runBlocking {
        val calls = AtomicInteger()
        val job = CoroutineScope(Dispatchers.Default).launch { FlushLoop(40) { calls.incrementAndGet() }.run() }
        await { calls.get() >= 4 }
        job.cancelAndJoin()
    }

    @Test fun pokeTriggersFlushBeforeIntervalElapses(): Unit = runBlocking {
        val calls = AtomicInteger()
        val loop = FlushLoop(60_000) { calls.incrementAndGet() }
        val job = CoroutineScope(Dispatchers.Default).launch { loop.run() }
        await { calls.get() == 1 }
        loop.poke()
        await { calls.get() == 2 }
        job.cancelAndJoin()
    }

    @Test fun pokesDuringFlushAreCoalesced(): Unit = runBlocking {
        val calls = AtomicInteger()
        val loop = FlushLoop(60_000) { calls.incrementAndGet(); delay(150) }
        val job = CoroutineScope(Dispatchers.Default).launch { loop.run() }
        await { calls.get() == 1 }
        repeat(5) { loop.poke() }
        await { calls.get() == 2 }
        delay(400)
        assertEquals(2, calls.get())
        job.cancelAndJoin()
    }

    @Test fun failingFlushDoesNotStopLoop_andIsReported(): Unit = runBlocking {
        val calls = AtomicInteger()
        val errors = AtomicInteger()
        val loop = FlushLoop(30, onError = { errors.incrementAndGet() }) {
            if (calls.incrementAndGet() <= 2) error("db kaputt")
        }
        val job = CoroutineScope(Dispatchers.Default).launch { loop.run() }
        await { calls.get() >= 4 }
        assertEquals(2, errors.get())
        job.cancelAndJoin()
    }

    @Test fun cancellationStopsLoop_evenDuringFlush(): Unit = runBlocking {
        val started = AtomicInteger()
        val loop = FlushLoop(10) { started.incrementAndGet(); delay(60_000) }
        val job = CoroutineScope(Dispatchers.Default).launch { loop.run() }
        await { started.get() == 1 }
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
    }

    @Test fun cancellationFromFlushIsNotSwallowed(): Unit = runBlocking {
        val errors = AtomicInteger()
        val loop = FlushLoop(10, onError = { errors.incrementAndGet() }) { throw CancellationException("stop") }
        val job = CoroutineScope(Dispatchers.Default).launch { loop.run() }
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(0, errors.get())
    }
}
