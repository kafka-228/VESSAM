package com.vessam.music.playback

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class SleepTimerTest {
    @Test fun replacementAndCancellationSuppressOldDeadlines() = runBlocking {
        var clock = 100L
        var deadline: Long? = null
        var expirations = 0
        val waits = Channel<Pair<Long, CompletableDeferred<Unit>>>(Channel.UNLIMITED)
        val timer = SleepTimer(this, { clock }, { deadline = it }, { expirations++ }) { milliseconds ->
            val resume = CompletableDeferred<Unit>()
            waits.send(milliseconds to resume)
            resume.await()
        }
        try {
            timer.schedule(30)
            val (oldDelay, oldWake) = waits.receive()
            assertEquals(30_000L, oldDelay)
            assertEquals(30_100L, deadline)

            clock = 10_100
            timer.schedule(60)
            val (newDelay, newWake) = waits.receive()
            assertEquals(60_000L, newDelay)
            clock = 30_100
            oldWake.complete(Unit)
            yield()
            assertEquals(0, expirations)
            assertEquals(70_100L, deadline)

            timer.cancel()
            clock = 70_100
            newWake.complete(Unit)
            yield()
            assertNull(deadline)
            assertEquals(0, expirations)
        } finally {
            timer.cancel()
        }
    }

    @Test fun countdownExpiresOnceAgainstMonotonicTime() = runBlocking {
        var now = 400L
        var deadline: Long? = null
        val pauses = Channel<Unit>(Channel.UNLIMITED)
        val timer = SleepTimer(this, { now }, { deadline = it }, { pauses.trySend(Unit) }) { milliseconds ->
            now += milliseconds
        }
        timer.schedule(60)
        assertEquals(60_400L, deadline)
        pauses.receive()
        assertNull(deadline)
        assertEquals(60_400L, now)
        assertFalse(pauses.tryReceive().isSuccess)
        assertEquals(2L, secondsRemaining(2300, 1000))
        assertEquals(0L, secondsRemaining(1000, 2300))
    }
}
