package com.wangzan101.mika.core.proactive

data class NoticeRule(
    val id: String,
    val keyword: String,
    val appPackage: String? = null,
    val highlight: Boolean = true,
    val speak: Boolean = false,
    val enabled: Boolean = true,
)

data class RuleMatch(
    val matched: Boolean = false,
    val highlight: Boolean = false,
    val speak: Boolean = false,
    val matchedKeyword: String? = null,
)

data class GraphEntityHint(
    val name: String,
    val tag: String,
)

data class GraphMatch(
    val entityName: String,
    val tag: String,
    val boost: Int,
)

/** 本地零 Token 关键词/重点人规则匹配。 */
object NoticeRuleMatcher {
    fun match(rules: List<NoticeRule>, packageName: String, title: String, text: String): RuleMatch {
        if (rules.isEmpty()) return RuleMatch()
        var highlight = false
        var speak = false
        var firstKeyword: String? = null
        val haystack = "$title\n$text"
        for (rule in rules) {
            if (!rule.enabled) continue
            val kw = rule.keyword.trim()
            if (kw.isEmpty()) continue
            if (!rule.appPackage.isNullOrBlank() && !rule.appPackage.equals(packageName, ignoreCase = true)) continue
            if (haystack.contains(kw, ignoreCase = true)) {
                if (firstKeyword == null) firstKeyword = kw
                if (rule.highlight) highlight = true
                if (rule.speak) speak = true
            }
        }
        return RuleMatch(
            matched = firstKeyword != null,
            highlight = highlight,
            speak = speak,
            matchedKeyword = firstKeyword,
        )
    }
}

/** 个人知识图谱重要度加权：优先命中发言人/标题，其次命中正文；屏蔽泛化自称与超短词。 */
object NoticeGraphScorer {
    private val SELF_WORDS = setOf("我", "用户", "本人", "自己", "me", "user", "self")

    fun score(entities: List<GraphEntityHint>, title: String, text: String): GraphMatch? {
        if (entities.isEmpty()) return null
        var best: GraphMatch? = null
        for (entity in entities) {
            val name = entity.name.trim()
            if (name.length < 2) continue
            if (name.lowercase() in SELF_WORDS) continue
            val boost = when {
                title.contains(name, ignoreCase = true) -> 30
                text.contains(name, ignoreCase = true) -> 15
                else -> 0
            }
            if (boost > 0 && (best == null || boost > best.boost)) {
                best = GraphMatch(entityName = name, tag = entity.tag, boost = boost)
            }
        }
        return best
    }
}
