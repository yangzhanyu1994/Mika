package com.wangzan101.mika.core.proactive

import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToLong

data class PickupItem(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val station: String,
    val code: String,
    val summary: String,
    val atMs: Long,
)

data class PendingReplyItem(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val sender: String,
    val preview: String,
    val atMs: Long,
    val canQuickReply: Boolean,
    val priorityScore: Int = 0,
    val graphTag: String? = null,
)

data class SpendEntry(
    val key: String,
    val appLabel: String,
    val merchant: String,
    val amountYuan: Double,
    val atMs: Long,
)

data class SpendSummary(
    val dayEpoch: Long = 0L,
    val totalYuan: Double = 0.0,
    val count: Int = 0,
    val recent: List<SpendEntry> = emptyList(),
)

data class ScheduleHintItem(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val timeHint: String,
    val summary: String,
    val atMs: Long,
)

data class NoticeLifeSnapshot(
    val pickups: List<PickupItem> = emptyList(),
    val pendingReplies: List<PendingReplyItem> = emptyList(),
    val todaySpend: SpendSummary = SpendSummary(),
    val scheduleHints: List<ScheduleHintItem> = emptyList(),
) {
    val isEmpty: Boolean
        get() = pickups.isEmpty() && pendingReplies.isEmpty() && todaySpend.count == 0 && scheduleHints.isEmpty()
}

/**
 * 从已清洗通知流实时提取四类「进行中生活状态」（纯内存，不落盘，随处理自动消退）。
 */
class NoticeLifeTracker(private val zone: () -> ZoneId = ZoneId::systemDefault) {
    private val lock = Any()
    private val pickups = LinkedHashMap<String, PickupItem>()
    private val replies = LinkedHashMap<String, PendingReplyItem>()
    private val spends = LinkedHashMap<String, SpendEntry>()
    private var spendDayEpoch: Long = -1L
    private val schedules = LinkedHashMap<String, ScheduleHintItem>()

    fun observe(
        record: NoticeRecord,
        appLabel: String,
        canQuickReply: Boolean = false,
        ruleBoost: Int = 0,
        graphMatch: GraphMatch? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): NoticeLifeSnapshot = synchronized(lock) {
        pruneLocked(nowMs)
        val combined = listOf(record.title, record.said).filter { it.isNotBlank() }.joinToString(" ")
        if (combined.isBlank()) return@synchronized snapshotLocked(nowMs)

        // 1. 取件码 / 已取件
        if (PICKED_UP_RE.containsMatchIn(combined)) {
            pickups.entries.removeIf { it.value.packageName == record.packageName }
        } else {
            extractPickup(record, appLabel, combined)?.let { item ->
                pickups[item.key] = item
                trimMap(pickups, MAX_PICKUPS)
            }
        }

        // 2. 今日支出（严格排除入账与验证码）
        extractSpend(record, appLabel, combined)?.let { entry ->
            val day = Instant.ofEpochMilli(entry.atMs).atZone(zone()).toLocalDate().toEpochDay()
            if (spendDayEpoch != day) {
                spends.clear()
                spendDayEpoch = day
            }
            spends[entry.key] = entry
        }

        // 3. 临近日程 / 截点线索
        extractSchedule(record, appLabel, combined)?.let { hint ->
            schedules[hint.key] = hint
            trimMap(schedules, MAX_SCHEDULES)
        }

        // 4. 待回复私聊雷达（排除群聊、验证码、快递、营销及流水账）
        val isReplyCandidate = (canQuickReply || (record.conversation && record.group == false)) &&
            !record.ongoing && !record.silent &&
            !OTP_CONTEXT_RE.containsMatchIn(combined) &&
            !PICKUP_CONTEXT_RE.containsMatchIn(combined)
        if (isReplyCandidate && record.said.isNotBlank()) {
            val sender = record.sender?.takeIf { it.isNotBlank() } ?: record.title.takeIf { it.isNotBlank() } ?: appLabel
            val score = (if (canQuickReply) 10 else 0) + ruleBoost + (graphMatch?.boost ?: 0)
            replies[record.key] = PendingReplyItem(
                key = record.key,
                packageName = record.packageName,
                appLabel = appLabel,
                sender = sender.take(40),
                preview = record.said.trim().take(80),
                atMs = record.postedAtMs,
                canQuickReply = canQuickReply,
                priorityScore = score,
                graphTag = graphMatch?.tag,
            )
            trimMap(replies, MAX_REPLIES)
        }

        snapshotLocked(nowMs)
    }

