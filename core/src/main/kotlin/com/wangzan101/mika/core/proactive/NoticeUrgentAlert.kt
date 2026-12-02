package com.wangzan101.mika.core.proactive

/** 主动系统通知的紧急级别：Urgent 可穿透同应用 3 分钟冷却，Important 遵循应用冷却与每日上限。 */
enum class AlertUrgency {
    Urgent,
    Important,
}

/** 本地零 Token 紧急检测命中结果。 */
data class UrgentHit(
    val urgency: AlertUrgency,
    val category: String,
    val reason: String,
)

/**
 * 本地零 Token 紧急通知识别器：
 * - 严禁弹出验证码/动态密码（防止锁屏泄露敏感凭据）；
 * - 优先响应用户自定义的重点人/关键词高亮规则；
 * - 识别交警违停劝离、出行变更、账户资金风险、系统故障与医疗/安全紧急事件，并剔除营销与群管家广告噪声。
 */
object NoticeUrgentDetector {
    private val OTP_PATTERN = Regex("(?i)(验证码|校验码|动态密码|動態密碼|one[- ]?time|verification code|\\botp\\b)")
    private val NOISE_PATTERN = Regex("(?i)(优惠券|领券|满减|促销|秒杀|立减|抽奖|回T退订|回复T|关注公众号|群管家|广告|推广)")

    private val CATEGORIES: List<Triple<String, String, Regex>> = listOf(
        Triple(
            "traffic",
            "交通违停/挪车提醒",
            Regex("(交警|违停|未按规定停放|立即驶离|限时驶离|挪车|拖车|交通违法|12123|违章提醒)"),
        ),
        Triple(
            "travel",
            "出行变更/登机提醒",
            Regex("(?i)(航班取消|航班延误|航班变更|登机口变更|停止值机|开始登机|列车停运|车次取消|列车晚点|即将发车|检票口变更|flight cancel|flight delay|boarding now)"),
        ),
        Triple(
            "finance",
            "账户安全/资金风险",
            Regex("(?i)(盗刷|异常交易|风险交易|账户冻结|密码错误次数|大额支出|逾期提醒|还款截止|suspicious transaction|fraud alert)"),
        ),
        Triple(
            "incident",
            "系统/工作紧急告警",
            Regex("(?i)(\\bP0\\b|\\bSEV0\\b|\\bSEV1\\b|告警触发|服务宕机|服务不可用|磁盘已满|生产故障|紧急故障|server down|critical alert)"),
        ),
        Triple(
            "emergency",
            "紧急重要提醒",
            Regex("(?i)(急诊|危急值|复诊提醒|停诊通知|手术通知|火警|地震预警|台风红色预警|暴雨红色预警|emergency alert)"),
        ),
    )

    /** 判定通知是否包含验证码/动态密码等严禁在锁屏暴露的敏感凭据。 */
    fun isSensitiveOtp(title: String, text: String): Boolean {
        val raw = "$title\n$text"
        return OTP_PATTERN.containsMatchIn(raw)
    }

    /** 识别紧急通知；若包含验证码或明显营销/群公告噪声则直接跳过。 */
    fun detect(title: String, text: String, ruleMatch: RuleMatch = RuleMatch()): UrgentHit? {
        if (isSensitiveOtp(title, text)) return null
        if (ruleMatch.highlight && !ruleMatch.matchedKeyword.isNullOrBlank()) {
            return UrgentHit(
                urgency = AlertUrgency.Urgent,
                category = "rule",
                reason = "命中重点规则：${ruleMatch.matchedKeyword}",
            )
        }
        val combined = "$title\n$text".trim()
        if (combined.isEmpty() || NOISE_PATTERN.containsMatchIn(combined)) return null
        for ((category, reason, regex) in CATEGORIES) {
            if (regex.containsMatchIn(combined)) {
                return UrgentHit(urgency = AlertUrgency.Urgent, category = category, reason = reason)
            }
        }
        return null
    }
}

/**
 * 主动弹窗通知的去重与防轰炸门控：
 * - 同一通知键同一发送时间绝不重复提醒；
 * - 同应用同内容在 [contentDedupMs] 内不重复提醒；
 * - 普通重要消息（[AlertUrgency.Important]）受同应用 [appCooldownMs] 冷却及每日 [dailyCap] 限制；
 * - 紧急提醒（[AlertUrgency.Urgent]）可绕过同应用冷却，仍受 [urgentDailyCap] 兜底上限约束，跨天自动归零。
 */
class NoticeAlertGate(
    val appCooldownMs: Long = 3 * 60_000L,
    val contentDedupMs: Long = 10 * 60_000L,
    val dailyCap: Int = 20,
    val urgentDailyCap: Int = 50,
    private val dayOf: (Long) -> Long = { it / 86_400_000L },
) {
    private val lastKeyPostedAt = HashMap<String, Long>()
    private val lastAppAt = HashMap<String, Long>()
    private val lastContentAt = HashMap<String, Long>()
    private var currentDay: Long = Long.MIN_VALUE
    private var dailyImportantCount: Int = 0
    private var dailyUrgentCount: Int = 0

    @Synchronized
    fun shouldNotify(
        key: String,
        packageName: String,
        postedAtMs: Long,
        title: String,
        text: String,
        urgency: AlertUrgency,
        nowMs: Long,
    ): Boolean {
        val day = dayOf(nowMs)
        if (day != currentDay) {
            currentDay = day
            dailyImportantCount = 0
            dailyUrgentCount = 0
        }
        if ((lastKeyPostedAt[key] ?: Long.MIN_VALUE) >= postedAtMs) return false
        val fingerprint = "$packageName|${title.trim()}|${text.trim()}"
        val lastSameContent = lastContentAt[fingerprint]
        if (lastSameContent != null && nowMs - lastSameContent < contentDedupMs) return false

        when (urgency) {
            AlertUrgency.Important -> {
                if (dailyImportantCount >= dailyCap) return false
                val lastApp = lastAppAt[packageName]
                if (lastApp != null && nowMs - lastApp < appCooldownMs) return false
                dailyImportantCount++
                lastAppAt[packageName] = nowMs
            }
            AlertUrgency.Urgent -> {
                if (dailyUrgentCount >= urgentDailyCap) return false
                dailyUrgentCount++
            }
        }
        lastKeyPostedAt[key] = postedAtMs
        lastContentAt[fingerprint] = nowMs
        pruneIfNeeded(nowMs)
        return true
    }

    @Synchronized
    fun clearKey(key: String) {
        lastKeyPostedAt.remove(key)
    }

    @Synchronized
    fun reset() {
        lastKeyPostedAt.clear()
        lastAppAt.clear()
        lastContentAt.clear()
        currentDay = Long.MIN_VALUE
        dailyImportantCount = 0
        dailyUrgentCount = 0
    }

    private fun pruneIfNeeded(nowMs: Long) {
        if (lastContentAt.size > 200) {
            lastContentAt.entries.removeIf { nowMs - it.value >= contentDedupMs }
        }
        if (lastKeyPostedAt.size > 200) {
            val entries = lastKeyPostedAt.entries.sortedBy { it.value }
            entries.take(lastKeyPostedAt.size - 100).forEach { lastKeyPostedAt.remove(it.key) }
        }
        if (lastAppAt.size > 200) {
            lastAppAt.entries.removeIf { nowMs - it.value >= appCooldownMs }
        }
    }
}
