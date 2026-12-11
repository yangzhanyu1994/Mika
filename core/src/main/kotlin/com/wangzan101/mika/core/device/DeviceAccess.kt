package com.wangzan101.mika.core.device

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 主屏状态,与 Agent 的虚拟屏无关。读不到状态时由端口报错,不推定已解锁。 */
data class DeviceState(val interactive: Boolean, val keyguardShowing: Boolean, val deviceLocked: Boolean,
    val secure: Boolean, val helperAvailable: Boolean, val userUnlocked: Boolean) {
    val ready: Boolean get() = interactive && !keyguardShowing && !deviceLocked && userUnlocked
}

enum class CredentialKind { Pin, Password }

/** NotSubmitted is only for a local abort before calling the input helper. */
enum class CredentialEntry { Dispatched, NotSubmitted, Uncertain }

/** 一次亮屏扫描的结果。诊断只含受限的技术属性,不含屏上文字或凭据。 */
data class CredentialProbe(val ready: Boolean, val detectedKind: CredentialKind? = null,
    val diagnostics: List<String> = emptyList())

/** 凭据只在本机确定性流程内短暂存在;不提供带原文的 toString。用完擦除。 */
class DeviceCredential(val kind: CredentialKind, val value: CharArray, val revision: String = "") : AutoCloseable {
    override fun close() { value.fill('\u0000') }
    override fun toString() = "DeviceCredential($kind, redacted)"

    companion object {
        fun valid(kind: CredentialKind, value: CharArray): Boolean = when (kind) {
            CredentialKind.Pin -> value.size in 4..16 && value.all { it in '0'..'9' }
            CredentialKind.Password -> value.size in 4..64 && value.all { it in ' '..'~' }
        }
    }
}

/** 平台适配:唤醒、显示系统凭据页、确认输入目标、输入。绝不改变系统锁屏凭据。 */
interface DeviceAccessPort {
    suspend fun state(): DeviceState
    /** 尽力发出亮屏请求。返回值只反映请求是否发出,屏幕是否亮起由调用方读 [state] 判断。 */
    suspend fun wake(): Boolean
    suspend fun dismiss(): Boolean
    /** 系统锁屏面板暴露显式的凭据导航动作时,可在 dismiss 改变面板之前先尝试一次。 */
    suspend fun revealCredentialFromLockscreen(afterWake: Boolean, authorized: () -> Boolean): Boolean = false
    /** 安全锁屏还停在通知/指纹页时,尝试一次通用的系统导航来露出凭据页;不识别文字,不输入凭据。 */
    suspend fun revealCredential(): Boolean = false
    /** 上滑后仍是生物识别优先页、没有凭据框时,做一次通用的回退点击;找不到目标就不动。 */
    suspend fun revealCredentialFallback(): Boolean = false
    /** 使用同一次扫描确认目标,并保留识别结果与诊断;屏幕或锁屏不再活动时返回 null。 */
    suspend fun probeCredential(kind: CredentialKind): CredentialProbe?
    suspend fun enter(credential: DeviceCredential): Boolean
    suspend fun enterWithOutcome(credential: DeviceCredential): CredentialEntry =
        if (enter(credential)) CredentialEntry.Dispatched else CredentialEntry.Uncertain
}

/** 许可和凭据来自手机设置,电脑不能修改。输入前持久化占位,失败/取消/崩溃后不再自动重试。 */
interface DeviceAccessStore {
    val enabled: Boolean
    val localEnabled: Boolean get() = false
    fun beginLocalAttempt(credential: DeviceCredential): Boolean = false
    val credentialConfigured: Boolean
    val attemptBlocked: Boolean
    fun credential(): DeviceCredential?
    fun beginAttempt(credential: DeviceCredential): Boolean
    fun completeAttempt(credential: DeviceCredential)
}

data class DeviceAccessResult(val status: String, val state: DeviceState?, val enabled: Boolean,
    val credentialConfigured: Boolean, val attemptBlocked: Boolean,
    val storedKind: CredentialKind? = null, val detectedKind: CredentialKind? = null,
    val keyguardDiagnostics: List<String> = emptyList(), val performedUnlock: Boolean = false)