    fun onSeen(key: String, nowMs: Long = System.currentTimeMillis()): NoticeLifeSnapshot = synchronized(lock) {
        replies.remove(key)
        pruneLocked(nowMs)
        snapshotLocked(nowMs)
    }

    fun dismissPickup(key: String, nowMs: Long = System.currentTimeMillis()): NoticeLifeSnapshot = synchronized(lock) {
        pickups.remove(key)
        snapshotLocked(nowMs)
    }

    fun dismissReply(key: String, nowMs: Long = System.currentTimeMillis()): NoticeLifeSnapshot = synchronized(lock) {
        replies.remove(key)
        snapshotLocked(nowMs)
    }

    fun dismissSchedule(key: String, nowMs: Long = System.currentTimeMillis()): NoticeLifeSnapshot = synchronized(lock) {
        schedules.remove(key)
        snapshotLocked(nowMs)
    }

    fun clearSpend(nowMs: Long = System.currentTimeMillis()): NoticeLifeSnapshot = synchronized(lock) {
        spends.clear()
        snapshotLocked(nowMs)
    }

    fun clear(): NoticeLifeSnapshot = synchronized(lock) {
        pickups.clear()
        replies.clear()
        spends.clear()
        schedules.clear()
        spendDayEpoch = -1L
        NoticeLifeSnapshot()
    }

    fun snapshot(nowMs: Long = System.currentTimeMillis()): NoticeLifeSnapshot = synchronized(lock) {
        pruneLocked(nowMs)
        snapshotLocked(nowMs)
    }

    private fun pruneLocked(nowMs: Long) {
        pickups.entries.removeIf { nowMs - it.value.atMs > PICKUP_TTL_MS }
        replies.entries.removeIf { nowMs - it.value.atMs > REPLY_TTL_MS }
        schedules.entries.removeIf { nowMs - it.value.atMs > SCHEDULE_TTL_MS }
        val today = Instant.ofEpochMilli(nowMs).atZone(zone()).toLocalDate().toEpochDay()
        if (spendDayEpoch != -1L && spendDayEpoch != today) {
            spends.clear()
            spendDayEpoch = today
        }
    }

    private fun snapshotLocked(nowMs: Long): NoticeLifeSnapshot {
        val today = Instant.ofEpochMilli(nowMs).atZone(zone()).toLocalDate().toEpochDay()
        val activeSpends = if (spendDayEpoch == today) spends.values.sortedByDescending { it.atMs } else emptyList()
        val total = ((activeSpends.sumOf { it.amountYuan }) * 100.0).roundToLong() / 100.0
        return NoticeLifeSnapshot(
            pickups = pickups.values.sortedByDescending { it.atMs },
            pendingReplies = replies.values.sortedWith(compareByDescending<PendingReplyItem> { it.priorityScore }.thenByDescending { it.atMs }),
            todaySpend = SpendSummary(
                dayEpoch = today,
                totalYuan = total,
                count = activeSpends.size,
                recent = activeSpends.take(MAX_SPEND_RECENT),
            ),
            scheduleHints = schedules.values.sortedByDescending { it.atMs },
        )
    }

    private fun extractPickup(record: NoticeRecord, appLabel: String, combined: String): PickupItem? {
        if (OTP_CONTEXT_RE.containsMatchIn(combined)) return null
        if (!PICKUP_CONTEXT_RE.containsMatchIn(combined)) return null
        val match = PICKUP_CODE_RE.find(combined) ?: PICKUP_TAKE_RE.find(combined) ?: return null
        val code = match.groupValues[1].trim()
        if (code.length < 3 || code.length > 16) return null
        val station = STATION_RE.find(combined)?.groupValues?.getOrNull(1)?.trim()?.take(24) ?: appLabel
        return PickupItem(
            key = record.key,
            packageName = record.packageName,
            appLabel = appLabel,
            station = station,
            code = code,
            summary = combined.trim().take(72),
            atMs = record.postedAtMs,
        )
    }

