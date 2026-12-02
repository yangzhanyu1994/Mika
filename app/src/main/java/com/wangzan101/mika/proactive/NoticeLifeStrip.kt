package com.wangzan101.mika.proactive

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.core.memory.MemoryKind
import com.wangzan101.mika.core.memory.MemorySource
import com.wangzan101.mika.core.proactive.PendingReplyItem
import com.wangzan101.mika.core.proactive.PickupItem
import com.wangzan101.mika.core.proactive.ScheduleHintItem
import com.wangzan101.mika.core.proactive.SpendSummary
import com.wangzan101.mika.task.TaskService
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaCard
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * 对话首页「活的通知生活条」：
 * 聚合未读重要提醒、即时今日简报、一键总结今日通知，以及随事件自动更新的取件码 / 待回复 / 今日支出 / 临近截点状态卡。
 * 当主动能力、定时汇总均未开启且无活跃卡片时零占位；[compact] 为 true 时默认收起卡片为顶栏一行胶囊。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NoticeLifeStrip(
    onSendPrompt: (String) -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = context.applicationContext as? MikaApp ?: return
    val runtime = app.proactive
    val hints by runtime.hints.collectAsState()
    val life by runtime.lifeState.collectAsState()
    val enabled by runtime.enabled.collectAsState()
    val canSummarize = enabled && runtime.canReadNoticesNow()
    val briefOn = remember(enabled, life) { NoticeBriefRuntime.anyEnabled(context) }

    if (!enabled && !briefOn && hints.unseen <= 0 && life.isEmpty) return

    val c = MikaTheme.colors
    val scope = rememberCoroutineScope()
    var replyTarget by remember { mutableStateOf<PendingReplyItem?>(null) }
    var spendOpen by remember { mutableStateOf(false) }
    var briefResult by remember { mutableStateOf<BriefResult?>(null) }
    var briefLoading by remember { mutableStateOf(false) }
    var cardsExpanded by rememberSaveable(compact) { mutableStateOf(!compact) }
    val lifeCount = life.pickups.size + life.pendingReplies.size + (if (life.todaySpend.count > 0) 1 else 0) + life.scheduleHints.size

    Column(
        modifier = modifier.fillMaxWidth().testTag("notice-life-strip"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (hints.unseen > 0) {
                StripActionChip(
                    label = stringResource(R.string.notice_home_pending_hints, hints.unseen),
                    highlighted = true,
                    onClick = {
                        scope.launch {
                            val id = NoticeHintList.openTalk(context) ?: return@launch
                            runCatching { context.startActivity(TaskService.openAppIntent(context, id)) }
                        }
                    },
                )
            }
            if (enabled || briefOn) {
                StripActionChip(
                    label = stringResource(if (briefLoading) R.string.notice_home_brief_loading else R.string.notice_home_brief_now),
                    highlighted = false,
                    onClick = {
                        if (!briefLoading) {
                            briefLoading = true
                            scope.launch {
                                try {
                                    briefResult = NoticeBriefRuntime.previewToday(context)
                                } finally {
                                    briefLoading = false
                                }
                            }
                        }
                    },
                )
            }
            if (canSummarize) {
                val promptText = stringResource(R.string.notice_home_summarize_prompt)
                StripActionChip(
                    label = stringResource(R.string.notice_home_summarize_today),
                    highlighted = false,
                    onClick = { onSendPrompt(promptText) },
                )
            }
            if (compact && lifeCount > 0) {
                StripActionChip(
                    label = if (cardsExpanded) {
                        stringResource(R.string.notice_home_life_cards_collapse)
                    } else {
                        stringResource(R.string.notice_home_life_cards_toggle, lifeCount)
                    },
                    highlighted = true,
                    onClick = { cardsExpanded = !cardsExpanded },
                )
            }
        }

        if (cardsExpanded && !life.isEmpty) {

        life.pickups.take(2).forEach { pickup ->
            PickupLifeCard(
                item = pickup,
                onCopy = {
                    val cb = context.getSystemService(ClipboardManager::class.java)
                    cb?.setPrimaryClip(ClipData.newPlainText("pickup", pickup.code))
                    Toast.makeText(context, context.getString(R.string.notice_life_copied, pickup.code), Toast.LENGTH_SHORT).show()
                },
                onDone = { runtime.dismissPickup(pickup.key) },
            )
        }

        life.pendingReplies.take(2).forEach { reply ->
            ReplyLifeCard(
                item = reply,
                onReply = {
                    if (reply.canQuickReply && NoticeRemoteReply.canReply(reply.key)) {
                        replyTarget = reply
                    } else {
                        onSendPrompt(context.getString(R.string.notice_life_reply_draft_prompt, reply.appLabel, reply.sender, reply.preview))
                        runtime.dismissReply(reply.key)
                    }
                },
                onDismiss = { runtime.dismissReply(reply.key) },
            )
        }

        if (life.todaySpend.count > 0) {
            SpendLifeCard(
                summary = life.todaySpend,
                onOpen = { spendOpen = true },
            )
        }

        life.scheduleHints.take(2).forEach { hint ->
            ScheduleLifeCard(
                item = hint,
                onRemind = {
                    onSendPrompt(context.getString(R.string.notice_life_schedule_prompt, hint.timeHint, hint.summary))
                    runtime.dismissSchedule(hint.key)
                },
                onRemember = {
                    scope.launch {
                        val saved = withContext(Dispatchers.IO) {
                            app.memory.store().add(
                                kind = MemoryKind.fact,
                                content = "${hint.timeHint} · ${hint.summary}",
                                keywords = listOf(hint.timeHint, hint.title).filter { it.isNotBlank() },
                                source = MemorySource(type = "manual", atMs = System.currentTimeMillis()),
                            ).isSuccess
                        }
                        val msg = if (saved) R.string.notice_life_remembered else R.string.notice_life_remember_failed
                        Toast.makeText(context, context.getString(msg), Toast.LENGTH_SHORT).show()
                        if (saved) runtime.dismissSchedule(hint.key)
                    }
                },
                    onDismiss = { runtime.dismissSchedule(hint.key) },
                )
            }
        }
    }

    briefResult?.let { brief ->
        val askPrompt = stringResource(R.string.notice_home_summarize_prompt)
        MikaDialog(
            onDismissRequest = { briefResult = null },
            title = { Text(brief.title) },
            text = { Text(brief.body, style = MikaType.Body, color = c.ink) },
            confirmButton = {
                TextButton({
                    briefResult = null
                    onSendPrompt(askPrompt)
                }) { Text(stringResource(R.string.notice_home_brief_ask_mika)) }
            },
            dismissButton = {
                TextButton({ briefResult = null }) { Text(stringResource(R.string.done)) }
            },
        )
    }

    replyTarget?.let { target ->
        var draft by remember(target.key) { mutableStateOf("") }
        MikaDialog(
            onDismissRequest = { replyTarget = null },
            title = { Text(stringResource(R.string.notice_life_quick_reply_title, target.sender)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(target.preview, style = MikaType.Caption, color = c.ink2, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        label = { Text(stringResource(R.string.notice_life_quick_reply_hint)) },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 4,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = draft.isNotBlank(),
                    onClick = {
                        val res = runtime.sendQuickReply(target.key, draft)
                        val msg = when (res) {
                            NoticeRemoteReply.ReplyResult.Sent -> R.string.notice_life_reply_sent
                            NoticeRemoteReply.ReplyResult.Expired -> R.string.notice_life_reply_expired
                            else -> R.string.notice_life_reply_failed
                        }
                        Toast.makeText(context, context.getString(msg), Toast.LENGTH_SHORT).show()
                        replyTarget = null
                    },
                ) { Text(stringResource(R.string.notice_life_send_now)) }
            },
            dismissButton = {
                TextButton({ replyTarget = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (spendOpen) {
        val totalStr = String.format(Locale.US, "%.2f", life.todaySpend.totalYuan)
        MikaDialog(
            onDismissRequest = { spendOpen = false },
            title = { Text(stringResource(R.string.notice_life_spend_dialog_title, totalStr, life.todaySpend.count)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    life.todaySpend.recent.forEach { e ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${e.appLabel} · ${e.merchant}", style = MikaType.Caption, color = c.ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.width(8.dp))
                            Text(String.format(Locale.US, "¥%.2f", e.amountYuan), style = MikaType.Caption, color = c.ink2)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton({
                    spendOpen = false
                    onSendPrompt(context.getString(R.string.notice_life_spend_review_prompt, totalStr, life.todaySpend.count))
                }) { Text(stringResource(R.string.notice_life_spend_review)) }
            },
            dismissButton = {
                Row {
                    TextButton({
                        runtime.clearSpend()
                        spendOpen = false
                    }) { Text(stringResource(R.string.notice_life_clear)) }
                    TextButton({ spendOpen = false }) { Text(stringResource(R.string.cancel)) }
                }
            },
        )
    }
}

@Composable
private fun StripActionChip(label: String, highlighted: Boolean, onClick: () -> Unit) {
    val c = MikaTheme.colors
    val bg = if (highlighted) c.accent.copy(alpha = 0.14f) else c.surface
    val border = if (highlighted) c.accent.copy(alpha = 0.45f) else c.hair
    val fg = if (highlighted) c.accent else c.ink
    Row(
        Modifier
            .clip(MikaShapes.Pill)
            .background(bg)
            .border(1.dp, border, MikaShapes.Pill)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(if (highlighted) MikaIcons.Bell else MikaIcons.Spark, null, Modifier.size(14.dp), tint = fg)
        Text(label, style = MikaType.Caption, color = fg)
    }
}

@Composable
private fun PickupLifeCard(item: PickupItem, onCopy: () -> Unit, onDone: () -> Unit) {
    val c = MikaTheme.colors
    MikaCard {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.notice_life_pickup_title, item.station, item.code), style = MikaType.BodyStrong, color = c.ink)
                Text(item.summary, style = MikaType.Caption, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            MikaButton(stringResource(R.string.notice_life_copy), onCopy, size = ButtonSize.Small, kind = ButtonKind.Tonal)
            TextButton(onDone) { Text(stringResource(R.string.notice_life_picked_up)) }
        }
    }
}

@Composable
private fun ReplyLifeCard(item: PendingReplyItem, onReply: () -> Unit, onDismiss: () -> Unit) {
    val c = MikaTheme.colors
    MikaCard {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val badge = item.graphTag?.let { " · $it" }.orEmpty()
                Text("${item.appLabel} · ${item.sender}$badge", style = MikaType.BodyStrong, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(item.preview, style = MikaType.Caption, color = c.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            MikaButton(
                stringResource(if (item.canQuickReply) R.string.notice_life_quick_reply else R.string.notice_life_draft_reply),
                onReply,
                size = ButtonSize.Small,
                kind = ButtonKind.Tonal,
            )
            TextButton(onDismiss) { Text(stringResource(R.string.notice_life_ignore)) }
        }
    }
}

@Composable
private fun SpendLifeCard(summary: SpendSummary, onOpen: () -> Unit) {
    val c = MikaTheme.colors
    val totalStr = String.format(Locale.US, "%.2f", summary.totalYuan)
    MikaCard {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(MikaIcons.Chart, null, Modifier.size(18.dp), tint = c.accent)
            Text(stringResource(R.string.notice_life_spend_title, totalStr, summary.count), style = MikaType.BodyStrong, color = c.ink, modifier = Modifier.weight(1f))
            Icon(MikaIcons.Chevron, null, Modifier.size(16.dp), tint = c.ink3)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleLifeCard(item: ScheduleHintItem, onRemind: () -> Unit, onRemember: () -> Unit, onDismiss: () -> Unit) {
    val c = MikaTheme.colors
    MikaCard {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(MikaIcons.Alarm, null, Modifier.size(16.dp), tint = c.accent)
                Text("${item.timeHint} · ${item.title}", style = MikaType.BodyStrong, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(item.summary, style = MikaType.Caption, color = c.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                MikaButton(stringResource(R.string.notice_life_set_reminder), onRemind, size = ButtonSize.Small, kind = ButtonKind.Tonal)
                MikaButton(stringResource(R.string.notice_life_remember), onRemember, size = ButtonSize.Small, kind = ButtonKind.Tonal)
                TextButton(onDismiss) { Text(stringResource(R.string.notice_life_ignore)) }
            }
        }
    }
}