/** 整个进程共用一份。并发调用串行化,成功依据系统状态,不依据按键或命令的返回码。 */
class DeviceAccess(private val port: DeviceAccessPort, private val store: DeviceAccessStore,
    private val pollMs: Long = 150, private val waitMs: Long = 5_000,
    private val monotonicMillis: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private val mutex = Mutex()

    suspend fun state(): DeviceAccessResult {
        val s = read()
        return result(if (s == null) "device_unavailable" else "state", s)
    }

    /** Resume one safe attempt only after the phone is already unlocked by its user. */
    suspend fun resumeAfterUserUnlock(): DeviceAccessResult = mutex.withLock {
        val current = read() ?: return@withLock result("device_unavailable")
        if (!current.ready) return@withLock result("manual_unlock_required", current)
        val credential = store.credential() ?: return@withLock result("credential_required", current)
        credential.use { store.completeAttempt(it) }
        result("resumed", current)
    }

    suspend fun wake(): DeviceAccessResult = mutex.withLock {
        prepare()?.let { return@withLock it }
        val before = read() ?: return@withLock result("device_unavailable")
        if (before.interactive) return@withLock result("awake", before)
        // wake() 的返回只说明亮屏请求有没有发出去,不代表屏幕亮没亮:无论返回什么都按系统状态等它亮起再判。
        port.wake()
        val after = await { it.interactive }
        result(if (after?.interactive == true) "awake" else "wake_failed", after)
    }

    /** 来源授权只能进一步收窄本机总开关；等待锁和系统界面后、每次操作前都重新核对。 */
    suspend fun unlock(authorized: () -> Boolean = { true }): DeviceAccessResult = unlockUsing(false, authorized)
    suspend fun unlockLocal(authorized: () -> Boolean = { true }): DeviceAccessResult = unlockUsing(true, authorized)

    private suspend fun unlockUsing(local: Boolean, authorized: () -> Boolean): DeviceAccessResult = mutex.withLock {
        fun allowed() = (if (local) store.localEnabled else store.enabled) && authorized()
        prepare(authorized, local)?.let { return@withLock it }
        var now = read() ?: return@withLock result("device_unavailable")
        if (now.ready) return@withLock result("unlocked", now)
        var woke = false
        if (!now.interactive) {
            if (!allowed()) return@withLock result("disabled", now)
            port.wake() // 同上:返回值不当作屏幕状态,下面按 interactive 等
            woke = true
            now = await { !allowed() || it.interactive } ?: return@withLock result("device_unavailable")
            if (!allowed()) return@withLock result("disabled", now)
            if (!now.interactive) return@withLock result("wake_failed", now)
        }
        if (!allowed()) return@withLock result("disabled", now)
        if (local && now.ready) return@withLock result("unlocked", now, performedUnlock = woke)
        val wasSecure = now.secure
        // 从锁屏面板动作/dismiss 起共用一份单调时钟预算，避免慢步子把实际等待拉长，并记录每一步导航耗时。
        val budget = WaitBudget()
        val steps = linkedMapOf<String, NavigationStep>()
        suspend fun navigate(name: String, action: suspend () -> Boolean): Boolean {
            val started = budget.elapsedMillis()
            val sent = action()
            val prev = steps[name]
            steps[name] = NavigationStep(sent, (prev?.elapsedMillis ?: 0L) + (budget.elapsedMillis() - started), (prev?.attempts ?: 0) + 1)
            return sent
        }
        fun navigationDiagnostics() = steps.map { (name, step) ->
            "$name[sent=${step.sent},elapsed_ms=${step.elapsedMillis},attempts=${step.attempts}]"
        }
        val panelActionSent = wasSecure && budget.hasTime() && allowed() && navigate("reveal_credential_from_lockscreen") {
            port.revealCredentialFromLockscreen(woke) { budget.hasTime() && allowed() }
        }
        if (!panelActionSent && !retrying(budget, enabled = woke, ::allowed) { navigate("dismiss", port::dismiss) }) {
            if (!allowed()) return@withLock result("disabled", now)
            return@withLock result("dismiss_failed", read() ?: now, keyguardDiagnostics = navigationDiagnostics())
        }
        now = await(budget, now) { !allowed() || it.ready || it.secure && it.keyguardShowing }
            ?: return@withLock result("device_unavailable")
        if (!allowed()) return@withLock result("disabled", now)
        if (now.ready) return@withLock result("unlocked", now, performedUnlock = !wasSecure)
        if (!now.secure) return@withLock result("unlock_failed", now)
        if (store.attemptBlocked) return@withLock result("attempt_blocked", now)
        val credential = store.credential() ?: return@withLock result("credential_required", now)
        credential.use {
            if (!DeviceCredential.valid(it.kind, it.value)) return@withLock result("credential_unavailable", now)
            var targetReady = false
            // 发送面板动作不等于系统已显示凭据页。没观察到输入区时，补一次原本跳过的 dismiss。
            var dismissPending = panelActionSent
            var revealSucceeded = false
            var revealAttempts = 0
            var fallbackTried = false
            var lastProbe: CredentialProbe? = null
            var nextNavigationAt = budget.elapsedMillis() + pollMs
            val fallbackDelay = if (waitMs >= 1_000L) 750L else pollMs
            while (!targetReady && budget.hasTime()) {
                val current = read() ?: return@withLock result("device_unavailable")
                now = current
                if (current.ready) return@withLock result("unlocked", current)
                if (!allowed()) return@withLock result("disabled", current)
                if (!current.helperAvailable) return@withLock result("helper_unavailable", current)
                if (!current.interactive || !budget.hasTime()) break
                val probe = port.probeCredential(it.kind)
                if (probe != null) lastProbe = probe
                if (!budget.hasTime()) break
                targetReady = probe?.ready == true
                // dismiss 后先给系统凭据页一个轮询周期;上滑后留出动画切换时间再考虑回退点击。
                if (!targetReady) {
                    if (!allowed()) return@withLock result("disabled", current)
                    if (probe != null && budget.elapsedMillis() >= nextNavigationAt) {
                        if (dismissPending && probe.detectedKind == null) {
                            dismissPending = false
                            navigate("dismiss", port::dismiss)
                            nextNavigationAt = budget.elapsedMillis() + pollMs
                        } else if (!revealSucceeded && revealAttempts < 2) {
                            revealAttempts++
                            val sent = navigate("reveal_credential", port::revealCredential)
                            if (sent) {
                                revealSucceeded = true
                                nextNavigationAt = budget.elapsedMillis() + fallbackDelay
                            } else {
                                nextNavigationAt = budget.elapsedMillis() + pollMs
                            }
                        } else if (!fallbackTried) {
                            fallbackTried = true
                            navigate("reveal_credential_fallback", port::revealCredentialFallback)
                        }
                    }
                    budget.pause()
                }
            }
            if (!targetReady) {
                // 最后一轮扫描期间用户可能自己解了锁:按收尾时的状态报
                read()?.let { now = it }
                if (now.ready) return@withLock result("unlocked", now)
                if (!allowed()) return@withLock result("disabled", now)
                val active = now.interactive && now.keyguardShowing && now.deviceLocked
                val detected = lastProbe?.detectedKind?.takeIf { active }
                val diagnostics = navigationDiagnostics() +
                    (lastProbe?.diagnostics ?: if (active) emptyList() else listOf("keyguard_not_active"))
                if (detected != null && detected != it.kind) {
                    return@withLock result("credential_kind_mismatch", now, it.kind, detected, diagnostics)
                }
                return@withLock result("unsupported_keyguard", now, keyguardDiagnostics = diagnostics)
            }
            if (!allowed()) return@withLock result("disabled", read())
            if (!(if (local) store.beginLocalAttempt(it) else store.beginAttempt(it))) return@withLock result("attempt_blocked", read())
            // 从此刻起中断也保留占位,不重复输入。只有系统已解锁才清掉。
            if (!allowed()) return@withLock result("disabled", read())
            val entry = port.enterWithOutcome(it)
            if (entry != CredentialEntry.Dispatched) {
                // Only the adapter's affirmative pre-input abort can release the reservation.
                // A rejected or interrupted helper call might already have sent some input.
                if (entry == CredentialEntry.NotSubmitted) store.completeAttempt(it)
                val after = read()
                if (after?.ready == true) {
                    if (entry != CredentialEntry.NotSubmitted) store.completeAttempt(it)
                    return@withLock result("unlocked", after)
                }
                return@withLock result(if (entry == CredentialEntry.NotSubmitted) "unsupported_keyguard" else "input_failed", after)
            }
            now = await { s -> s.ready } ?: return@withLock result("device_unavailable")
            if (now.ready) { store.completeAttempt(it); result("unlocked", now, performedUnlock = true) }
            else result("unlock_failed", now)
        }
    }

    private suspend fun prepare(authorized: () -> Boolean = { true }, local: Boolean = false): DeviceAccessResult? {
        if (!(if (local) store.localEnabled else store.enabled) || !authorized()) return result("disabled", read())
        val s = read() ?: return result("device_unavailable")
        if (!s.userUnlocked) return result("first_unlock_required", s)
        if (!s.helperAvailable) return result("helper_unavailable", s)
        return null
    }

    private suspend fun read(): DeviceState? = try { port.state() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
    private suspend fun await(budget: WaitBudget = WaitBudget(), previous: DeviceState? = null,
        done: (DeviceState) -> Boolean): DeviceState? {
        var latest = previous
        while (budget.hasTime()) {
            latest = read() ?: return null
            if (done(latest)) break
            budget.pause()
        }
        return latest
    }
    private suspend fun retrying(budget: WaitBudget, enabled: Boolean, allowed: () -> Boolean, action: suspend () -> Boolean): Boolean {
        while (budget.hasTime() && allowed()) {
            if (action()) return true
            if (!enabled || !allowed()) break
            budget.pause()
        }
        return false
    }

    private data class NavigationStep(val sent: Boolean, val elapsedMillis: Long, val attempts: Int)

    private inner class WaitBudget {
        private val start = monotonicMillis()
        fun elapsedMillis() = monotonicMillis() - start
        fun hasTime() = elapsedMillis() < waitMs
        suspend fun pause() {
            val remaining = waitMs - elapsedMillis()
            if (remaining > 0) delay(minOf(pollMs, remaining))
        }
    }
    private fun result(status: String, s: DeviceState? = null, storedKind: CredentialKind? = null, detectedKind: CredentialKind? = null,
        keyguardDiagnostics: List<String> = emptyList(), performedUnlock: Boolean = false) =
        DeviceAccessResult(status, s, store.enabled, store.credentialConfigured, store.attemptBlocked, storedKind, detectedKind,
            keyguardDiagnostics, performedUnlock)
}
