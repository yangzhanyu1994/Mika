package com.wangzan101.mika.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class OfflineVoicePackTest {
    @Test
    fun parseContentRangeTotalParsesStandardAndFallbackHeaders() {
        assertEquals(1024L, parseContentRangeTotal("bytes 100-199/1024", existingBytes = 100L, contentLength = 100L))
        assertEquals(500L, parseContentRangeTotal("bytes 100-499/*", existingBytes = 100L, contentLength = 400L))
        assertEquals(300L, parseContentRangeTotal(null, existingBytes = 100L, contentLength = 200L))
        assertEquals(0L, parseContentRangeTotal("invalid", existingBytes = 100L, contentLength = -1L))
    }

    @Test
    fun totalApproxSizeMbCountsOnlyMissingComponents() {
        assertEquals(
            LocalSpeechModels.APPROX_SIZE_MB + LocalTtsModelId.KokoroV11.approxSizeMb,
            totalApproxSizeMb(OfflineVoicePackTier.Standard, speechReady = false, ttsReady = false),
        )
        assertEquals(
            LocalTtsModelId.MeloZhEn.approxSizeMb,
            totalApproxSizeMb(OfflineVoicePackTier.Compact, speechReady = true, ttsReady = false),
        )
        assertEquals(
            0,
            totalApproxSizeMb(OfflineVoicePackTier.Standard, speechReady = true, ttsReady = true),
        )
    }
}
