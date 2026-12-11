package com.wangzan101.mika.core.device

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class DeviceAccessTest {
    private fun TestScope.access(port: DeviceAccessPort, store: DeviceAccessStore, pollMs: Long = 150, waitMs: Long = 5_000) =
        DeviceAccess(port, store, pollMs, waitMs, monotonicMillis = testScheduler::currentTime)
    private class Store : DeviceAccessStore {
        override var enabled = true
        override var localEnabled = false
        override val credentialConfigured get() = kind != null
        override var attemptBlocked = false
        var kind: CredentialKind? = CredentialKind.Pin
        var last: DeviceCredential? = null
        var beginHook: () -> Unit = {}
        override fun credential() = kind?.let { DeviceCredential(it, if (it == CredentialKind.Pin) "123456".toCharArray() else "Test pass!".toCharArray()).also { last = it } }
        override fun beginAttempt(credential: DeviceCredential): Boolean {
            if (attemptBlocked || !enabled) return false
            attemptBlocked = true
            beginHook()
            return true
        }
        override fun beginLocalAttempt(credential: DeviceCredential): Boolean {
            if (attemptBlocked || !localEnabled) return false
            attemptBlocked = true
            beginHook()
            return true
        }
        override fun completeAttempt(credential: DeviceCredential) { attemptBlocked = false }
    }
    private class Port : DeviceAccessPort {
        var current = DeviceState(false, true, true, true, true, true)
        var wakes = 0
        var dismisses = 0
        var reveals = 0
        var fallbacks = 0
        var entries = 0
        var scans = 0
        var inputWorks = true
        var entryOutcome: CredentialEntry? = null
        var readyTarget = true
        var suspendInput = false
        var falselyReportsWake = false
        var wakeReturns = true
        var revealWorks = true
        var revealSuccessAfter = 1
        var probeReturnsNull = false
        var scanDelay = 0L
        var dismissDelay = 0L
        var revealDelay = 0L
        var stateDelayAfterWake = 0L
        var readsAfterWake = 0
        var wakeHook: () -> Unit = {}
        var dismissHook: () -> Unit = {}
        var targetHook: () -> Unit = {}
        var panelReveal: suspend (Boolean, () -> Boolean) -> Boolean = { _, _ -> false }
        var visibleKind: CredentialKind? = null
        var detect: (() -> CredentialKind?)? = null
        var diagnostics: List<String> = emptyList()
        override suspend fun state(): DeviceState {
            if (wakes > 0) {
                readsAfterWake++
                delay(stateDelayAfterWake)
            }
            return current
        }
        override suspend fun wake(): Boolean {
            wakes++
            if (!falselyReportsWake) current = current.copy(interactive = true)
            wakeHook()
            return wakeReturns
        }
        override suspend fun dismiss(): Boolean {
            dismisses++
            delay(dismissDelay)
            if (!current.secure) current = current.copy(keyguardShowing = false, deviceLocked = false)
            dismissHook()
            return true
        }
        override suspend fun revealCredentialFromLockscreen(afterWake: Boolean, authorized: () -> Boolean) =
            panelReveal(afterWake, authorized)
        override suspend fun revealCredential(): Boolean {
            reveals++
            delay(revealDelay)
            return revealWorks && reveals >= revealSuccessAfter
        }
        override suspend fun revealCredentialFallback(): Boolean { fallbacks++; return true }
        override suspend fun probeCredential(kind: CredentialKind): CredentialProbe? {
            scans++
            delay(scanDelay)
            targetHook()
            if (probeReturnsNull) return null
            val detected = detect?.invoke() ?: visibleKind
            return CredentialProbe(readyTarget && (detected == null || detected == kind), detected, diagnostics)
        }
        override suspend fun enterWithOutcome(credential: DeviceCredential): CredentialEntry =
            entryOutcome ?: super<DeviceAccessPort>.enterWithOutcome(credential)
        override suspend fun enter(credential: DeviceCredential): Boolean {
            entries++
            if (suspendInput) awaitCancellation()
            delay(20)
            if (inputWorks) current = current.copy(keyguardShowing = false, deviceLocked = false)
            return true
        }
    }

    @Test fun aConfirmedPreInputAbortLeavesAutomaticUnlockEnabled() = runTest {
        val p = Port().apply { entryOutcome = CredentialEntry.NotSubmitted }
        val s = Store().apply { localEnabled = true }
        val d = access(p, s)
        assertEquals("unsupported_keyguard", d.unlockLocal().status)
        assertFalse(s.attemptBlocked)
        assertTrue(s.localEnabled)
        assertEquals(0, p.entries)
    }

    @Test fun anUncertainInputNeverAutomaticallyRearms() = runTest {
        val p = Port().apply { entryOutcome = CredentialEntry.Uncertain }
        val s = Store().apply { localEnabled = true }
        val d = access(p, s)
        assertEquals("input_failed", d.unlockLocal().status)
        assertTrue(s.attemptBlocked)
        assertEquals("attempt_blocked", d.unlockLocal().status)
    }

    @Test fun localPermissionDoesNotEnableRemoteAndReportsActualUnlock() = runTest {
        val p = Port(); val s = Store().apply { enabled = false; localEnabled = true }; val d = access(p, s)
        assertEquals("disabled", d.unlock().status)
        val result = d.unlockLocal()
        assertEquals("unlocked", result.status)
        assertTrue(result.performedUnlock)
        assertFalse(s.enabled)
        val alreadyUnlocked = d.unlockLocal()
        assertFalse(alreadyUnlocked.performedUnlock)
        s.localEnabled = false
        assertEquals("disabled", d.unlockLocal().status)
    }

    @Test fun revokingLocalPermissionDuringWakeStopsBeforeCredentialInput() = runTest {
        val s = Store().apply { enabled = false; localEnabled = true }
        val p = Port().apply { wakeHook = { s.localEnabled = false } }
        val result = access(p, s).unlockLocal()
        assertEquals("disabled", result.status)
        assertEquals(0, p.dismisses + p.entries)
        assertFalse(result.performedUnlock)
        assertFalse(s.enabled)
    }

    @Test fun wakingUnlockedScreenIsTrackedForRelock() = runTest {
        val p = Port().apply { current = DeviceState(false, false, false, false, true, true) }
        val s = Store().apply { enabled = false; localEnabled = true }
        val result = access(p, s).unlockLocal()
        assertEquals("unlocked", result.status)
        assertTrue(result.performedUnlock)
        assertEquals(1, p.wakes)
        assertEquals(0, p.dismisses + p.entries)
    }

    @Test fun disabledAndUnavailableNeverSendInput() = runTest {
        val p = Port(); val s = Store(); val d = access(p, s)
        s.enabled = false
        assertEquals("disabled", d.unlock().status)
        s.enabled = true; p.current = p.current.copy(helperAvailable = false)
        assertEquals("helper_unavailable", d.unlock().status)
        p.current = p.current.copy(helperAvailable = true, userUnlocked = false)
        assertEquals("first_unlock_required", d.unlock().status)
        assertEquals(0, p.wakes + p.dismisses + p.entries)
    }

    @Test fun sourceAuthorizationCannotGrantOrChangeTheDevicePermission() = runTest {
        val p = Port(); val s = Store(); val d = access(p, s)
        assertEquals("disabled", d.unlock { false }.status)
        assertTrue(s.enabled)
        s.enabled = false
        assertEquals("disabled", d.unlock { true }.status)
        assertEquals(0, p.wakes + p.dismisses + p.reveals + p.entries)
        assertNull(s.last)
        // 拒绝某个来源不会影响已有的定时任务/MCP 调用。
        s.enabled = true
        assertEquals("unlocked", d.unlock().status)
        assertEquals(1, p.entries)
    }

    @Test fun sourceRevokedWhileQueuedIsCheckedAfterAcquiringTheMutex() = runTest {
        var authorized = true
        val p = Port().apply { suspendInput = true }
        val s = Store(); val d = access(p, s)
        val first = launch { d.unlock() }
        runCurrent()
        val queued = async { d.unlock { authorized } }
        runCurrent()
        authorized = false
        first.cancel(); first.join()
        assertEquals("disabled", queued.await().status)
        assertEquals(1, p.wakes)
        assertEquals(1, p.dismisses)
        assertEquals(1, p.entries)
        assertTrue(s.attemptBlocked)
    }

    @Test fun sourceRevokedDuringWakeDoesNotDismissOrLoadTheCredential() = runTest {
        var authorized = true
        val p = Port().apply { wakeHook = { authorized = false } }
        val s = Store()
        assertEquals("disabled", access(p, s).unlock { authorized }.status)
        assertEquals(1, p.wakes)
        assertEquals(0, p.dismisses + p.reveals + p.entries)
        assertNull(s.last)
        assertFalse(s.attemptBlocked)
    }

    @Test fun sourceRevokedDuringTargetPollingDoesNotRevealOrEnter() = runTest {
        var authorized = true
        var polls = 0
        val p = Port().apply {
            readyTarget = false
            targetHook = { if (++polls == 2) authorized = false }
        }
        val s = Store()
        assertEquals("disabled", access(p, s, 10, 50).unlock { authorized }.status)
        assertEquals(0, p.reveals + p.entries)
        assertFalse(s.attemptBlocked)
        assertTrue(s.last!!.value.all { it == '\u0000' })
    }

    @Test fun sourceRevokedWhenTargetBecomesReadyDoesNotStartAnAttempt() = runTest {
        var authorized = true
        val p = Port().apply { targetHook = { authorized = false } }
        val s = Store()
        assertEquals("disabled", access(p, s).unlock { authorized }.status)
        assertEquals(0, p.entries)
        assertFalse(s.attemptBlocked)
        assertTrue(s.last!!.value.all { it == '\u0000' })
    }

    @Test fun sourceRevokedAfterAttemptReservationKeepsTheLatchWithoutTyping() = runTest {
        var authorized = true
        val p = Port()
        val s = Store().apply { beginHook = { authorized = false } }
        assertEquals("disabled", access(p, s).unlock { authorized }.status)
        assertEquals(0, p.entries)
        assertTrue(s.attemptBlocked)
        assertTrue(s.last!!.value.all { it == '\u0000' })
    }

    @Test fun wakeIsIdempotentAndDoesNotDismissOrEnter() = runTest {
        val p = Port(); val d = access(p, Store())
        repeat(2) { assertEquals("awake", d.wake().status) }
        assertEquals(1, p.wakes)
        assertEquals(0, p.dismisses + p.entries)
    }

    @Test fun commandSuccessDoesNotMeanTheScreenWoke() = runTest {
        val p = Port().apply { falselyReportsWake = true }
        assertEquals("wake_failed", access(p, Store(), 10, 30).wake().status)
        assertEquals(0, p.entries)
    }

    /** 亮屏请求报失败不等于没亮:有的 ROM 上 wake() 返回 false,屏幕却稍后亮起。成败只按系统状态判。 */
    @Test fun wakeReturnValueIsNotTheScreenState() = runTest {
        fun lateLight() = Port().apply {
            wakeReturns = false; falselyReportsWake = true
            wakeHook = { launch { delay(300); current = current.copy(interactive = true) } }
        }
        assertEquals("awake", access(lateLight(), Store()).wake().status)
        val p = lateLight()
        assertEquals("unlocked", access(p, Store()).unlock().status)
        assertEquals(1, p.entries)
        // 报失败且始终没亮:等满时限再报 wake_failed
        val dark = Port().apply { wakeReturns = false; falselyReportsWake = true }
        val start = testScheduler.currentTime
        assertEquals("wake_failed", access(dark, Store(), 10, 30).unlock().status)
        assertTrue(testScheduler.currentTime - start >= 30)
        assertEquals(0, dark.entries)
    }

    @Test fun swipeLockNeedsNoCredential() = runTest {
        val p = Port().apply { current = current.copy(secure = false) }
        val s = Store().apply { kind = null }
        assertEquals("unlocked", access(p, s).unlock().status)
        assertEquals(0, p.entries)
    }

    @Test fun pinAndPasswordAreWipedAfterVerifiedSuccess() = runTest {
        for (kind in CredentialKind.entries) {
            val p = Port(); val s = Store().apply { this.kind = kind }
            assertEquals("unlocked", access(p, s).unlock().status)
            assertEquals(1, p.entries)
            assertFalse(s.attemptBlocked)
            assertTrue(s.last!!.value.all { it == '\u0000' })
            assertFalse(s.last.toString().contains("123456"))
        }
    }

    @Test fun failedAuthenticationIsLatchedAndNeverRetried() = runTest {
        val p = Port().apply { inputWorks = false }; val s = Store(); val d = access(p, s, 10, 30)
        assertEquals("unlock_failed", d.unlock().status)
        assertEquals("attempt_blocked", d.unlock().status)
        assertEquals(1, p.entries)
        assertTrue(s.attemptBlocked)
    }

    @Test fun blockedAttemptCanResumeOnlyWhenUserHasUnlockedPhone() = runTest {
        val p = Port(); val s = Store().apply { attemptBlocked = true }; val d = access(p, s)
        assertEquals("manual_unlock_required", d.resumeAfterUserUnlock().status)
        assertTrue(s.attemptBlocked)
        p.current = p.current.copy(interactive = true, keyguardShowing = false, deviceLocked = false)
        assertEquals("resumed", d.resumeAfterUserUnlock().status)
        assertFalse(s.attemptBlocked)
        assertEquals(0, p.entries)
    }

    @Test fun unknownTargetAndMissingCredentialNeverEnter() = runTest {
        val p = Port().apply { readyTarget = false }; val s = Store(); val d = access(p, s, 10, 30)
        assertEquals("unsupported_keyguard", d.unlock().status)
        assertFalse(s.attemptBlocked)
        s.kind = null
        assertEquals("credential_required", d.unlock().status)
        assertEquals(0, p.entries)
    }

    @Test fun unsupportedKeyguardReturnsDiagnosticsWithoutCredentials() = runTest {
        val p = Port().apply {
            readyTarget = false
            diagnostics = listOf("systemui_windows=1", "field[id=com.android.systemui:id/pinEntry,match=none]")
        }
        val s = Store()
        val result = access(p, s, 10, 30).unlock()
        assertEquals("unsupported_keyguard", result.status)
        assertTrue(p.diagnostics.all { it in result.keyguardDiagnostics })
        assertTrue(result.keyguardDiagnostics.any { it.startsWith("dismiss[") })
        assertEquals(result.keyguardDiagnostics, result.toJson()["keyguard_diagnostics"]?.let { json ->
            (json as kotlinx.serialization.json.JsonArray).map { (it as kotlinx.serialization.json.JsonPrimitive).content }
        })
        val wire = result.toJson().toString()
        assertFalse(wire.contains("123456"))
        assertFalse(s.attemptBlocked)
        assertEquals(0, p.entries)
        assertTrue(s.last!!.value.all { it == '\u0000' })
    }

    @Test fun wrongStoredKindIsReportedWithoutSubmittingOrBlockingTheCredential() = runTest {
        for (stored in CredentialKind.entries) {
            val visible = CredentialKind.entries.single { it != stored }
            val p = Port().apply { visibleKind = visible }
            val s = Store().apply { kind = stored }
            val result = access(p, s, 10, 30).unlock()
            assertEquals("credential_kind_mismatch", result.status)
            assertEquals(stored, result.storedKind)
            assertEquals(visible, result.detectedKind)
            val json = result.toJson()
            assertEquals(kotlinx.serialization.json.JsonPrimitive(stored.name.lowercase()), json["stored_kind"])
            assertEquals(kotlinx.serialization.json.JsonPrimitive(visible.name.lowercase()), json["detected_kind"])
            assertTrue(json["message"].toString().contains("Re-enter"))
            assertFalse(json.toString().contains("123456"))
            assertFalse(json.toString().contains("Test pass!"))
            assertEquals(0, p.entries)
            assertFalse(s.attemptBlocked)
            assertTrue(s.last!!.value.all { it == '\u0000' })
        }
    }

    @Test fun cancellingTypeDetectionWipesTheCredentialWithoutStartingAnAttempt() = runTest {
        val p = Port().apply {
            readyTarget = false
            detect = { throw kotlinx.coroutines.CancellationException("cancelled") }
        }
        val s = Store()
        try {
            access(p, s, 10, 30).unlock()
            fail("cancellation must propagate")
        } catch (_: kotlinx.coroutines.CancellationException) { }
        assertEquals(0, p.entries)
        assertFalse(s.attemptBlocked)
        assertTrue(s.last!!.value.all { it == '\u0000' })
    }

    @Test fun typeDetailsAreAbsentFromOrdinaryStateAndWakeResponses() = runTest {
        val d = access(Port(), Store())
        for (r in listOf(d.state(), d.wake())) {
            assertNull(r.storedKind)
            assertNull(r.detectedKind)
            assertTrue(r.keyguardDiagnostics.isEmpty())
            assertFalse(r.toJson().containsKey("stored_kind"))
            assertFalse(r.toJson().containsKey("detected_kind"))
            assertFalse(r.toJson().containsKey("keyguard_diagnostics"))
            assertFalse(r.toJson().containsKey("message"))
        }
    }

    @Test fun recognizedButUnreadyMatchingFieldStillReportsUnsupported() = runTest {
        val p = Port().apply { readyTarget = false; visibleKind = CredentialKind.Pin }
        val s = Store()
        assertEquals("unsupported_keyguard", access(p, s, 10, 30).unlock().status)
        assertEquals(0, p.entries)
        assertFalse(s.attemptBlocked)
        assertTrue(s.last!!.value.all { it == '\u0000' })
    }

    @Test fun secureKeyguardGetsOneGenericRevealBeforeReportingUnsupported() = runTest {
        val p = Port().apply { readyTarget = false }
        val s = Store()
        val d = access(p, s, 10, 30)
        assertEquals("unsupported_keyguard", d.unlock().status)
        assertEquals(1, p.reveals)
        assertEquals(0, p.entries)
        // 下一次明确调用是新的一次解锁流程,可以重新导航;同一次绝不反复滑。
        assertEquals("unsupported_keyguard", d.unlock().status)
        assertEquals(2, p.reveals)
        assertFalse(s.attemptBlocked)
    }

    @Test fun revealCanExposeTheAlreadyStoredCredentialKind() = runTest {
        val p = Port().apply {
            readyTarget = false
            targetHook = { if (reveals > 0) readyTarget = true }
        }
        val s = Store()
        assertEquals("unlocked", access(p, s, 10, 50).unlock().status)
        assertEquals(1, p.reveals)
        assertEquals(1, p.entries)
        assertFalse(s.attemptBlocked)
    }

    @Test fun biometricFirstPageGetsOneSwipeThenOneFallbackTapBeforeUnsupported() = runTest {
        val p = Port().apply { readyTarget = false }
        val s = Store()
        assertEquals("unsupported_keyguard", access(p, s, 10, 30).unlock().status)
        assertEquals(1, p.reveals)
        assertEquals(1, p.fallbacks)
        assertEquals(0, p.entries)
        assertFalse(s.attemptBlocked)
    }

    @Test fun fallbackTapCanExposeTheCredentialKind() = runTest {
        val p = Port().apply {
            readyTarget = false
            targetHook = { if (fallbacks > 0) readyTarget = true }
        }
        val s = Store()
        assertEquals("unlocked", access(p, s, 10, 50).unlock().status)
        assertEquals(1, p.reveals)
        assertEquals(1, p.fallbacks)
        assertEquals(1, p.entries)
        assertFalse(s.attemptBlocked)
    }

    @Test fun productionWaitAllowsRevealAnimationBeforeFallbackTap() = runTest {
        var sawSecondPollAfterReveal = false
        var calls = 0
        val p = Port().apply {
            readyTarget = false
            targetHook = {
                calls++
                // 即使上滑后延迟两拍（动画未完）才露出密码框，也不应提前误触发回退点击
                if (reveals == 1 && calls >= 4) {
                    sawSecondPollAfterReveal = true
                    readyTarget = true
                }
            }
        }
        val res = access(p, Store(), pollMs = 150, waitMs = 5_000).unlock()
        assertEquals("unlocked", res.status)
        assertTrue(sawSecondPollAfterReveal)
        assertEquals(1, p.reveals)
        assertEquals(0, p.fallbacks)
    }

    @Test fun readyKeyguardIsNotSwipedOrTapped() = runTest {
        val p = Port()
        assertEquals("unlocked", access(p, Store(), 10, 30).unlock().status)
        assertEquals(0, p.reveals)
        assertEquals(0, p.fallbacks)
        assertEquals(1, p.entries)
    }

    @Test fun readyOrManuallyUnlockedKeyguardIsNotNeedlesslySwiped() = runTest {
        val ready = Port()
        assertEquals("unlocked", access(ready, Store(), 10, 30).unlock().status)
        assertEquals(0, ready.reveals)
        val manual = Port().apply {
            readyTarget = false
            targetHook = { current = current.copy(keyguardShowing = false, deviceLocked = false) }
        }
        assertEquals("unlocked", access(manual, Store(), 10, 30).unlock().status)
        assertEquals(0, manual.reveals)
        assertEquals(0, manual.entries)
    }

    @Test fun concurrentRequestsSubmitTheCredentialOnlyOnce() = runTest {
        val p = Port(); val d = access(p, Store())
        val a = async { d.unlock() }; val b = async { d.unlock() }
        assertEquals("unlocked", a.await().status)
        assertEquals("unlocked", b.await().status)
        assertEquals(1, p.entries)
    }

    @Test fun manualUnlockWhileWaitingForTheCredentialPageDoesNotType() = runTest {
        val p = Port().apply {
            readyTarget = false
            targetHook = { current = current.copy(keyguardShowing = false, deviceLocked = false) }
        }
        val s = Store()
        assertEquals("unlocked", access(p, s, 10, 30).unlock().status)
        assertEquals(0, p.entries)
        assertFalse(s.attemptBlocked)
        assertTrue(s.last!!.value.all { it == '\u0000' })
    }

    @Test fun disablingWhileWaitingForTheCredentialPageStopsBeforeInput() = runTest {
        val s = Store(); val p = Port().apply { readyTarget = false; targetHook = { s.enabled = false } }
        assertEquals("disabled", access(p, s, 10, 30).unlock().status)
        assertEquals(0, p.entries)
        assertFalse(s.attemptBlocked)
    }

    @Test fun cancellationAfterStartingInputKeepsTheLatchAndWipesTheCredential() = runTest {
        val p = Port().apply { suspendInput = true }; val s = Store(); val d = access(p, s)
        val job = launch { d.unlock() }
        runCurrent()
        assertEquals(1, p.entries)
        job.cancel(); job.join()
        assertTrue(s.attemptBlocked)
        assertTrue(s.last!!.value.all { it == '\u0000' })
    }

    @Test fun lockscreenPanelActionCanRevealCredentialBeforeDismiss() = runTest {
        val p = Port().apply {
            readyTarget = false
            panelReveal = { _, _ -> readyTarget = true; true }
        }
        val result = access(p, Store(), 10, 50).unlock()
        assertEquals("unlocked", result.status)
        assertEquals(0, p.dismisses + p.reveals + p.fallbacks)
        assertEquals(1, p.entries)
    }

    @Test fun panelActionWithoutVisibleCredentialsUsesExistingDismissThenProbesAgain() = runTest {
        val p = Port().apply {
            current = current.copy(interactive = false)
            readyTarget = false
            panelReveal = { _, _ -> true }
            dismissHook = { readyTarget = true }
        }
        val result = access(p, Store().apply { localEnabled = true }).unlockLocal()
        assertEquals("unlocked", result.status)
        assertEquals(1, p.wakes)
        assertEquals(1, p.dismisses)
        assertEquals(0, p.reveals + p.fallbacks)
        assertEquals(1, p.entries)
    }

    @Test fun unsuccessfulPanelNavigationNeverSubmitsIntoAnUnrecognizedScreen() = runTest {
        val p = Port().apply {
            readyTarget = false
            panelReveal = { _, _ -> true }
        }
        val s = Store()
        assertEquals("unsupported_keyguard", access(p, s).unlock().status)
        assertEquals(1, p.dismisses)
        assertEquals(0, p.entries)
        assertFalse(s.attemptBlocked)
    }

    @Test fun failedRevealSwipeRetriesOnceBeforeFallbackTap() = runTest {
        val p = Port().apply {
            readyTarget = false
            revealWorks = false
        }
        val result = access(p, Store(), 10, 60).unlock()
        assertEquals("unsupported_keyguard", result.status)
        assertEquals(2, p.reveals)
        assertEquals(1, p.fallbacks)
        assertTrue(result.keyguardDiagnostics.any { it.startsWith("reveal_credential[sent=false,") && "attempts=2" in it })
    }

    @Test fun screenOffKeepsLastInteractiveProbeDiagnostics() = runTest {
        val p = Port().apply {
            readyTarget = false
            targetHook = {
                diagnostics = listOf("systemui_windows=$scans")
                if (scans == 2) current = current.copy(interactive = false)
            }
        }
        val failed = access(p, Store(), 10, 50).unlock()
        assertEquals("unsupported_keyguard", failed.status)
        assertEquals(false, failed.state?.interactive)
        assertTrue("systemui_windows=2" in failed.keyguardDiagnostics)
        assertFalse("keyguard_not_active" in failed.keyguardDiagnostics)
    }

    @Test fun unlockCompletedDuringFinalProbeReturnsUnlocked() = runTest {
        val p = Port().apply {
            readyTarget = false
            scanDelay = 10
            targetHook = {
                if (scans >= 2) current = current.copy(keyguardShowing = false, deviceLocked = false)
            }
        }
        val result = access(p, Store(), 10, 30).unlock()
        assertEquals("unlocked", result.status)
        assertEquals(2, p.scans)
        assertEquals(0, p.entries)
    }
}
