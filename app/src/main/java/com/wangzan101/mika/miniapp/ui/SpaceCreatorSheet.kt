package com.wangzan101.mika.miniapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.R
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType

/**
 * 重新设计的「创建空间应用」工作台：
 * 输入需求或点选场景灵感 → 选择 7 套网页视觉风格（含苹果官网风）或自由定制 → 选择页面形态 →
 * 直接生成沉浸式网页空间，或带入对话草稿继续细聊。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpaceCreatorSheet(
    onDismiss: () -> Unit,
    onGenerate: (prompt: String) -> Unit,
    onOpenDraft: (prompt: String) -> Unit,
) {
    val c = MikaTheme.colors
    var idea by rememberSaveable { mutableStateOf("") }
    var styleId by rememberSaveable { mutableStateOf(SpaceStyles.apple.id) }
    var customStyle by rememberSaveable { mutableStateOf("") }
    var kindName by rememberSaveable { mutableStateOf(SpaceKind.Auto.name) }
    val kind = SpaceKind.entries.firstOrNull { it.name == kindName } ?: SpaceKind.Auto
    val defaultDraftPrefix = stringResource(R.string.miniapp_new_draft)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        shape = MikaShapes.SheetTop,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 18.dp)
                .padding(bottom = 14.dp)
                .testTag("space-creator-sheet"),
        ) {
            // 标题区
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.space_creator_title), style = MikaType.Title, color = c.ink)
                    Text(
                        stringResource(R.string.space_creator_subtitle),
                        style = MikaType.Caption,
                        color = c.ink3,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))

            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // 1. 需求输入 + 快捷场景灵感
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.space_creator_idea_label), style = MikaType.Label, color = c.ink2)
                    OutlinedTextField(
                        value = idea,
                        onValueChange = { idea = it },
                        modifier = Modifier.fillMaxWidth().testTag("space-creator-idea"),
                        minLines = 2,
                        maxLines = 4,
                        placeholder = { Text(stringResource(R.string.space_creator_idea_hint), style = MikaType.Body, color = c.ink3) },
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = c.accent,
                            unfocusedBorderColor = c.hair,
                            focusedContainerColor = c.bg,
                            unfocusedContainerColor = c.bg,
                            focusedTextColor = c.ink,
                            unfocusedTextColor = c.ink,
                        ),
                    )
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SpaceStyles.templates.forEach { tpl ->
                            val seed = stringResource(tpl.seedRes)
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(c.accentSoft)
                                    .clickable(role = Role.Button) {
                                        idea = seed
                                        styleId = tpl.defaultStyle
                                        kindName = tpl.defaultKind.name
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text(stringResource(tpl.labelRes), style = MikaType.Caption, color = c.accent, maxLines = 1)
                            }
                        }
                    }
                }

                // 2. 网页视觉风格（2 列 × 4 行，可视化预览缩略图）
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.space_creator_style_label), style = MikaType.Label, color = c.ink2)
                    StyleGrid(
                        choices = SpaceStyles.creatorChoices,
                        selectedId = styleId,
                        onSelect = { styleId = it },
                    )
                    if (styleId == SpaceStyles.custom.id) {
                        OutlinedTextField(
                            value = customStyle,
                            onValueChange = { customStyle = it },
                            modifier = Modifier.fillMaxWidth().testTag("space-creator-custom-style"),
                            singleLine = true,
                            placeholder = {
                                Text(stringResource(R.string.space_creator_custom_hint), style = MikaType.Body, color = c.ink3)
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = c.accent,
                                unfocusedBorderColor = c.hair,
                                focusedContainerColor = c.bg,
                                unfocusedContainerColor = c.bg,
                                focusedTextColor = c.ink,
                                unfocusedTextColor = c.ink,
                            ),
                        )
                    }
                }

                // 3. 页面形态
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.space_creator_kind_label), style = MikaType.Label, color = c.ink2)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SpaceKind.entries.forEach { option ->
                            val selected = option == kind
                            Box(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) c.accentSoft else c.bg)
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) c.accent else c.hair,
                                        shape = RoundedCornerShape(12.dp),
                                    )
                                    .clickable(role = Role.RadioButton) { kindName = option.name }
                                    .padding(vertical = 10.dp, horizontal = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    stringResource(option.labelRes),
                                    style = MikaType.Caption.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
                                    color = if (selected) c.accent else c.ink2,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // 底部动作条
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MikaButton(
                    text = stringResource(R.string.space_creator_draft_btn),
                    onClick = {
                        val prompt = if (idea.isBlank()) defaultDraftPrefix
                        else SpaceStyles.buildCreationPrompt(idea, styleId, kind, customStyle)
                        onOpenDraft(prompt)
                    },
                    modifier = Modifier.weight(1f).testTag("space-creator-draft"),
                    kind = ButtonKind.Secondary,
                    size = ButtonSize.Large,
                )
                MikaButton(
                    text = stringResource(R.string.space_creator_generate_btn),
                    onClick = {
                        val prompt = SpaceStyles.buildCreationPrompt(idea, styleId, kind, customStyle)
                        onGenerate(prompt)
                    },
                    modifier = Modifier.weight(1.4f).testTag("space-creator-generate"),
                    enabled = idea.isNotBlank(),
                    size = ButtonSize.Large,
                )
            }
        }
    }
}

/**
 * 运行态「切换网页风格」面板：在空间应用内随时切换 7 套离线风格预设或恢复跟随 Mika 外观，实时生效。
 */
