package com.wangzan101.mika.voice

import java.io.FileNotFoundException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackIoTest {
    @Test fun historyReadLeavesCallerAndADeletedFileIsNotFatal() = runBlocking {
        val caller = Thread.currentThread()
        var background = false
        val audio = readAudioOrNull {
            background = Thread.currentThread() !== caller
            byteArrayOf(7)
        }
        assertTrue(background)
        assertEquals(7, audio!!.single().toInt())
        assertNull(readAudioOrNull { throw FileNotFoundException() })
        assertNull(readAudioOrNull { byteArrayOf() })
        assertNull(readAudioOrNull { null })
    }

    @Test fun historyReadDoesNotSwallowCancellation() = runBlocking {
        var cancelled = false
        try {
            readAudioOrNull { throw CancellationException("next track") }
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
    }

    @Test fun pcmDrainReturnsAtTheLastFrameAndNeverPollsAfterHandoff() = runTest {
        var frames = 0
        awaitPcmTail(30L, { true }) { frames += 10; frames }
        assertEquals(30, frames)
        awaitPcmTail(1L, { false }) { error("lost ownership") }
        var reads = 0
        awaitPcmTail(50L, { true }) { reads++; 0 }
        assertTrue(reads in 1..134)
        var finished = false
        val old = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            awaitPcmTail(100L, { true }) { 0 }
            finished = true
        }
        old.cancelAndJoin()
        assertFalse(finished)
    }
}
