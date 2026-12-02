package com.wangzan101.mika.proactive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticeOtpRelayTest {
    @Test fun consumesLatestOnceAndExpiresAfterTtl() {
        val relay = NoticeOtpRelay()
        assertFalse(relay.offer("短信", "通知", "明天开会", 1_000L))
        assertTrue(relay.offer("短信", "验证码", "您的验证码是 123456", 2_000L))
        assertTrue(relay.offer("短信", "验证码", "您的验证码是 654321", 3_000L))
        assertEquals(2, relay.size(4_000L))

        val latest = relay.consumeLatest(nowMs = 5_000L)
        assertEquals("654321", latest?.code)
        assertEquals(1, relay.size(5_000L))

        // 超过 120s 后自动过期
        assertNull(relay.consumeLatest(nowMs = 150_000L))
        assertEquals(0, relay.size(150_000L))
    }
}
