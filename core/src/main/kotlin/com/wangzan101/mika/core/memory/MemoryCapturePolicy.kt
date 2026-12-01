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

    fun score(kind: MemoryKind, quote: String): Int {
        if (!accepts(quote) || temporary.containsMatchIn(quote)) return 0
        if (explicit.containsMatchIn(quote)) return 90
        return when (kind) {
            MemoryKind.fact -> 70
            MemoryKind.preference -> 65
            MemoryKind.procedure -> 60
        }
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
