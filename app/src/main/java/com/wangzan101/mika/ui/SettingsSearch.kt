package com.wangzan101.mika.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import com.wangzan101.mika.ui.components.TileTone

/** 设置内搜索索引条目，涵盖设置首页、语音中心与高级子页。 */
@Immutable
data class SettingsSearchEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val group: String,
    val keywords: List<String> = emptyList(),
    val icon: ImageVector,
    val tone: TileTone = TileTone.Neutral,
    val onClick: () -> Unit,
)

/**
 * 纯函数过滤与排序设置条目：
 * - 多词按空白拆分，要求每词均命中标题、副标题、分组或关键词别名之一（忽略大小写）；
 * - 按标题前缀 > 标题包含 > 关键词精确/包含 > 副标题/分组包含排序。
 */
internal fun filterSettingsEntries(
    entries: List<SettingsSearchEntry>,
    query: String,
): List<SettingsSearchEntry> {
    val terms = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (terms.isEmpty()) return emptyList()

    data class Scored(val entry: SettingsSearchEntry, val score: Int)

    return entries.mapNotNull { entry ->
        val titleLower = entry.title.lowercase()
        val subLower = entry.subtitle.lowercase()
        val groupLower = entry.group.lowercase()
        val kwLower = entry.keywords.map { it.lowercase() }

        var totalScore = 0
        for (term in terms) {
            val score = when {
                titleLower.startsWith(term) -> 100
                titleLower.contains(term) -> 80
                kwLower.any { it == term } -> 70
                kwLower.any { it.contains(term) } -> 55
                subLower.contains(term) -> 35
                groupLower.contains(term) -> 20
                else -> 0
            }
            if (score == 0) return@mapNotNull null
            totalScore += score
        }
        Scored(entry, totalScore)
    }
        .sortedByDescending { it.score }
        .map { it.entry }
}
