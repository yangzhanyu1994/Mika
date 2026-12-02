package com.wangzan101.mika.core.proactive

data class OtpPacket(
    val code: String,
    val sourceLabel: String,
    val receivedAtMs: Long,
)

/** 任务执行期间只读一次性（阅后即焚）读取最近短信/通知验证码的端口。 */
interface OtpSource {
    fun consumeLatest(
        maxAgeMs: Long = DEFAULT_TTL_MS,
        nowMs: Long = System.currentTimeMillis(),
    ): OtpPacket?

    companion object {
        const val DEFAULT_TTL_MS = 120_000L
    }
}

/** 从通知标题/正文中提取一次性验证码，严格排除快递取件码、金额与年份。 */
object OtpExtractor {
    private val OTP_KEYWORD_RE = Regex(
        "(验证码|校验码|动态码|安全码|动态密码|一次性密码|verification\\s*code|security\\s*code|one[- ]?time\\s*(?:code|password|pin)|passcode|\\botp\\b)",
        RegexOption.IGNORE_CASE,
    )
    private val PICKUP_RE = Regex("(取件码|取货码|驿站|快递柜|菜鸟|丰巢)")
    private val LOGIN_VERIFY_RE = Regex("(登录|注册|绑定|验证|校验|安全|支付确认)")
    private val DECIMAL_AMOUNT_RE = Regex("\\d+\\.\\d+")
    private val CODE_NEAR_KEYWORD_RE = Regex(
        "(?:验证码|校验码|动态码|安全码|动态密码|verification\\s*code|security\\s*code|passcode|\\botp\\b)[^0-9A-Za-z]{0,12}(\\d{4,8})",
        RegexOption.IGNORE_CASE,
    )
    private val CODE_BEFORE_KEYWORD_RE = Regex(
        "(?<![\\d.])(\\d{4,8})(?![\\d.])[^0-9A-Za-z]{0,12}(?:为您的)?(?:验证码|校验码|动态码|is\\s+your\\s+(?:verification|otp)\\s+code)",
        RegexOption.IGNORE_CASE,
    )
    private val FALLBACK_DIGITS_RE = Regex("(?<![\\d.])(\\d{4,8})(?![\\d.])")
    private val YEAR_RE = Regex("20[2-3]\\d")

    fun extract(title: String, text: String): String? {
        val combined = listOf(title.trim(), text.trim()).filter { it.isNotEmpty() }.joinToString("\n")
        if (combined.isBlank()) return null
        if (!OTP_KEYWORD_RE.containsMatchIn(combined)) return null
        if (PICKUP_RE.containsMatchIn(combined) && !LOGIN_VERIFY_RE.containsMatchIn(combined)) return null

        CODE_NEAR_KEYWORD_RE.find(combined)?.groupValues?.getOrNull(1)?.let { return it }
        CODE_BEFORE_KEYWORD_RE.find(combined)?.groupValues?.getOrNull(1)?.let { return it }

        val withoutAmounts = DECIMAL_AMOUNT_RE.replace(combined, " ")
        return FALLBACK_DIGITS_RE.findAll(withoutAmounts)
            .map { it.groupValues[1] }
            .firstOrNull { candidate -> !YEAR_RE.matches(candidate) }
    }
}
