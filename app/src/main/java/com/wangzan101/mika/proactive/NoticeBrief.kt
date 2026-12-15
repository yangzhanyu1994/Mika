package com.wangzan101.mika.proactive

import com.wangzan101.mika.core.proactive.NoticeUrgentDetector
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

/**
 * Local notification summaries. Windows are half-open [start, end) in the device zone.
 *
 * If the end minute is greater than the start minute, both fall on the same local date
 * as the chosen end. If the end minute is less than or equal to the start minute, the
 * window crosses midnight: it starts on the previous local date.
 *
 * The reminder clock is independent. Each enabled slot fires once per local day at its
 * reminder time and summarises the window whose end is the latest configured end at or
 * before that instant.
 *
 * Notification text is untrusted. A summary only displays it. It never becomes a command.
 * Verification codes are omitted from stored text and from logs.
 */
enum class BriefSlot { Morning, Afternoon, AllDay }

data class BriefSpec(
    val enabled: Boolean = false,
    val remindMinute: Int = 8 * 60 + 30,
    val fromMinute: Int = 0,
    val toMinute: Int = 8 * 60 + 30,
) {
    fun normalized(): BriefSpec = copy(
        remindMinute = remindMinute.mod(24 * 60),
        fromMinute = fromMinute.mod(24 * 60),
        toMinute = toMinute.mod(24 * 60),
    )
}

data class BriefItem(
    val id: String,
    val packageName: String,
    val atMs: Long,
    val title: String,
    val text: String,
    val otp: Boolean = false,
)

/** 今日简报条目的优先级分档（广告最低）。 */
enum class BriefPriority { Urgent, Message, Normal, Ad }

/** 今日简报时间线中的单条记录。 */
data class BriefTimelineEntry(
    val item: BriefItem,
    val appLabel: String,
    val timeText: String,
    val priority: BriefPriority,
    val summary: String,
)

/** 今日简报中的单个自然时间段（按时间正序，段内按优先级排序）。 */
data class BriefTimelineSection(
    val label: String,
    val rangeText: String,
    val entries: List<BriefTimelineEntry>,
)

/** 今日简报完整结构化时间线模型（当天 00:00 至当前时刻）。 */
data class BriefTimeline(
    val rangeText: String,
    val totalCount: Int,
    val urgentCount: Int,
    val messageCount: Int,
    val normalCount: Int,
    val adCount: Int,
    val sections: List<BriefTimelineSection>,
)

data class BriefResult(
    val slot: BriefSlot,
    val title: String,
    val body: String,
    val sources: List<String>,
    val synthetic: Boolean,
    val empty: Boolean,
    val blockedReason: String? = null,
    val timeline: BriefTimeline? = null,
)

object NoticeBrief {
    // Leave time for the local fallback, notification and alarm rearm inside goAsync.
    internal fun aiBudgetMs(elapsedMs: Long): Long = (8_000L - elapsedMs).coerceIn(0L, 6_000L)

    val DEFAULTS = mapOf(
        BriefSlot.Morning to BriefSpec(remindMinute = 8 * 60 + 30, fromMinute = 0, toMinute = 8 * 60 + 30),
        BriefSlot.Afternoon to BriefSpec(remindMinute = 18 * 60, fromMinute = 12 * 60, toMinute = 18 * 60),
        BriefSlot.AllDay to BriefSpec(remindMinute = 21 * 60 + 30, fromMinute = 0, toMinute = 21 * 60 + 30),
    )

    private val otp = Regex(
        """验证码|驗證碼|校验码|校驗碼|確認碼|确认码|动态码|動態碼|安全码|安全碼|口令|密码|密碼|one[- ]?time|verification\s*code|security\s*code|passcode|password|(?<![a-z])(?:otp|pin|cvv|2fa)(?![a-z])""",
        RegexOption.IGNORE_CASE,
    )

    fun redact(title: String, text: String): Pair<String, Boolean> =
        if (otp.containsMatchIn("$title\n$text")) "" to true else text.trim() to false

    /** Old logs could contain the unmasked title in both title and id, even with otp=true. */
    internal fun sanitized(item: BriefItem): BriefItem {
        if (!item.otp && !redact(item.title, item.text).second && !otp.containsMatchIn(item.id.substringAfter('|', ""))) return item
        return item.copy(
            id = idOf(item.packageName, "", "", item.atMs, true),
            title = "", text = "", otp = true,
        )
    }

