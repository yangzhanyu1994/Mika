package com.wangzan101.mika.task

import com.wangzan101.mika.core.access.AppAccessDenied
import com.wangzan101.mika.core.run.RunOrigin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskRunPhoneGatesTest {
    @Test fun onlyLockedTriggersWithMcpDeferPhoneOpening() {
        for (origin in RunOrigin.entries.filterNot { it == RunOrigin.Trigger }) {
            assertFalse(deferTaskPhoneOpening(origin, { error("unexpected MCP lookup") }) { error("unexpected refresh") })
        }
        assertFalse(deferTaskPhoneOpening(RunOrigin.Trigger, { false }) { error("unexpected refresh") })
        assertFalse(deferTaskPhoneOpening(RunOrigin.Trigger, { true }) { false })
        assertTrue(deferTaskPhoneOpening(RunOrigin.Trigger, { true }) { true })
    }

    @Test fun smsPrivacyShortCircuitsAndAccessIsCheckedForEveryPreview() = runTest {
        assertFalse(taskPhonePreviewAllowed(true) { error("no access lookup for private images") })
        var blocked = false
        suspend fun checkAccess() {
            yield()
            if (blocked) throw AppAccessDenied("app_blocked", "example.fake")
        }
        assertTrue(taskPhonePreviewAllowed(false) { checkAccess() })
        blocked = true
        assertFalse(taskPhonePreviewAllowed(false) { checkAccess() })
    }

    @Test fun cancellationEscapesThePreviewCheck() = runTest {
        val stop = CancellationException("stopped")
        val result = runCatching { taskPhonePreviewAllowed(false) { yield(); throw stop } }
        assertSame(stop, result.exceptionOrNull())
    }
}
