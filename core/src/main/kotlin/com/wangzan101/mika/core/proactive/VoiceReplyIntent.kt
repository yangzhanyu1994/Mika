package com.wangzan101.mika.core.proactive

sealed interface ReplyIntent {
    data object Confirm : ReplyIntent
    data object Cancel : ReplyIntent
    data class Draft(val text: String) : ReplyIntent
    data object Unknown : ReplyIntent
}

/** 耳机免提场景下的语音回复指令与确认解析（纯规则，无网络调用）。 */
object VoiceReplyIntent {
    private val PUNCT_RE = Regex("[\\s。，,！？!?.；;：:]+")
    private val CANCEL_WORDS = setOf("取消", "不用", "不用了", "算了", "不回", "跳过", "不要", "关闭", "cancel", "no", "skip", "nevermind")
    private val CONFIRM_WORDS = setOf("确认", "确认发送", "发送", "发吧", "发", "好", "好的", "可以", "没问题", "是的", "对", "嗯", "发出去", "confirm", "yes", "send", "ok")
    private val REPLY_PREFIX_RE = Regex(
        "^(?:帮我|请)?(?:回复他|回复她|回他|回她|回复|告诉他|告诉她|跟他说|跟她说|说一下|说|reply(?:\\s+with)?)\\s*[:：，,]?\\s*(.+)$",
        RegexOption.IGNORE_CASE,
    )

    fun parseReplyCommand(raw: String): ReplyIntent {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ReplyIntent.Unknown
        val normalized = PUNCT_RE.replace(trimmed, "").lowercase()
        if (normalized.isEmpty()) return ReplyIntent.Unknown
        if (normalized in CANCEL_WORDS) return ReplyIntent.Cancel
        if (normalized in CONFIRM_WORDS) return ReplyIntent.Confirm

        val prefixed = REPLY_PREFIX_RE.find(trimmed)?.groupValues?.getOrNull(1)?.trim()
        if (prefixed != null) {
            val body = prefixed.trim().trim('"', '“', '”', '\'')
            val bodyNorm = PUNCT_RE.replace(body, "").lowercase()
            return if (bodyNorm.isEmpty()) ReplyIntent.Unknown
            else if (bodyNorm in CANCEL_WORDS) ReplyIntent.Cancel
            else ReplyIntent.Draft(body)
        }
        val body = trimmed.trim().trim('"', '“', '”', '\'')
        val bodyNorm = PUNCT_RE.replace(body, "").lowercase()
        if (bodyNorm.isEmpty()) return ReplyIntent.Unknown
        if (bodyNorm in CANCEL_WORDS) return ReplyIntent.Cancel
        if (bodyNorm in CONFIRM_WORDS) return ReplyIntent.Confirm
        return if (bodyNorm.length >= 2) ReplyIntent.Draft(body) else ReplyIntent.Unknown
    }

    /** 二次发送确认严格判定：只认显式确认词，绝不把杂音或普通陈述误发出去。 */
    fun isConfirmation(raw: String): Boolean {
        val normalized = PUNCT_RE.replace(raw.trim(), "").lowercase()
        return normalized in CONFIRM_WORDS
    }
}
