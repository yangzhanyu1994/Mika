package com.wangzan101.mika.voice

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** History files can disappear between showing a card and tapping play. */
internal suspend fun readAudioOrNull(read: suspend () -> ByteArray?): ByteArray? =
    withContext(Dispatchers.IO) {
        try {
            read()?.takeIf { it.isNotEmpty() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

/** Bounded drain of one PCM stream. Keep the head unsigned and never delay after handoff. */
internal suspend fun awaitPcmTail(total: Long, owns: () -> Boolean, head: () -> Int) {
    repeat(134) {
        if (!owns() || (head().toLong() and 0xFFFF_FFFFL) >= total) return
        delay(30)
    }
}