    private fun extractSpend(record: NoticeRecord, appLabel: String, combined: String): SpendEntry? {
        if (OTP_CONTEXT_RE.containsMatchIn(combined)) return null
        if (INCOME_RE.containsMatchIn(combined)) return null
        if (!SPEND_RE.containsMatchIn(combined)) return null
        val m = AMOUNT_YUAN_PREFIX_RE.find(combined) ?: AMOUNT_YUAN_SUFFIX_RE.find(combined) ?: return null
        val raw = m.groupValues[1].replace(",", "")
        val amount = raw.toDoubleOrNull() ?: return null
        if (amount <= 0.0 || amount > 500_000.0) return null
        val merchant = record.title.trim().take(24).ifEmpty { appLabel }
        return SpendEntry(
            key = record.key,
            appLabel = appLabel,
            merchant = merchant,
            amountYuan = (amount * 100.0).roundToLong() / 100.0,
            atMs = record.postedAtMs,
        )
    }

    private fun extractSchedule(record: NoticeRecord, appLabel: String, combined: String): ScheduleHintItem? {
        if (OTP_CONTEXT_RE.containsMatchIn(combined)) return null
        val eventMatch = SCHEDULE_EVENT_RE.find(combined) ?: return null
        val timeMatch = SCHEDULE_TIME_RE.find(combined) ?: return null
        val title = record.title.trim().take(28).ifEmpty { eventMatch.value }
        return ScheduleHintItem(
            key = record.key,
            packageName = record.packageName,
            appLabel = appLabel,
            title = title,
            timeHint = timeMatch.value.trim(),
            summary = combined.trim().take(80),
            atMs = record.postedAtMs,
        )
    }

    private fun <V> trimMap(map: LinkedHashMap<String, V>, max: Int) {
        while (map.size > max) {
            val firstKey = map.keys.firstOrNull() ?: break
            map.remove(firstKey)
        }
    }

    companion object {
        private const val MAX_PICKUPS = 6
        private const val MAX_REPLIES = 8
        private const val MAX_SCHEDULES = 5
        private const val MAX_SPEND_RECENT = 5
        private const val PICKUP_TTL_MS = 24 * 3600_000L
        private const val REPLY_TTL_MS = 12 * 3600_000L
        private const val SCHEDULE_TTL_MS = 24 * 3600_000L

        private val OTP_CONTEXT_RE = Regex("(验证码|校验码|动态码|安全码|动态密码|支付密码|登录密码|\\botp\\b|verification\\s*code|passcode)", RegexOption.IGNORE_CASE)
        private val PICKED_UP_RE = Regex("(已取件|已签收|已代收确认|取件成功|签收成功)")
        private val PICKUP_CONTEXT_RE = Regex("(取件码|取货码|驿站|丰巢|快递柜|菜鸟|速递易|熊猫快收|兔喜|顺丰|外卖柜|取餐码)")
        private val PICKUP_CODE_RE = Regex("(?:取件码|取货码|取餐码)[为是：:\\s]*([A-Za-z0-9]+(?:[-－][A-Za-z0-9]+){0,3})")
        private val PICKUP_TAKE_RE = Regex("凭\\s*([A-Za-z0-9]{1,4}(?:[-－][A-Za-z0-9]{1,4}){1,3}|[0-9]{4,8})\\s*(?:取件|到|领)")
        private val STATION_RE = Regex("([\\u4e00-\\u9fa5A-Za-z0-9]{2,12}(?:驿站|丰巢|快递柜|菜鸟|服务站|外卖柜))")

        private val SPEND_RE = Regex("(消费|支出|付款|支付成功|扣款|交易金额|已支付|实付|消费支出)")
        private val INCOME_RE = Regex("(收款|到账|退款|退回|收入|充值成功|入账|向你转账|收到.*红包)")
        private val AMOUNT_YUAN_PREFIX_RE = Regex("[¥￥]\\s*(\\d+(?:,\\d{3})*(?:\\.\\d{1,2})?)")
        private val AMOUNT_YUAN_SUFFIX_RE = Regex("(\\d+(?:,\\d{3})*(?:\\.\\d{1,2})?)\\s*元")

        private val SCHEDULE_TIME_RE = Regex("(今天|明天|后天|周[一二三四五六日天]|礼拜[一二三四五六日天]|\\d{1,2}月\\d{1,2}[日号]|\\d{1,2}[:：]\\d{2})")
        private val SCHEDULE_EVENT_RE = Regex("(会议|开会|预约|复诊|挂号|航班|高铁|火车|车次|值机|登机|缴费|截止|到期|面试|答辩|日程|账单还款|还款)")
    }
}
