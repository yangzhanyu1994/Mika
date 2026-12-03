package com.wangzan101.mika.miniapp.ui

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import com.wangzan101.mika.R

/**
 * 空间应用的网页视觉风格目录：供创建工作台、运行态换肤、沉浸状态栏配色与 AI 生成指令共用。
 */
internal data class SpaceStyleSpec(
    val id: String,
    @StringRes val nameRes: Int,
    @StringRes val taglineRes: Int,
    /** 预览卡片与 WebView 初始底色，避免深色主题加载瞬间白屏闪一下。 */
    val canvas: Color,
    val card: Color,
    val accent: Color,
    val accentSecondary: Color,
    val ink: Color,
    val border: Color,
    val darkChrome: Boolean? = null,
    val cornerDp: Int = 10,
    val hardShadow: Boolean = false,
    /** 发给 AI 的视觉设计语言指引。 */
    val promptGuide: String,
)

internal enum class SpaceKind(@StringRes val labelRes: Int, val promptHint: String) {
    Auto(R.string.space_kind_auto, "根据需求智能决定纯网页互动或本地 SQLite 数据库"),
    WebOnly(R.string.space_kind_web, "纯前端互动/展示网页（无需建 SQLite 表，专注精致视觉、动效与交互体验）"),
    DataApp(R.string.space_kind_data, "数据驱动网页应用（设计本地 SQLite 表、声明读写动作，并搭配高颜值网页界面）"),
}

internal data class SpaceTemplate(
    @StringRes val labelRes: Int,
    val defaultStyle: String,
    val defaultKind: SpaceKind,
    @StringRes val seedRes: Int,
)

internal object SpaceStyles {
    val apple = SpaceStyleSpec(
        id = "apple",
        nameRes = R.string.space_style_apple,
        taglineRes = R.string.space_style_apple_tag,
        canvas = Color(0xFFF5F5F7),
        card = Color(0xFFFFFFFF),
        accent = Color(0xFF0071E3),
        accentSecondary = Color(0xFF6E56CF),
        ink = Color(0xFF1D1D1F),
        border = Color(0x14000000),
        darkChrome = false,
        cornerDp = 14,
        promptGuide = "苹果官网风（apple）：极净浅灰白背景(#f5f5f7)配纯白柔和阴影卡片，大字号紧字距标题与渐变关键词高光(.web-gradient-text)，克制苹果蓝(#0071e3)胶囊按钮，大量呼吸留白与分段产品叙事感。",
    )

    val swiss = SpaceStyleSpec(
        id = "swiss",
        nameRes = R.string.space_style_swiss,
        taglineRes = R.string.space_style_swiss_tag,
        canvas = Color(0xFFFFFFFF),
        card = Color(0xFFFAFAFA),
        accent = Color(0xFFE03131),
        accentSecondary = Color(0xFF111111),
        ink = Color(0xFF111111),
        border = Color(0xFF18181B),
        darkChrome = false,
        cornerDp = 3,
        promptGuide = "瑞士极简风（swiss）：画廊纯白底、精细 1px 黑线网格与极小圆角，强对比无衬线排版、朱红点缀与精准数据对齐。",
    )

    val glass = SpaceStyleSpec(
        id = "glass",
        nameRes = R.string.space_style_glass,
        taglineRes = R.string.space_style_glass_tag,
        canvas = Color(0xFFEEF4FF),
        card = Color(0xB8FFFFFF),
        accent = Color(0xFF4F46E5),
        accentSecondary = Color(0xFF06B6D4),
        ink = Color(0xFF141B2D),
        border = Color(0xCCFFFFFF),
        darkChrome = false,
        cornerDp = 14,
        promptGuide = "极光毛玻璃风（glass）：柔和多色径向极光渐变背景、半透明毛玻璃磨砂卡片(backdrop-filter)与亮白细描边，通透轻盈有层次。",
    )

    val editorial = SpaceStyleSpec(
        id = "editorial",
        nameRes = R.string.space_style_editorial,
        taglineRes = R.string.space_style_editorial_tag,
        canvas = Color(0xFFF6F1E7),
        card = Color(0xFFFCFAF4),
        accent = Color(0xFF8F2D2D),
        accentSecondary = Color(0xFF2F5D50),
        ink = Color(0xFF221D17),
        border = Color(0x33221D17),
        darkChrome = false,
        cornerDp = 6,
        promptGuide = "报刊杂志风（editorial）：米白暖纸底(#f6f1e7)、衬线大标题与双线刊头分隔、深绯红点缀与舒适的杂志阅读排版。",
    )

    val bento = SpaceStyleSpec(
        id = "bento",
        nameRes = R.string.space_style_bento,
        taglineRes = R.string.space_style_bento_tag,
        canvas = Color(0xFF0B0D12),
        card = Color(0xFF161B26),
        accent = Color(0xFF38BDF8),
        accentSecondary = Color(0xFF818CF8),
        ink = Color(0xFFF3F5F9),
        border = Color(0x1FFFFFFF),
        darkChrome = true,
        cornerDp = 14,
        promptGuide = "暗夜 Bento 看板风（bento）：深炭黑底(#0b0d12)、模块化 Bento Grid 网格卡片(.web-bento)、冰蓝/靛紫高亮大数字指标，现代仪表盘质感。",
    )

