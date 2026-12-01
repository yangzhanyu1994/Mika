package com.wangzan101.mika.core.memory

/** On-device filtering before queueing or sending any text to the extraction model. */
object MemoryCapturePolicy {
    private val privateText = Regex(
        "别记|不要记|不用记|不许记|不留记录|不要保存|do not (?:remember|save|store)|don't (?:remember|save|store)|off the record",
        RegexOption.IGNORE_CASE,
    )
    private val explicit = Regex(
        "记住|请记下|更正|改成|remember that|please remember|actually|correction",
        RegexOption.IGNORE_CASE,
    )
    private val temporary = Regex("这次|这一次|今天先|仅此一次|this time|just for today", RegexOption.IGNORE_CASE)

    fun accepts(text: String): Boolean =
        text.length in 1..2_000 && text.isNotBlank() && !privateText.containsMatchIn(text) &&
            SensitiveFilter.hit(text) == null

    const val ACTIVE_SCORE = 80
    const val CANDIDATE_SCORE = 50

    private val explicitPreference = Regex(
        """^(?:请)?记住[：:，, ]*(我(?:一直|平时|通常)?(?:喜欢|偏好|不吃|不喝)[^。！？!?.]{2,150})[。！!]?$""",
    )

    private val preferenceTopic = Regex("(?:喜欢|偏好|不吃|不喝)(.+)$")

    internal fun preferenceKeyword(content: String): String? =
        preferenceTopic.find(content)?.groupValues?.get(1)?.trim()?.takeIf { it.length in 2..30 }

    /** A small local path for unambiguous, explicit preferences. Other statements use the worker. */
    fun explicitlyRequestedPreference(text: String): String? {
        if (!accepts(text) || temporary.containsMatchIn(text)) return null
        return explicitPreference.matchEntire(text.trim())?.groupValues?.get(1)
            ?.removePrefix("我")?.let { "用户$it" }
    }

    fun score(kind: MemoryKind, quote: String): Int {
        if (!accepts(quote) || temporary.containsMatchIn(quote)) return 0
        val clarity = if (explicit.containsMatchIn(quote)) 100 else 61
        val longevity = when (kind) {
            MemoryKind.fact -> 84
            MemoryKind.preference -> 80
            MemoryKind.procedure -> 72
        }
        val usefulness = when (kind) {
            MemoryKind.fact -> 84
            MemoryKind.preference -> 76
            MemoryKind.procedure -> 76
        }
        val reliability = 90
        return (35 * clarity + 25 * longevity + 25 * usefulness + 15 * reliability) / 100
    }

    internal fun normalize(text: String): String =
        java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKC)
            .filterNot { it.isWhitespace() }.trimEnd('。', '.', '！', '!', '，', ',').lowercase()

    internal fun fingerprint(text: String): String = java.security.MessageDigest.getInstance("SHA-256")
        .digest(normalize(text).encodeToByteArray()).joinToString("") { "%02x".format(it) }

    fun correction(quote: String): Boolean =
        explicit.containsMatchIn(quote) || CORRECTION.containsMatchIn(quote)

    private val CORRECTION = Regex("现在|不再|搬到|改为|instead|no longer|now live", RegexOption.IGNORE_CASE)
}
