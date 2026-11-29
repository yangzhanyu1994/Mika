package com.wangzan101.mika.ui

import com.wangzan101.mika.R
import com.wangzan101.mika.i18n.tr
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.wangzan101.mika.ui.theme.MikaTheme

/** 按 Markdown 显示一段回答；流式草稿用临时闭合的语法预览。 */
private val LocalReportStyle = staticCompositionLocalOf { false }

/** 为流式输出末尾至多 [tailCount] 个字符施加渐进透明度，让新涌出的文字柔和浮现且不切坏代理对。 */
internal fun fadeTrailingText(
    text: AnnotatedString,
    baseColor: Color,
    tailCount: Int = 10,
): AnnotatedString {
    val raw = text.text
    if (raw.isEmpty() || tailCount <= 0) return text
    val totalCodePoints = raw.codePointCount(0, raw.length)
    val count = minOf(tailCount, totalCodePoints)
    if (count <= 0) return text
    val startOffset = raw.offsetByCodePoints(raw.length, -count)
    return buildAnnotatedString {
        append(text)
        var offset = startOffset
        for (i in 0 until count) {
            val nextOffset = raw.offsetByCodePoints(offset, 1)
            val t = if (count == 1) 0f else i.toFloat() / (count - 1).toFloat()
            val alpha = (0.94f - 0.76f * t).coerceIn(0.18f, 0.94f)
            addStyle(SpanStyle(color = baseColor.copy(alpha = alpha)), offset, nextOffset)
            offset = nextOffset
        }
    }
}

@Composable
fun MarkdownText(markdown: String, style: TextStyle, modifier: Modifier = Modifier, streaming: Boolean = false, reportStyle: Boolean = false) {
    val streamingTail = streaming && !MikaTheme.reduceMotion
    MarkdownDocument(markdown, streaming, reportStyle) { blocks ->
        MarkdownBlocks(blocks, style, modifier, gap = if (reportStyle) 16 else 8, streamingTail = streamingTail)
    }
}

@Composable
internal fun MarkdownDocument(markdown: String, streaming: Boolean = false, reportStyle: Boolean = false, content: @Composable (List<MdBlock>) -> Unit) {
    // 流式片段更新频繁，在后台解析；上一帧保留到新片段准备好，避免主线程卡顿和文字闪空。
    val colors = MikaTheme.colors
    val styles = remember(colors, reportStyle) { MarkdownModel.Styles.of(colors, if (reportStyle) FontWeight.Bold else FontWeight.SemiBold) }
    val blocks = if (streaming) {
        val parsed by produceState<List<MdBlock>>(emptyList(), markdown, styles) {
            value = withContext(Dispatchers.Default) { MarkdownModel.parseStreaming(markdown, styles) }
        }
        parsed
    } else remember(markdown, styles) { MarkdownModel.parse(markdown, styles) }
    val context = LocalContext.current
    val uriHandler = remember(context) {
        object : UriHandler {
            override fun openUri(uri: String) {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(context, tr(R.string.no_app_for_link), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    CompositionLocalProvider(LocalUriHandler provides uriHandler, LocalReportStyle provides reportStyle) {
        content(blocks)
    }
}

@Composable
internal fun MarkdownBlocks(
    blocks: List<MdBlock>,
    style: TextStyle,
    modifier: Modifier = Modifier,
    depth: Int = 0,
    gap: Int = 8,
    streamingTail: Boolean = false,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap.dp)) {
        blocks.forEachIndexed { idx, b -> Block(b, style, depth, streamingTail = streamingTail && idx == blocks.lastIndex) }
    }
}

@Composable
private fun Block(b: MdBlock, style: TextStyle, depth: Int, streamingTail: Boolean = false) {
    val trailingColor = if (style.color != Color.Unspecified) style.color else MikaTheme.colors.ink
    when (b) {
        is MdBlock.Para -> Text(if (streamingTail) fadeTrailingText(b.text, trailingColor) else b.text, style = style)
        is MdBlock.Heading -> Text(
            if (streamingTail) fadeTrailingText(b.text, trailingColor) else b.text,
            Modifier.padding(top = if (LocalReportStyle.current) 12.dp else 2.dp),
            style = style.copy(
                fontSize = when (b.level) { 1 -> 19.sp; 2 -> 17.5.sp; 3 -> 16.sp; else -> style.fontSize },
                lineHeight = when (b.level) { 1 -> 25.sp; 2 -> 23.sp; else -> style.lineHeight },
                fontWeight = if (LocalReportStyle.current) FontWeight.Bold else FontWeight.SemiBold,
            ),
        )
        is MdBlock.Code -> Box(
            Modifier.fillMaxWidth().background(MikaTheme.colors.fill, RoundedCornerShape(10.dp))
                .horizontalScroll(rememberScrollState()).padding(horizontal = 11.dp, vertical = 9.dp),
        ) {
            Text(b.code, style = style.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp), softWrap = false)
        }
        is MdBlock.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(MikaTheme.colors.hair, RoundedCornerShape(2.dp)))
            MarkdownBlocks(b.blocks, style.copy(color = MikaTheme.colors.ink2), Modifier.padding(start = 10.dp), depth + 1, streamingTail = streamingTail)
        }
        is MdBlock.ListBlock -> {
            val rows = if (depth == 0 && !LocalReportStyle.current) remember(b) { b.resultRows() } else null
            if (rows != null) {
                ResultRows(rows, style)
            } else Column(verticalArrangement = Arrangement.spacedBy(if (b.tight) 3.dp else 8.dp)) {
                b.items.forEachIndexed { i, item ->
                    val reportItem = LocalReportStyle.current && depth == 0
                    Row(Modifier.then(if (reportItem) Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(MikaTheme.colors.bg).padding(14.dp) else Modifier)) {
                        val marker = if (b.start != null) "${b.start + i}." else if (depth % 2 == 0) "•" else "◦"
                        Text(marker, Modifier.widthIn(min = 18.dp).padding(end = 6.dp), style = style.copy(color = if (reportItem) MikaTheme.colors.accent else MikaTheme.colors.ink2))
                        MarkdownBlocks(item, style, depth = depth + 1, gap = if (b.tight) 3 else 8, streamingTail = streamingTail && i == b.items.lastIndex)
                    }
                }
            }
        }
        is MdBlock.Table -> if (!LocalReportStyle.current && b.header.size == 2) {
            ResultRows(b.rows.map { it[0] to it[1] }, style, b.header[0] to b.header[1])
        } else TableBlock(b, style)
        MdBlock.Rule -> Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(0.5.dp).background(MikaTheme.colors.hair))
    }
}

