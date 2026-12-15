package com.wangzan101.mika.ui.viewer

import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ViewerResourceTest {
    @Test fun cancellationBetweenOpenAndDisplayReleasesOnce() = runBlocking {
        val opened = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val closed = AtomicInteger()
        var displayed = false
        val job = launch {
            withViewerResource(open = {
                opened.complete(Unit)
                withContext(NonCancellable) { finish.await() }
                "document"
            }, close = { closed.incrementAndGet() }) { displayed = true }
        }
        try {
            withTimeout(5_000) { opened.await() }
            job.cancel()
        } finally {
            finish.complete(Unit)
            job.cancelAndJoin()
        }
        assertEquals(1, closed.get())
        assertFalse(displayed)
    }

    @Test fun disposalAndFailureBothReleaseTheAcquiredDocument() = runBlocking {
        val closed = AtomicInteger()
        val displayed = CompletableDeferred<Unit>()
        val job = launch {
            withViewerResource({ "doc" }, { closed.incrementAndGet() }) {
                displayed.complete(Unit)
                awaitCancellation()
            }
        }
        withTimeout(5_000) { displayed.await() }
        job.cancelAndJoin()
        assertEquals(1, closed.get())
        try {
            withViewerResource({ "doc" }, { closed.incrementAndGet() }) { throw IOException() }
        } catch (_: IOException) {}
        assertEquals(2, closed.get())
    }
}
