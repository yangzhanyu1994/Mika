package com.wangzan101.mika.settings

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test

class McpStartupRefreshTest {
    @Test fun quitSkipsProcessStartAndCancelsProbeUntilExplicitResume() = runBlocking {
        var calls = 0
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val resumed = CompletableDeferred<Unit>()
        val events = flow {
            emit(true)
            emit(true)
            assertEquals(0, calls)
            emit(false)
            started.await()
            emit(false)
            emit(true)
            stopped.await()
            assertEquals(1, calls)
            emit(false)
            resumed.await()
        }
        withTimeout(5_000) {
            refreshWhileRunning(events) {
                calls++
                if (calls == 1) {
                    started.complete(Unit)
                    try { awaitCancellation() } finally { stopped.complete(Unit) }
                } else {
                    resumed.complete(Unit)
                }
            }
        }
        assertEquals(2, calls)
    }
}
