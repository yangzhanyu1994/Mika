package com.wangzan101.mika.core.net

import kotlinx.coroutines.delay
import java.util.concurrent.ConcurrentHashMap

/**
 * 进程级共享的「限流降级」：正常零开销，只有撞到 HTTP 429 才让后续请求等冷却窗口，成功即恢复全速。
 * 把「逐请求退避、几次就放弃」升级成「跨任务、跨子代理统一等限流窗口」。
 *
 * 用单调时间的截止点计时。切到备用不会冻结或延长原模型的等待。等待时若收到新的 429，
 * 老等待者不能清掉较新的冷却窗口。
 *
 * [providerKey] 先用模型名近似：同一服务商的不同模型会各自算冷却（偏保守）。要按服务商精确隔离，
 * 得把服务商身份一路传进来，首版先不做。
 */
internal object RateLimitGovernor {
    private class State {
        var deadlineMs: Long? = null
        var revision = 0L
        var consecutive429 = 0
    }

    private val states = ConcurrentHashMap<String, State>()

    private val monotonicMs: () -> Long = { System.nanoTime() / 1_000_000L }
    @Volatile private var nowMs = monotonicMs

    private fun State.remaining(): Long = deadlineMs?.let { (it - nowMs()).coerceAtLeast(0L) } ?: 0L

    suspend fun awaitClear(providerKey: String) {
        val s = states[providerKey] ?: return
        while (true) {
            val (wait, revision) = synchronized(s) { s.remaining() to s.revision }
            if (wait <= 0L) return
            delay(wait)
            synchronized(s) {
                if (s.revision == revision) {
                    s.deadlineMs = null
                    return
                }
            }
        }
    }

    fun remainingMs(providerKey: String): Long {
        val s = states[providerKey] ?: return 0L
        return synchronized(s) { s.remaining() }
    }

    fun reportRateLimited(providerKey: String, retryAfterMs: Long?): Long {
        val s = states.computeIfAbsent(providerKey) { State() }
        return synchronized(s) {
            val wait = if (retryAfterMs != null) {
                s.consecutive429 = 0
                retryAfterMs.coerceIn(0, RETRY_AFTER_CAP)
            } else {
                backoff(++s.consecutive429)
            }
            s.revision++
            s.deadlineMs = nowMs() + wait
            wait
        }
    }

    fun reportSuccess(providerKey: String) {
        val s = states[providerKey] ?: return
        synchronized(s) {
            s.revision++
            s.deadlineMs = null
            s.consecutive429 = 0
        }
    }

    internal fun reset(clock: () -> Long = monotonicMs) {
        states.clear()
        nowMs = clock
    }

    /** 无 Retry-After 时的退避：1s→2s→4s→8s→16s→32s，再往上由 [MAX_BACKOFF_MS] 截断。 */
    private fun backoff(n: Int): Long {
        var ms = BASE_BACKOFF_MS
        repeat(minOf(n - 1, 6)) { ms *= 2 }
        return minOf(ms, MAX_BACKOFF_MS)
    }

    private const val RETRY_AFTER_CAP = 30_000L
    private const val BASE_BACKOFF_MS = 1_000L
    private const val MAX_BACKOFF_MS = 60_000L
}
