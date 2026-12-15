package com.wangzan101.mika.cap.phone.a11y

import com.wangzan101.mika.core.resource.ResourceScope
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SpillTapWatchTest {
    @Test fun armsImmediatelyAndExtendsOneSubscriptionAcrossTheOldDeadline() = runTest {
        val events = MutableSharedFlow<Int>(extraBufferCapacity = 4)
        val watch = SpillTapWatch(events, 2, { testScheduler.currentTime }, StandardTestDispatcher(testScheduler))
        try {
            watch.arm(10)
            assertEquals(1, events.subscriptionCount.value)
            assertTrue(events.tryEmit(1))
            advanceTimeBy(10)
            // The old timer is runnable, but hasn't decided to retire this window yet.
            watch.arm(20)
            watch.arm(15)
            runCurrent()
            assertEquals(1, events.subscriptionCount.value)
            assertEquals(listOf(1), watch.snapshot())
            advanceTimeBy(6)
            assertTrue(events.tryEmit(2))
            assertTrue(events.tryEmit(3))
            runCurrent()
            assertEquals(listOf(2, 3), watch.snapshot())
            advanceTimeBy(4)
            runCurrent()
            assertEquals(0, events.subscriptionCount.value)
            watch.arm(30)
            assertEquals(1, events.subscriptionCount.value)
        } finally {
            watch.close()
            runCurrent()
        }
        assertEquals(0, events.subscriptionCount.value)
    }

    @Test fun closeDropsQueuedTapBeforeDispatcherResumes() = runTest {
        val events = MutableSharedFlow<Int>(extraBufferCapacity = 1)
        val watch = SpillTapWatch(events, 2, { testScheduler.currentTime }, StandardTestDispatcher(testScheduler))
        watch.arm(1000)
        assertTrue(events.tryEmit(1))
        watch.close()
        runCurrent()
        assertTrue(watch.snapshot().isEmpty())
        assertEquals(0, events.subscriptionCount.value)
    }

    @Test fun cancelledOwnerDisposesHistoryAndCannotBeRearmed() = runTest {
        val events = MutableSharedFlow<Int>(extraBufferCapacity = 4)
        val watch = SpillTapWatch(events, 2, { testScheduler.currentTime }, StandardTestDispatcher(testScheduler))
        val owner = launch {
            val resources = ResourceScope()
            try {
                resources.acquire(EmptyCoroutineContext, SpillTapWatch<Int>::close) { watch }.arm(1000)
                awaitCancellation()
            } finally {
                resources.close()
            }
        }
        runCurrent()
        assertEquals(1, events.subscriptionCount.value)
        assertTrue(events.tryEmit(1))
        runCurrent()
        assertEquals(listOf(1), watch.snapshot())
        owner.cancelAndJoin()
        runCurrent()
        assertEquals(0, events.subscriptionCount.value)
        assertTrue(watch.snapshot().isEmpty())
        watch.close()
        watch.arm(2000)
        assertEquals(0, events.subscriptionCount.value)
    }
}