@Composable
internal fun SpaceStyleSheet(
    currentStyle: String,
    immersive: Boolean,
    onSelectStyle: (String) -> Unit,
    onToggleImmersive: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = MikaTheme.colors
    MiniAppSheet(stringResource(R.string.space_style_sheet_title), "space-style-sheet", onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 沉浸全屏网页开关行
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.bg)
                    .border(1.dp, c.hair, RoundedCornerShape(14.dp))
                    .clickable(role = Role.Switch) { onToggleImmersive(!immersive) }
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag("space-toggle-immersive"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(MikaIcons.Screens, null, Modifier.size(20.dp), tint = c.accent)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.space_immersive_title), style = MikaType.Body, color = c.ink)
                    Text(stringResource(R.string.space_immersive_sub), style = MikaType.Caption, color = c.ink3)
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (immersive) c.accent else c.hair)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        stringResource(if (immersive) R.string.drawer_enabled else R.string.drawer_not_enabled),
                        style = MikaType.Caption,
                        color = if (immersive) Color.White else c.ink2,
                    )
                }
            }

            StyleGrid(
                choices = SpaceStyles.runtimeChoices,
                selectedId = currentStyle,
                onSelect = onSelectStyle,
            )
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun StyleGrid(
    choices: List<SpaceStyleSpec>,
    selectedId: String,
    onSelect: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        choices.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { spec ->
                    StylePreviewCard(
                        spec = spec,
                        selected = spec.id == selectedId,
                        modifier = Modifier.weight(1f),
                        onClick = { onSelect(spec.id) },
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/**
 * 迷你网页视觉缩略卡片：直接用真实配色、背景渐变、卡片材质与圆角画出风格预览，一眼区分不同网页气质。
 */
@Composable
private fun StylePreviewCard(
    spec: SpaceStyleSpec,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = MikaTheme.colors
    val cardShape = RoundedCornerShape(14.dp)
    val previewShape = RoundedCornerShape(10.dp)
    val previewBrush = when (spec.id) {
        "glass" -> Brush.linearGradient(listOf(Color(0xFFDCEBFF), Color(0xFFEDE6FF), Color(0xFFD9F7EC)))
        "bento" -> Brush.linearGradient(listOf(Color(0xFF0E1729), Color(0xFF0B0D12)))
        "cyber" -> Brush.linearGradient(listOf(Color(0xFF050811), Color(0xFF140A24)))
        "apple" -> Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFF2F2F7)))
        "custom" -> Brush.linearGradient(listOf(Color(0xFFF3E8FF), Color(0xFFFCE7F3), Color(0xFFE0F2FE)))
        else -> Brush.linearGradient(listOf(spec.canvas, spec.canvas))
    }

    Column(
        modifier
            .clip(cardShape)
            .background(if (selected) c.accentSoft else c.bg)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) c.accent else c.hair,
                shape = cardShape,
            )
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(8.dp)
            .testTag("space-style-${spec.id}"),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        // 迷你网页画布预览
        Box(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(previewShape)
                .background(previewBrush)
                .border(0.75.dp, spec.border, previewShape)
                .padding(8.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                // 模拟 Hero 标题线 + 点缀胶囊
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.width(34.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(spec.ink.copy(alpha = 0.85f)))
                    Box(Modifier.width(16.dp).height(6.dp).clip(CircleShape).background(spec.accent))
                }
                // 模拟双列网页内容卡
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    MiniBlock(spec, Modifier.weight(1.2f).height(30.dp), highlight = true)
                    MiniBlock(spec, Modifier.weight(1f).height(30.dp), highlight = false)
                }
            }
            if (selected) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(c.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(MikaIcons.Check, null, Modifier.size(12.dp), tint = Color.White)
                }
            }
        }

        // 名称与气质短语
        Column(Modifier.padding(horizontal = 2.dp)) {
            Text(
                stringResource(spec.nameRes),
                style = MikaType.Body.copy(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold),
                color = if (selected) c.accent else c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                stringResource(spec.taglineRes),
                style = MikaType.Caption.copy(fontSize = 11.sp),
                color = c.ink3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MiniBlock(spec: SpaceStyleSpec, modifier: Modifier, highlight: Boolean) {
    val blockShape = RoundedCornerShape(spec.cornerDp.coerceAtMost(8).dp)
    Box(modifier) {
        if (spec.hardShadow) {
            Box(
                Modifier
                    .matchParentSize()
                    .offset(x = 2.dp, y = 2.dp)
                    .clip(blockShape)
                    .background(spec.border),
            )
        }
        Box(
            Modifier
                .matchParentSize()
                .clip(blockShape)
                .background(if (highlight && spec.id == "brutal") spec.accentSecondary else spec.card)
                .border(if (spec.hardShadow) 1.5.dp else 0.75.dp, spec.border, blockShape)
                .padding(5.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(
                    Modifier
                        .width(if (highlight) 22.dp else 16.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(if (highlight) spec.accent else spec.ink.copy(alpha = 0.4f)),
                )
                Box(
                    Modifier
                        .fillMaxWidth(0.75f)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(spec.ink.copy(alpha = 0.22f)),
                )
            }
        }
    }
}
