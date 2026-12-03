package com.wangzan101.mika.miniapp.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.R
import com.wangzan101.mika.core.miniapp.Suggestion
import com.wangzan101.mika.ui.components.BarIconButton
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.TopBar
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaSize
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType

/**
 * 小应用页菜单里的一项。版本、数据来源、变化记录、导出、放到桌面、钉到胶囊、删除（设计稿 §8.1）
 * 由后面的任务各自加进 [com.wangzan101.mika.miniapp.MiniAppActivity] 的菜单列表；一项都没有时不显示 ⋯。
 * [destructive] 为真时（删除）文字和图标用出错红。
 */
data class MiniAppMenuItem(
    val label: String,
    val icon: ImageVector,
    val tag: String,
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * 小应用页的外框（设计稿 §8.1、§11.5、§13）：
 * - 标准模式：顶栏是名字、「切换风格」「问 Mika」「改一改」和菜单；下面是页面。
 * - 沉浸网页模式（[immersive]）：网页铺满整屏，上方叠加轻盈半透明悬浮胶囊控制条，并支持一键收起成角落微胶囊，
 *   让手机内呈现接近原生全屏移动网页体验。
 */
@Composable
fun MiniAppScaffold(
    title: String,
    paused: Boolean,
    suggestion: Suggestion?,
    menu: List<MiniAppMenuItem>,
    onBack: () -> Unit,
    onAsk: () -> Unit,
    onEdit: () -> Unit,
    onAccept: (Suggestion) -> Unit,
    onDismiss: (Suggestion) -> Unit,
    immersive: Boolean = false,
    darkSurface: Boolean = false,
    onStyle: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val c = MikaTheme.colors
    if (!immersive) {
        Column(Modifier.fillMaxSize().background(c.bg)) {
            TopBar(
                title = title,
                left = MikaIcons.Back,
                onLeft = onBack,
                leftLabel = stringResource(R.string.back),
                right = {
                    if (onStyle != null) BarIconButton(MikaIcons.Spark, stringResource(R.string.space_menu_style), onStyle)
                    BarIconButton(MikaIcons.Message, stringResource(R.string.miniapp_ask_mika), onAsk)
                    BarIconButton(MikaIcons.Edit, stringResource(R.string.miniapp_edit), onEdit)
                    if (menu.isNotEmpty()) MoreMenu(menu)
                },
            )
            if (paused) PausedBanner()
            if (suggestion != null) SuggestionStrip(suggestion, paused, onAccept, onDismiss)
            Box(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().imePadding()) { content() }
        }
        return
    }

    var collapsed by rememberSaveable { mutableStateOf(false) }
    val pillBg = if (darkSurface) Color(0xBF121620) else Color(0xCCFFFFFF)
    val pillBorder = if (darkSurface) Color(0x33FFFFFF) else Color(0x1F000000)
    val pillInk = if (darkSurface) Color(0xFFF3F6FB) else Color(0xFF1A1C20)

    Box(Modifier.fillMaxSize()) {
        // 整屏铺满的沉浸网页内容
        Box(Modifier.fillMaxSize().imePadding()) { content() }

        // 悬浮轻控制条（位于状态栏下方，可收起成右上角微胶囊）
        Column(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AnimatedContent(collapsed, label = "immersive-bar") { isCollapsed ->
                if (isCollapsed) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Row(
                            Modifier
                                .clip(CircleShape)
                                .background(pillBg)
                                .border(0.75.dp, pillBorder, CircleShape)
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                .testTag("miniapp-immersive-pill"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FloatingIconBtn(MikaIcons.Back, stringResource(R.string.back), pillInk, onBack)
                            Box(Modifier.width(1.dp).height(14.dp).background(pillBorder))
                            FloatingIconBtn(MikaIcons.More, stringResource(R.string.space_bar_expand), pillInk) { collapsed = false }
                        }
                    }
                } else {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(pillBg)
                            .border(0.75.dp, pillBorder, RoundedCornerShape(22.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                            .testTag("miniapp-immersive-bar"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FloatingIconBtn(MikaIcons.Back, stringResource(R.string.back), pillInk, onBack)
                        Text(
                            title,
                            Modifier.weight(1f).padding(horizontal = 4.dp),
                            style = MikaType.Body,
                            color = pillInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (onStyle != null) {
                            FloatingIconBtn(MikaIcons.Spark, stringResource(R.string.space_menu_style), pillInk, onStyle)
                        }
                        FloatingIconBtn(MikaIcons.Message, stringResource(R.string.miniapp_ask_mika), pillInk, onAsk)
                        FloatingIconBtn(MikaIcons.Edit, stringResource(R.string.miniapp_edit), pillInk, onEdit)
                        FloatingIconBtn(MikaIcons.Close, stringResource(R.string.space_bar_collapse), pillInk) { collapsed = true }
                        if (menu.isNotEmpty()) MoreMenu(menu, tint = pillInk)
                    }
                }
            }
            if (paused) {
                Box(Modifier.clip(RoundedCornerShape(14.dp))) { PausedBanner() }
            }
            if (suggestion != null) {
                Box(Modifier.clip(RoundedCornerShape(14.dp))) { SuggestionStrip(suggestion, paused, onAccept, onDismiss) }
            }
        }
    }
}

@Composable
private fun FloatingIconBtn(icon: ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, Modifier.size(19.dp), tint = tint)
    }
}

@Composable
private fun PausedBanner() {
    val c = MikaTheme.colors
    Text(
        stringResource(R.string.miniapp_paused),
        Modifier.fillMaxWidth().background(c.warnSoft).padding(horizontal = 16.dp, vertical = 8.dp).testTag("miniapp-paused"),
        style = MikaType.Caption, color = c.warn,
    )
}

@Composable
private fun SuggestionStrip(s: Suggestion, paused: Boolean, onAccept: (Suggestion) -> Unit, onDismiss: (Suggestion) -> Unit) {
    val c = MikaTheme.colors
    Row(
        Modifier.fillMaxWidth().background(c.accentSoft).padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp).testTag("miniapp-suggestion"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(R.string.miniapp_suggestion, s.text), Modifier.weight(1f), style = MikaType.Caption, color = c.ink, maxLines = 3)
        MikaButton(stringResource(R.string.miniapp_suggestion_no), { onDismiss(s) }, kind = ButtonKind.Text, size = ButtonSize.Small)
        MikaButton(stringResource(R.string.miniapp_suggestion_yes), { onAccept(s) }, size = ButtonSize.Small, enabled = !paused)
    }
}

