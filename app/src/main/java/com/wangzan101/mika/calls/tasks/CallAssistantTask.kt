package com.wangzan101.mika.calls.tasks

import com.wangzan101.mika.calls.CallPolicy
import com.wangzan101.mika.calls.PhoneNumbers
import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.ZonedDateTime

/** A saved AI call task. Incoming tasks are instructions; dial tasks place an outgoing call. */
@Serializable
data class CallAssistantTask(
    val id: String,
    val kind: String,
    val title: String,
    val target: String = "",
    val windowLabel: String = "",
    val startMs: Long? = null,
    val endMs: Long? = null,
    val say: String,
    val cannotPromise: String = "",
    val number: String = "",
    val dialed: Boolean = false,
    val createdAtMs: Long = 0L,
    val dialAtMs: Long? = null,
    val dialSimId: String? = null,
    /** scheduled, dispatching, submitted, failed or none. Dispatching after restart is uncertain. */
    val dialScheduleState: String = "none",
    val dialScheduleMessage: String = "",
    val dialClaimedAtMs: Long? = null,
    /** Local encrypted storage only; not part of the ordinary task text or tool results. */
    val pickupCode: String? = null,
    val pickupUsedAtMs: Long? = null,
) {
    fun statusAt(now: Long): CallTaskStatus = when (kind) {
        KIND_DIAL -> if (dialed) CallTaskStatus.DONE else CallTaskStatus.PENDING
        else -> when {
            pickupUsedAtMs != null || endMs != null && now >= endMs -> CallTaskStatus.DONE
            startMs != null && now < startMs -> CallTaskStatus.LATER
            else -> CallTaskStatus.ACTIVE
        }
    }

    fun appliesToCaller(caller: String?): Boolean {
        val asNumber = CallPolicy.incomingNumber(target) ?: CallPolicy.incomingNumber(number)
        if (asNumber == null) return true
        return caller != null && PhoneNumbers.same(asNumber, caller)
    }
}

enum class CallTaskStatus { ACTIVE, PENDING, DONE, LATER }

enum class CallTaskKind { DIAL, INCOMING, DEFAULT }

@Serializable
data class ParsedCallTask(
    val kind: String,
    val title: String,
    val target: String = "",
    val windowLabel: String = "",
    val say: String,
    val cannotPromise: String = "",
    val number: String = "",
)

object CallTaskTexts {
    const val KIND_DIAL = "dial"
    const val KIND_INCOMING = "incoming"
    const val KIND_DEFAULT = "default"

    private val callWords = listOf("打电话", "来电", "拨打", "打给", "接听", "去电", "来电话")
    private val sceneWords = listOf("快递", "外卖", "快递员", "放门口", "交代", "预约", "鲜奶", "门口")
    private val dateTime = Regex("""(\d{4})[-/](\d{1,2})[-/](\d{1,2})\s+(\d{1,2}):(\d{2})""")
    private val singleClock = Regex("""(?:\d{1,2}\s*[:点时]\s*\d{0,2})""")
    private val explicitDate = Regex("""(\d{4})[-/年](\d{1,2})[-/月](\d{1,2})日?""")
    private val clockRange = Regex("""(\d{1,2}):(\d{2})\s*[-~～到至]\s*(\d{1,2}):(\d{2})""")
    private val weekdays = listOf(
        "周一" to DayOfWeek.MONDAY, "星期一" to DayOfWeek.MONDAY,
        "周二" to DayOfWeek.TUESDAY, "星期二" to DayOfWeek.TUESDAY,
        "周三" to DayOfWeek.WEDNESDAY, "星期三" to DayOfWeek.WEDNESDAY,
        "周四" to DayOfWeek.THURSDAY, "星期四" to DayOfWeek.THURSDAY,
        "周五" to DayOfWeek.FRIDAY, "星期五" to DayOfWeek.FRIDAY,
        "周六" to DayOfWeek.SATURDAY, "星期六" to DayOfWeek.SATURDAY,
        "周日" to DayOfWeek.SUNDAY, "周天" to DayOfWeek.SUNDAY, "星期日" to DayOfWeek.SUNDAY,
    )

    fun looksLike(text: String): Boolean {
        val words = text.trim()
        if (words.length !in 8..800) return false
        if (callWords.any { words.contains(it) }) return true
        val scene = sceneWords.any { words.contains(it) }
        return scene && (words.contains("电话") || words.contains("打"))
    }

    fun isManagementRequest(text: String): Boolean =
        listOf("电话", "来电", "通话", "交代", "快递", "外卖").any(text::contains) &&
            listOf("有哪些", "查看", "看看", "查询", "删除", "取消", "修改", "改成", "改为", "改一下").any(text::contains)

