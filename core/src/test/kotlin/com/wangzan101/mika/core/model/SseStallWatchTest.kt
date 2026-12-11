package com.wangzan101.mika.core.model

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SseStallWatchTest {
    @Test fun timesOutWhenOnlyKeepalivesContinue() {
        var now = 0L
        val watch = SseStallWatch(5_000) { now }
        now = 9_999
        assertNull(watch.stalled())
        now = 10_000
        assertNotNull(watch.stalled())
    }

    @Test fun realDataResetsTheWindowAndZeroDisablesIt() {
        var now = 0L
        val watch = SseStallWatch(5_000) { now }
        val disabled = SseStallWatch(0) { now }
        now = 9_500
        watch.onData()
        now = 19_499
        assertNull(watch.stalled())
        now = 19_500
        assertNotNull(watch.stalled())
        assertNull(disabled.stalled())
    }
}