    val brutal = SpaceStyleSpec(
        id = "brutal",
        nameRes = R.string.space_style_brutal,
        taglineRes = R.string.space_style_brutal_tag,
        canvas = Color(0xFFFFF9E8),
        card = Color(0xFFFFFFFF),
        accent = Color(0xFFFF5A36),
        accentSecondary = Color(0xFFFFD43B),
        ink = Color(0xFF141414),
        border = Color(0xFF141414),
        darkChrome = false,
        cornerDp = 8,
        hardShadow = true,
        promptGuide = "波普手账风（brutal）：暖奶油底配 2px 粗黑边框与 4px 硬偏移阴影，明快高饱和色块与按压回弹按钮，活泼有趣。",
    )

    val cyber = SpaceStyleSpec(
        id = "cyber",
        nameRes = R.string.space_style_cyber,
        taglineRes = R.string.space_style_cyber_tag,
        canvas = Color(0xFF050811),
        card = Color(0xFF0B1222),
        accent = Color(0xFF00F0FF),
        accentSecondary = Color(0xFFFF2E93),
        ink = Color(0xFFE2F8FF),
        border = Color(0x6600F0FF),
        darkChrome = true,
        cornerDp = 5,
        promptGuide = "赛博终端风（cyber）：午夜暗黑底、等宽科技字体、荧光青(#00f0ff)与洋红(#ff2e93)霓虹细边框，未来感控制面板风格。",
    )

    val custom = SpaceStyleSpec(
        id = "custom",
        nameRes = R.string.space_style_custom,
        taglineRes = R.string.space_style_custom_tag,
        canvas = Color(0xFFF4F1FF),
        card = Color(0xFFFFFFFF),
        accent = Color(0xFF7C3AED),
        accentSecondary = Color(0xFFEC4899),
        ink = Color(0xFF1F1638),
        border = Color(0x287C3AED),
        darkChrome = null,
        cornerDp = 12,
        promptGuide = "自由定制风格（custom）：完全围绕用户的风格描述独立设计专属配色、字体层级、背景质感、卡片材质与微动效。",
    )

    val auto = SpaceStyleSpec(
        id = "auto",
        nameRes = R.string.space_style_auto,
        taglineRes = R.string.space_style_auto_tag,
        canvas = Color(0xFFFCFCFB),
        card = Color(0xFFF2F2F0),
        accent = Color(0xFF2A78D6),
        accentSecondary = Color(0xFF6250D6),
        ink = Color(0xFF1B1B1D),
        border = Color(0x26000000),
        darkChrome = null,
        cornerDp = 10,
        promptGuide = "跟随 Mika 当前浅色/深色外观主题。",
    )

    /** 创建工作台展示的 8 张风格卡片（7 套精心设计预设 + 自由定制）。 */
    val creatorChoices: List<SpaceStyleSpec> = listOf(apple, swiss, glass, editorial, bento, brutal, cyber, custom)

    /** 运行态换肤面板展示的风格选项（7 套预设 + 跟随系统主题）。 */
    val runtimeChoices: List<SpaceStyleSpec> = listOf(apple, swiss, glass, editorial, bento, brutal, cyber, auto)

    fun byId(id: String?): SpaceStyleSpec = when (id) {
        apple.id -> apple
        swiss.id -> swiss
        glass.id -> glass
        editorial.id -> editorial
        bento.id -> bento
        brutal.id -> brutal
        cyber.id -> cyber
        custom.id -> custom
        else -> auto
    }

    /** 创建工作台里的快捷场景灵感。 */
    val templates: List<SpaceTemplate> = listOf(
        SpaceTemplate(R.string.space_tpl_showcase, "apple", SpaceKind.WebOnly, R.string.space_tpl_showcase_seed),
        SpaceTemplate(R.string.space_tpl_briefing, "editorial", SpaceKind.DataApp, R.string.space_tpl_briefing_seed),
        SpaceTemplate(R.string.space_tpl_dashboard, "bento", SpaceKind.DataApp, R.string.space_tpl_dashboard_seed),
        SpaceTemplate(R.string.space_tpl_habit, "brutal", SpaceKind.DataApp, R.string.space_tpl_habit_seed),
        SpaceTemplate(R.string.space_tpl_ledger, "glass", SpaceKind.DataApp, R.string.space_tpl_ledger_seed),
        SpaceTemplate(R.string.space_tpl_quote, "swiss", SpaceKind.DataApp, R.string.space_tpl_quote_seed),
    )

    /** 拼装发给工作模式创建空间应用的结构化指令（保证命中 isExplicitSpaceRequest 路由）。 */
    fun buildCreationPrompt(
        idea: String,
        styleId: String,
        kind: SpaceKind,
        customStyleNote: String = "",
    ): String {
        val spec = byId(styleId)
        val trimmedIdea = idea.trim()
        val styleLine = if (styleId == custom.id && customStyleNote.isNotBlank()) {
            "自由定制风格（custom），风格要求：${customStyleNote.trim()}"
        } else {
            spec.promptGuide
        }
        return buildString {
            append("新建空间应用：")
            append(trimmedIdea)
            append("\n\n【网页视觉与形态要求】")
            append("\n- 视觉风格：").append(styleLine)
            append("\n- manifest 请设置 \"style\": \"").append(spec.id).append("\", \"chrome\": \"immersive\"")
            if (spec.id != auto.id && spec.id != custom.id) {
                append("，页面引入 https://lib.mika.local/1/themes.css 并结合自定义 HTML/CSS 布局（如 Hero、Bento 卡片、SVG 图标/微动效），呈现精致的移动端沉浸式网页效果。")
            } else {
                append("，可自由编写精美 HTML/CSS/SVG 动效与排版，打造高颜值移动端沉浸式网页。")
            }
            append("\n- 页面形态：").append(kind.promptHint)
        }
    }
}