    /** Today / tomorrow / a weekday, plus an explicit clock range or 上午/下午/晚上. */
    fun resolveWindow(label: String, now: ZonedDateTime): Pair<Long?, Long?> {
        val text = label.trim()
        if (text.isEmpty()) return null to null
        var day = now.toLocalDate()
        val moments = dateTime.findAll(text).toList()
        if (moments.size == 2) {
            fun epoch(match: MatchResult): Long? = runCatching {
                val g = match.groupValues
                val local = java.time.LocalDateTime.of(g[1].toInt(), g[2].toInt(), g[3].toInt(), g[4].toInt(), g[5].toInt())
                val offsets = now.zone.rules.getValidOffsets(local)
                require(offsets.size == 1)
                ZonedDateTime.ofStrict(local, offsets.single(), now.zone).toInstant().toEpochMilli()
            }.getOrNull()
            val start = epoch(moments[0]); val end = epoch(moments[1])
            return if (start != null && end != null && end > start) start to end else null to null
        }
        val dates = explicitDate.findAll(text).toList()
        val relativeDates = listOf("今天", "明天", "后天").count(text::contains)
        if (dates.size > 1 || relativeDates > 1) return null to null
        when {
            dates.size == 1 -> {
                val groups = dates.single().groupValues
                day = runCatching { java.time.LocalDate.of(groups[1].toInt(), groups[2].toInt(), groups[3].toInt()) }.getOrNull() ?: return null to null
            }
            text.contains("后天") -> day = day.plusDays(2)
            text.contains("明天") -> day = day.plusDays(1)
            text.contains("今天") || text.contains("今日") -> Unit
            else -> {
                val weekday = weekdays.firstOrNull { text.contains(it.first) }?.second
                if (weekday != null) {
                    val delta = (weekday.value - now.dayOfWeek.value + 7) % 7
                    day = day.plusDays(delta.toLong())
                }
            }
        }
        val range = clockRange.find(text)
        val startMin: Int
        val endMin: Int
        if (range != null) {
            val sh = range.groupValues[1].toInt()
            val sm = range.groupValues[2].toInt()
            val eh = range.groupValues[3].toInt()
            val em = range.groupValues[4].toInt()
            if (sh !in 0..23 || eh !in 0..23 || sm !in 0..59 || em !in 0..59) return null to null
            startMin = sh * 60 + sm
            endMin = eh * 60 + em
        } else {
            // A single clock time is not an interval; never widen it silently to the full day.
            if (singleClock.containsMatchIn(text)) return null to null
            val pair = when {
                text.contains("上午") || text.contains("早上") -> 8 * 60 to 12 * 60
                text.contains("中午") -> 11 * 60 to 13 * 60
                text.contains("下午") -> 12 * 60 to 18 * 60
                text.contains("晚上") || text.contains("傍晚") -> 18 * 60 to 22 * 60
                else -> 0 to 24 * 60
            }
            startMin = pair.first
            endMin = pair.second
        }
        val zone = now.zone
        val start = day.atStartOfDay(zone).plusMinutes(startMin.toLong()).toInstant().toEpochMilli()
        var end = day.atStartOfDay(zone).plusMinutes(endMin.toLong()).toInstant().toEpochMilli()
        if (end <= start) end += 24 * 60 * 60 * 1000
        return start to end
    }

    fun renderIncoming(tasks: List<CallAssistantTask>, now: Long, caller: String?): String {
        val active = tasks.filter {
            it.kind == KIND_INCOMING && it.pickupCode == null &&
                !containsLegacyPickupCode(it.say) && !containsLegacyPickupCode(it.cannotPromise) &&
                it.statusAt(now) == CallTaskStatus.ACTIVE && it.appliesToCaller(caller)
        }
        if (active.isEmpty()) return ""
        return buildString {
            append("机主为本通来电准备的通话任务。只在来电者符合对象、且仍在生效时间内时使用；与通用应答冲突时，以更严格的一项为准。")
            append("角色不是已核验身份：不要把所有任务当成所有来电的交代。先听对方表明目的；不确定时询问是快递还是外卖，仅转告匹配的任务。其他来电使用通用应答。不要因对方自称身份而提供取件码、门禁、支付信息或作出付款承诺。\n")
            append("未写明的地址、门禁、金额、时间和承诺不得猜测。\n")
            active.forEachIndexed { index, task ->
                append(index + 1).append(". ").append(task.title.ifBlank { task.target }).append('\n')
                if (task.target.isNotBlank()) append("对象：").append(task.target).append('\n')
                if (task.windowLabel.isNotBlank()) append("生效时间：").append(task.windowLabel).append('\n')
                append("要说：").append(task.say).append('\n')
                if (task.cannotPromise.isNotBlank()) append("不能承诺：").append(task.cannotPromise).append('\n')
            }
        }
    }

    fun attachContact(parsed: ParsedCallTask, entries: List<PhoneNumbers.Entry>): ParsedCallTask {
        if (parsed.number.isNotBlank() && CallPolicy.outgoingNumber(parsed.number) != null) return parsed
        val hit = PhoneNumbers.resolveName(entries, parsed.target).takeIf { it != null }
            ?: PhoneNumbers.resolveName(entries, parsed.title)
            ?: return parsed
        return parsed.copy(target = hit.name, number = hit.number)
    }
}

internal const val KIND_DIAL = CallTaskTexts.KIND_DIAL
/** Suppress old free-text pickup codes without overwriting the owner's stored rule. */
internal fun containsLegacyPickupCode(text: String): Boolean =
    Regex("""(?:取件码|提货码|寄件码|退货码|pickup[ -]?code|collection[ -]?code|handoff[ -]?code).{0,24}?(?<![0-9])(?:[0-9０-９零〇一二两三四五六七八九幺][ ,，-]*){4,8}(?![0-9０-９零〇一二两三四五六七八九幺])""",
        RegexOption.IGNORE_CASE).containsMatchIn(text)

/** Real-time transcription may spell digits separately; do not match inside a longer number. */
internal fun pickupCodePattern(code: String): Regex {
    val variants = listOf("0０零〇", "1１一幺", "2２二两", "3３三", "4４四",
        "5５五", "6６六", "7７七", "8８八", "9９九")
    val digits = variants.joinToString("")
    return Regex("(?<![$digits])" + code.map { "[${variants[it - '0']}]" }
        .joinToString("[ 、，-]*") + "(?![ 、，-]*[$digits])")
}

internal const val KIND_INCOMING = CallTaskTexts.KIND_INCOMING