    internal fun forModel(items: List<BriefItem>): List<BriefItem> {
        val safe = items.map(::sanitized).filterNot { it.otp }
        return safe.filter { classifyPriority(it) != BriefPriority.Ad }
            .ifEmpty { safe }
            .sortedBy { it.atMs }
            .takeLast(60)
    }

    fun idOf(packageName: String, title: String, text: String, atMs: Long, otpItem: Boolean): String {
        val bucket = atMs / 300_000L
        val body = if (otpItem) "otp" else text.hashCode().toUInt().toString(16)
        val heading = if (otpItem) "" else title
        return "$packageName|$heading|$body|$bucket"
    }

    /** Latest window end at or before [fire], then the matching start. */
    fun window(fire: ZonedDateTime, spec: BriefSpec): Pair<ZonedDateTime, ZonedDateTime> {
        val s = spec.normalized()
        val endClock = LocalTime.of(s.toMinute / 60, s.toMinute % 60)
        val endToday = fire.toLocalDate().atTime(endClock).atZone(fire.zone)
        val end = if (!endToday.isAfter(fire)) endToday else endToday.minusDays(1)
        val startDate: LocalDate = if (s.fromMinute < s.toMinute) end.toLocalDate() else end.toLocalDate().minusDays(1)
        val start = startDate.atTime(LocalTime.of(s.fromMinute / 60, s.fromMinute % 60)).atZone(fire.zone)
        return start to end
    }

    fun nextFire(now: ZonedDateTime, spec: BriefSpec): ZonedDateTime {
        val s = spec.normalized()
        val clock = LocalTime.of(s.remindMinute / 60, s.remindMinute % 60)
        val today = now.toLocalDate().atTime(clock).atZone(now.zone)
        return if (today.isAfter(now)) today else today.plusDays(1)
    }

    fun crossesMidnight(spec: BriefSpec): Boolean {
        val s = spec.normalized()
        return s.fromMinute >= s.toMinute
    }

    fun summarize(
        slot: BriefSlot,
        items: List<BriefItem>,
        selfPackage: String,
        listenerGranted: Boolean,
        canPost: Boolean,
        synthetic: Boolean,
        labelOf: (String) -> String = { it },
    ): BriefResult {
        val title = when (slot) {
            BriefSlot.Morning -> "上午总结"
            BriefSlot.Afternoon -> "下午总结"
            BriefSlot.AllDay -> "全天总结"
        }.let { if (synthetic) "[合成测试] $it" else it }
        if (!canPost) return BriefResult(slot, title, "没有发通知权限，这次没有弹出提醒。", emptyList(), synthetic, true, "post")
        if (!listenerGranted) return BriefResult(slot, title, "没有通知使用权，这一时段没有采集。", emptyList(), synthetic, true, "listen")
        val usable = items.map(::sanitized).filter { it.packageName != selfPackage && (it.text.isNotBlank() || it.otp) }
        if (usable.isEmpty()) return BriefResult(slot, title, "这一时段没有记下需要汇总的通知。", emptyList(), synthetic, true, null)
        val ranked = usable.sortedByDescending { score(it) }.take(5)
        val lines = ranked.joinToString("\n") { item ->
            val who = labelOf(item.packageName)
            val said = if (item.otp) "有一条验证码通知，数字未写入" else item.text.lineSequence().firstOrNull().orEmpty().take(80)
            "· $who：${item.title.take(24)} $said".trim()
        }
        val sources = ranked.map { labelOf(it.packageName) }.distinct()
        val body = lines + "\n来源：" + sources.joinToString("、") + "\n打开只查看，不会代替你操作。"
        return BriefResult(slot, title, body, sources, synthetic, false, null)
    }

    private fun score(item: BriefItem): Int {
        var s = 1
        if (item.otp) s += 3
        if (item.text.length > 12) s += 1
        return s
    }

