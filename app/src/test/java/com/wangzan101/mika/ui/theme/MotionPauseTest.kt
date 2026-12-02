package com.wangzan101.mika.ui.theme

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionPauseTest {
    @Test
    fun runsOnlyWhenAllGatesAllowMotion() {
        assertFalse(
            shouldPauseInfiniteMotion(
                reduceMotion = false,
                powerSave = false,
                lifecycleResumed = true,
                visible = true,
            ),
        )
    }

    @Test
    fun pausesWhenReduceMotionPowerSaveBackgroundOrHidden() {
        assertTrue(shouldPauseInfiniteMotion(reduceMotion = true, powerSave = false, lifecycleResumed = true, visible = true))
        assertTrue(shouldPauseInfiniteMotion(reduceMotion = false, powerSave = true, lifecycleResumed = true, visible = true))
        assertTrue(shouldPauseInfiniteMotion(reduceMotion = false, powerSave = false, lifecycleResumed = false, visible = true))
        assertTrue(shouldPauseInfiniteMotion(reduceMotion = false, powerSave = false, lifecycleResumed = true, visible = false))
    }
}