/** Two columns fit the available width, including the assistant's narrow floating window. */
@Composable
private fun ResultRows(
    rows: List<Pair<AnnotatedString, AnnotatedString>>,
    style: TextStyle,
    header: Pair<AnnotatedString, AnnotatedString>? = null,
) {
    val colors = MikaTheme.colors
    Column(Modifier.fillMaxWidth()) {
        val allRows = listOfNotNull(header) + rows
        allRows.forEachIndexed { index, (label, value) ->
            if (index > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(colors.hair))
            val titleRow = header != null && index == 0
            Row(
                Modifier.fillMaxWidth()
                    .then(if (titleRow) Modifier.background(colors.fill) else Modifier)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(label, Modifier.weight(0.36f), style = style.copy(fontWeight = FontWeight.SemiBold, color = colors.ink2))
                Text(value, Modifier.weight(0.64f), style = if (titleRow) style.copy(fontWeight = FontWeight.SemiBold) else style)
            }
        }
    }
}

/** 表格:各列取本列最宽的格(有上限,超了换行),各行取本行最高的格;整张表可左右滑动。 */
@Composable
private fun TableBlock(t: MdBlock.Table, style: TextStyle) {
    val report = LocalReportStyle.current
    val cols = t.header.size
    if (cols == 0) return
    val cellStyle = style.copy(fontSize = 13.5.sp, lineHeight = 19.sp)
    val rows = listOf(t.header) + t.rows
    Box(Modifier.then(if (report) Modifier.clip(RoundedCornerShape(16.dp)).background(MikaTheme.colors.surface) else Modifier)
        .horizontalScroll(rememberScrollState())) {
        Layout(
            content = {
                rows.forEachIndexed { r, row ->
                    row.forEach { cell ->
                        Box(
                            Modifier.then(if (report) Modifier else Modifier.border(0.5.dp, MikaTheme.colors.hair))
                                .then(if (r == 0) Modifier.background(MikaTheme.colors.fill) else Modifier)
                                .padding(horizontal = if (report) 12.dp else 9.dp, vertical = if (report) 12.dp else 6.dp),
                        ) {
                            Text(cell, style = if (r == 0) cellStyle.copy(fontWeight = FontWeight.SemiBold) else cellStyle)
                        }
                    }
                }
            },
            modifier = if (report) Modifier else Modifier.border(0.5.dp, MikaTheme.colors.hair, RoundedCornerShape(2.dp)),
        ) { measurables, _ ->
            val maxCol = 240.dp.roundToPx()
            val minCol = 48.dp.roundToPx()
            val widths = IntArray(cols)
            measurables.forEachIndexed { i, m ->
                val c = i % cols
                widths[c] = maxOf(widths[c], m.maxIntrinsicWidth(Constraints.Infinity).coerceIn(minCol, maxCol))
            }
            val heights = measurables.chunked(cols).map { row -> row.withIndex().maxOf { (c, m) -> m.minIntrinsicHeight(widths[c]) } }
            // 同一行的格一样高,边框和表头底色才对齐
            val placeables = measurables.mapIndexed { i, m -> m.measure(Constraints.fixed(widths[i % cols], heights[i / cols])) }
            layout(widths.sum(), heights.sum()) {
                var y = 0
                placeables.chunked(cols).forEachIndexed { r, row ->
                    var x = 0
                    row.forEachIndexed { c, p ->
                        p.place(x, y)
                        x += widths[c]
                    }
                    y += heights[r]
                }
            }
        }
    }
}
