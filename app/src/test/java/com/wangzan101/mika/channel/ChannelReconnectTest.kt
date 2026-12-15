package com.wangzan101.mika.channel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelReconnectTest {
    @Test fun normalShortSessionsAndFailedHandshakesShareTheSameBackoff() {
        var now = 0L
        val retry = ChannelReconnect({ now }, { 0L })
        for (expected in listOf(1000L, 2000L, 4000L, 8000L, 16000L, 32000L, 60000L, 60000L)) {
            retry.connected()
            now += 9_999L
            assertFalse(retry.stable())
            assertEquals(expected, retry.nextDelay())
        }
        assertEquals(60_000L, retry.nextDelay())
        retry.connected()
        now += 10_000L
        assertTrue(retry.stable())
        assertEquals(1_000L, retry.nextDelay())
        assertFalse(retry.stable())
        assertEquals(1_000L, retry.nextDelay())
        assertEquals(2_000L, retry.nextDelay())
    }
}
