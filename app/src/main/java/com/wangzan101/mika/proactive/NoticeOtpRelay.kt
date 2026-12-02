package com.wangzan101.mika.proactive

import com.wangzan101.mika.core.proactive.OtpExtractor
import com.wangzan101.mika.core.proactive.OtpPacket
import com.wangzan101.mika.core.proactive.OtpSource

/**
 * 纯内存「阅后即焚」验证码中继：
 * 最多保留最近 3 条（120s 过期），consumeLatest() 取出后即从内存移除，绝不落盘、绝不写日志。
 */
class NoticeOtpRelay : OtpSource {
    private val lock = Any()
    private val queue = ArrayDeque<OtpPacket>()

    fun offer(appLabel: String, title: String, text: String, atMs: Long): Boolean {
        val code = OtpExtractor.extract(title, text) ?: return false
        synchronized(lock) {
            pruneLocked(OtpSource.DEFAULT_TTL_MS, atMs)
            // 同源同码去重刷新时间
            queue.removeAll { it.code == code && it.sourceLabel == appLabel }
            queue.addLast(OtpPacket(code = code, sourceLabel = appLabel, receivedAtMs = atMs))
            while (queue.size > MAX_ITEMS) queue.removeFirst()
        }
        return true
    }

    override fun consumeLatest(maxAgeMs: Long, nowMs: Long): OtpPacket? = synchronized(lock) {
        pruneLocked(maxAgeMs, nowMs)
        if (queue.isEmpty()) null else queue.removeLast()
    }

    fun size(nowMs: Long = System.currentTimeMillis()): Int = synchronized(lock) {
        pruneLocked(OtpSource.DEFAULT_TTL_MS, nowMs)
        queue.size
    }

    fun clear() = synchronized(lock) {
        queue.clear()
    }

    private fun pruneLocked(maxAgeMs: Long, nowMs: Long) {
        while (queue.isNotEmpty() && nowMs - queue.first().receivedAtMs > maxAgeMs) {
            queue.removeFirst()
        }
    }

    companion object {
        private const val MAX_ITEMS = 3
    }
}