    private val AD_PATTERN = Regex(
        "(?i)(领现金|现金待领取|领红包|红包待领|优惠券|领券|满减|促销|秒杀|立减|抽奖|签到领|金币|返现|特惠|限时抢|大促|种草|精选推荐|好物推荐|直播中|开播了|猜你喜欢|回T退订|回复T|关注公众号|群管家|广告|推广|优惠立享|新人专享|限时补贴|免单|补贴金|折扣券)",
    )
    private val URGENT_EXTRA_PATTERN = Regex(
        "(?i)(安全提醒|账户安全|订阅即将到期|即将到期|待续订|自动续费|扣费提醒|未打卡|打卡提醒|日程提醒|会议通知|会议提醒|会议即将|取件码|待取件|派送中|正在派送|账单到期|还款提醒|最后还款|违停|延误|取消|逾期)",
    )
    private val MESSAGE_PACKAGES = setOf(
        "com.tencent.mm",
        "com.tencent.mobileqq",
        "com.tencent.tim",
        "com.tencent.qqlite",
        "com.tencent.mobileqqi",
        "com.xingin.xhs",
        "com.taobao.idlefish",
        "com.ss.android.lark",
        "com.alibaba.android.rimet",
        "com.android.mms",
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "com.netease.mail",
        "com.netease.mobimail",
        "com.tencent.androidqqmail",
        "com.google.android.gm",
        "com.microsoft.office.outlook",
        "com.samsung.android.email.provider",
        "com.Slack",
        "org.telegram.messenger",
        "com.whatsapp",
    )

    private val TIME_SECTIONS = listOf(
        Triple(0, 360, "凌晨"),
        Triple(360, 720, "上午"),
        Triple(720, 840, "中午"),
        Triple(840, 1080, "下午"),
        Triple(1080, 1440, "晚间"),
    )

    /** 判定单条简报通知的优先级：广告类始终最低，其次动态、沟通消息、高优紧急待办。 */
    fun classifyPriority(item: BriefItem): BriefPriority {
        val combined = "${item.title}\n${item.text}".trim()
        if (AD_PATTERN.containsMatchIn(combined)) return BriefPriority.Ad
        if (item.otp) return BriefPriority.Urgent
        if (NoticeUrgentDetector.detect(item.title, item.text) != null) return BriefPriority.Urgent
        if (URGENT_EXTRA_PATTERN.containsMatchIn(combined)) return BriefPriority.Urgent
        if (item.packageName in MESSAGE_PACKAGES) return BriefPriority.Message
        return BriefPriority.Normal
    }

    /** 将当天 00:00 至 [nowMs] 的本地通知构造成按时间分段、段内按优先级排序的结构化简报。 */
    fun buildTimeline(
        items: List<BriefItem>,
        selfPackage: String,
        listenerGranted: Boolean,
        nowMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        labelOf: (String) -> String = { it },
    ): BriefResult {
        val nowZdt = Instant.ofEpochMilli(nowMs).atZone(zone)
        val today = nowZdt.toLocalDate()
        val nowClock = formatClock(nowZdt.hour * 60 + nowZdt.minute)
        val rangeText = "00:00–$nowClock"
        val title = "今日简报 · $rangeText"
        if (!listenerGranted) {
            return BriefResult(BriefSlot.AllDay, title, "没有通知使用权，今天还没有采集通知。", emptyList(), false, true, "listen")
        }
        val dayStartMs = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val usable = items.map(::sanitized)
            .filter { it.atMs in dayStartMs..nowMs && it.packageName != selfPackage && (it.text.isNotBlank() || it.title.isNotBlank() || it.otp) }
            .sortedBy { it.atMs }
        if (usable.isEmpty()) {
            return BriefResult(BriefSlot.AllDay, title, "今天 $rangeText 暂无可汇总的通知记录。", emptyList(), false, true, null)
        }

        val nowMinute = nowZdt.hour * 60 + nowZdt.minute
        val enriched = usable.map { item ->
            val zdt = Instant.ofEpochMilli(item.atMs).atZone(zone)
            val minuteOfDay = zdt.hour * 60 + zdt.minute
            val priority = classifyPriority(item)
            val appLabel = labelOf(item.packageName)
            val entry = BriefTimelineEntry(
                item = item,
                appLabel = appLabel,
                timeText = String.format(Locale.US, "%02d:%02d", zdt.hour, zdt.minute),
                priority = priority,
                summary = cleanSummary(item),
            )
            minuteOfDay to entry
        }

        val sections = TIME_SECTIONS.mapNotNull { (slotStart, slotEnd, label) ->
            if (slotStart > nowMinute && nowMinute > 0) return@mapNotNull null
            val bucket = enriched
                .filter { (min, _) -> min in slotStart until slotEnd }
                .map { it.second }
                .sortedWith(compareBy<BriefTimelineEntry> { it.priority.ordinal }.thenBy { it.item.atMs })
            if (bucket.isEmpty()) return@mapNotNull null
            val effectiveEnd = if (nowMinute in slotStart until slotEnd) nowMinute else slotEnd
            val secRange = "${formatClock(slotStart)}–${formatClock(effectiveEnd)}"
            BriefTimelineSection(label = label, rangeText = secRange, entries = bucket)
        }

        val allEntries = sections.flatMap { it.entries }
        val timeline = BriefTimeline(
            rangeText = rangeText,
            totalCount = allEntries.size,
            urgentCount = allEntries.count { it.priority == BriefPriority.Urgent },
            messageCount = allEntries.count { it.priority == BriefPriority.Message },
            normalCount = allEntries.count { it.priority == BriefPriority.Normal },
            adCount = allEntries.count { it.priority == BriefPriority.Ad },
            sections = sections,
        )
        val body = renderPlainTimeline(timeline)
        val sources = allEntries.map { it.appLabel }.distinct()
        return BriefResult(BriefSlot.AllDay, title, body, sources, false, false, null, timeline)
    }

