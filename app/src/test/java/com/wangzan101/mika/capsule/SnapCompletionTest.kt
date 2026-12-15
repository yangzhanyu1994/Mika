package com.wangzan101.mika.capsule

import org.junit.Assert.assertEquals
import org.junit.Test

class SnapCompletionTest {
    @Test fun synchronousEndAfterCancellationNeverReentersPlacement() {
        var placements = 0
        SnapCompletion().apply {
            cancel()
            end { placements++ }
        }
        assertEquals(0, placements)
        SnapCompletion().apply {
            end { placements++ }
            end { placements++ }
        }
        assertEquals(1, placements)
    }
}