@Composable
private fun MoreMenu(items: List<MiniAppMenuItem>, tint: Color? = null) {
    var open by remember { mutableStateOf(false) }
    Box {
        if (tint != null) {
            FloatingIconBtn(MikaIcons.More, stringResource(R.string.more), tint) { open = true }
        } else {
            BarIconButton(MikaIcons.More, stringResource(R.string.more), { open = true })
        }
        DropdownMenu(open, { open = false }) {
            items.forEach { item ->
                val itemTint = if (item.destructive) MikaTheme.colors.bad else MikaTheme.colors.ink
                DropdownMenuItem(
                    text = { Text(item.label, style = MikaType.Body, color = itemTint) },
                    onClick = { open = false; item.onClick() },
                    leadingIcon = { Icon(item.icon, null, Modifier.size(MikaSize.Icon), tint = itemTint) },
                    modifier = Modifier.testTag(item.tag),
                )
            }
        }
    }
}

/**
 * 管理页（数据来源、版本、变化记录）共用的底部面板：顶上一行标题，下面的内容在面板里上下滑，标题不动。
 * [tag] 是面板内容的测试标签。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MiniAppSheet(title: String, tag: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = MikaTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        shape = MikaShapes.SheetTop,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp).testTag(tag)) {
            Text(title, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MikaType.Title, color = c.ink)
            Spacer(Modifier.height(4.dp))
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()), content = content)
        }
    }
}