    private fun renderPlainTimeline(timeline: BriefTimeline): String = buildString {
        timeline.sections.forEachIndexed { idx, sec ->
            if (idx > 0) appendLine()
            appendLine("${sec.label} ${sec.rangeText}（${sec.entries.size}）")
            val main = sec.entries.filter { it.priority != BriefPriority.Ad }
            val ads = sec.entries.filter { it.priority == BriefPriority.Ad }
            for (e in main) {
                val tag = when (e.priority) {
                    BriefPriority.Urgent -> "[高优]"
                    BriefPriority.Message -> "[消息]"
                    BriefPriority.Normal -> "[动态]"
                    BriefPriority.Ad -> "[推广]"
                }
                appendLine("$tag ${e.timeText} ${e.appLabel}：${e.summary}")
            }
            if (ads.isNotEmpty()) {
                appendLine("[广告/推广 ${ads.size} 条] ${ads.joinToString("；") { "${it.appLabel} ${it.summary}".take(32) }}")
            }
        }
    }.trim()

    private fun cleanSummary(item: BriefItem): String {
        if (item.otp) return "收到一条验证码通知（数字已脱敏保护）"
        val cleanTitle = stripMarkup(item.title)
        val cleanText = stripMarkup(item.text.lineSequence().firstOrNull().orEmpty())
        val merged = when {
            cleanTitle.isBlank() -> cleanText
            cleanText.isBlank() -> cleanTitle
            cleanText.contains(cleanTitle) -> cleanText
            else -> "$cleanTitle：$cleanText"
        }
        return merged.take(100)
    }

    private fun stripMarkup(raw: String): String =
        raw.replace("**", "").replace("__", "").replace("`", "").replace(Regex("\\s+"), " ").trim()

    private fun formatClock(minute: Int): String =
        if (minute >= 1440) "24:00" else String.format(Locale.US, "%02d:%02d", minute / 60, minute % 60)

    fun accept(selfPackage: String, packageName: String, title: String, text: String, atMs: Long): BriefItem? {
        if (packageName == selfPackage || packageName.isBlank()) return null
        val (safe, otpItem) = redact(title, text)
        if (!otpItem && safe.isBlank() && title.isBlank()) return null
        val heading = if (otpItem) "" else title.take(80)
        return BriefItem(idOf(packageName, title, safe, atMs, otpItem), packageName, atMs, heading, safe.take(240), otpItem)
    }
}

/** In-memory deduped log used by the scheduler and by tests. */
class NoticeBriefLog {
    private val items = LinkedHashMap<String, BriefItem>()

    fun add(item: BriefItem): Boolean {
        val safe = NoticeBrief.sanitized(item)
        if (safe.id in items) return false
        items[safe.id] = safe
        while (items.size > 600) items.remove(items.keys.first())
        return true
    }

    fun between(startMs: Long, endMs: Long): List<BriefItem> =
        items.values.filter { it.atMs in startMs until endMs }.sortedBy { it.atMs }

    fun clear() = items.clear()
}
