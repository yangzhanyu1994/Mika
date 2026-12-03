package com.wangzan101.mika.proactive

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.R
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.RowChevron
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch

/** Three independent local summaries. Times are editable. Nothing is sent off the device. */
@Composable
fun NoticeBriefSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<BriefResult?>(null) }
    var loading by remember { mutableStateOf(false) }

    GroupLabel(stringResource(R.string.brief_title))
    Text(
        stringResource(R.string.brief_note),
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
    GroupCard {
        ListRow(
            null,
            stringResource(if (loading) R.string.notice_home_brief_loading else R.string.brief_preview_now),
            stringResource(R.string.brief_preview_now_sub),
            first = true,
            onClick = {
                if (!loading) {
                    loading = true
                    scope.launch {
                        try {
                            preview = NoticeBriefRuntime.previewToday(context)
                        } finally {
                            loading = false
                        }
                    }
                }
            },
        ) { RowChevron() }
        BriefSlot.entries.forEach { slot ->
            BriefRow(slot, false) { spec -> NoticeBriefRuntime.save(context, slot, spec) }
        }
    }
    preview?.let { result ->
        NoticeBriefDialog(
            brief = result,
            onDismiss = { preview = null },
        )
    }
}

/** 展示结构化「今日简报」弹窗：按 00:00 至当前时间段分组，同段按优先级排布，广告推广沉底默认折叠。 */
@Composable
fun NoticeBriefDialog(
    brief: BriefResult,
    onDismiss: () -> Unit,
    onAskMika: (() -> Unit)? = null,
) {
    val c = MikaTheme.colors
    val tl = brief.timeline
    MikaDialog(
        onDismissRequest = onDismiss,
        title = { Text(brief.title) },
        text = {
            if (tl == null || tl.sections.isEmpty()) {
                Text(brief.body, style = MikaType.Body, color = c.ink)
            } else {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(
                            R.string.brief_timeline_overview,
                            tl.rangeText, tl.totalCount, tl.urgentCount, tl.messageCount, tl.adCount,
                        ),
                        style = MikaType.Caption,
                        color = c.ink3,
                    )
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        tl.sections.forEach { sec ->
                            BriefSectionCard(sec)
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (onAskMika != null) {
                TextButton(onAskMika) { Text(stringResource(R.string.notice_home_brief_ask_mika)) }
            } else {
                TextButton(onDismiss) { Text(stringResource(R.string.done)) }
            }
        },
        dismissButton = if (onAskMika != null) {
            { TextButton(onDismiss) { Text(stringResource(R.string.done)) } }
        } else null,
    )
}

@Composable
private fun BriefSectionCard(section: BriefTimelineSection) {
    val c = MikaTheme.colors
    val mainEntries = remember(section) { section.entries.filter { it.priority != BriefPriority.Ad } }
    val adEntries = remember(section) { section.entries.filter { it.priority == BriefPriority.Ad } }
    var adsExpanded by remember(section.rangeText) { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(c.fill)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("${section.label} ${section.rangeText}", style = MikaType.BodyStrong, color = c.ink)
            Text(
                stringResource(R.string.brief_section_count, section.entries.size),
                style = MikaType.Caption,
                color = c.ink3,
            )
        }
        mainEntries.forEach { entry ->
            BriefEntryRow(entry)
        }
        if (adEntries.isNotEmpty()) {
            Text(
                stringResource(
                    if (adsExpanded) R.string.brief_ads_collapse else R.string.brief_ads_expand,
                    adEntries.size,
                ),
                style = MikaType.Caption,
                color = c.ink3,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { adsExpanded = !adsExpanded }
                    .padding(vertical = 4.dp),
            )
            if (adsExpanded) {
                adEntries.forEach { entry -> BriefEntryRow(entry) }
            }
        }
    }
}

@Composable
private fun BriefEntryRow(entry: BriefTimelineEntry) {
    val c = MikaTheme.colors
    val (badgeLabelRes, fg, bg) = when (entry.priority) {
        BriefPriority.Urgent -> Triple(R.string.brief_priority_urgent, c.bad, c.badSoft)
        BriefPriority.Message -> Triple(R.string.brief_priority_message, c.accent, c.accentSoft)
        BriefPriority.Normal -> Triple(R.string.brief_priority_normal, c.ink2, c.surface)
        BriefPriority.Ad -> Triple(R.string.brief_priority_ad, c.ink3, c.surface)
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(bg)
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            ) {
                Text(stringResource(badgeLabelRes), style = MikaType.Caption, color = fg)
            }
            Spacer(Modifier.width(6.dp))
            Text(entry.timeText, style = MikaType.Caption, color = c.ink3)
            Spacer(Modifier.width(6.dp))
            Text(
                entry.appLabel,
                style = MikaType.Caption,
                color = c.ink2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            entry.summary,
            style = MikaType.Body,
            color = if (entry.priority == BriefPriority.Ad) c.ink3 else c.ink,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun BriefRow(slot: BriefSlot, first: Boolean, onSave: (BriefSpec) -> Unit) {
    val context = LocalContext.current
    var spec by remember(slot) { mutableStateOf(NoticeBriefRuntime.spec(context, slot)) }
    var editing by remember { mutableStateOf(false) }
    val title = stringResource(when (slot) {
        BriefSlot.Morning -> R.string.brief_morning
        BriefSlot.Afternoon -> R.string.brief_afternoon
        BriefSlot.AllDay -> R.string.brief_all_day
    })
    val range = if (NoticeBrief.crossesMidnight(spec)) stringResource(R.string.brief_cross_day) else stringResource(R.string.brief_same_day)
    ListRow(null, title, "$range ${clock(spec.fromMinute)}–${clock(spec.toMinute)} · ${clock(spec.remindMinute)}", first = first, onClick = { editing = true }) {
        MikaSwitch(spec.enabled, {
            spec = spec.copy(enabled = it)
            onSave(spec)
        })
    }
    if (editing) {
        var remind by remember { mutableStateOf(clock(spec.remindMinute)) }
        var from by remember { mutableStateOf(clock(spec.fromMinute)) }
        var to by remember { mutableStateOf(clock(spec.toMinute)) }
        MikaDialog(
            onDismissRequest = { editing = false },
            title = { Text(title) },
            text = {
                Column {
                    Text(stringResource(R.string.brief_edit_help))
                    OutlinedTextField(remind, { remind = it }, label = { Text(stringResource(R.string.brief_remind)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(from, { from = it }, label = { Text(stringResource(R.string.brief_from)) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    OutlinedTextField(to, { to = it }, label = { Text(stringResource(R.string.brief_to)) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                }
            },
            confirmButton = {
                TextButton({
                    val next = spec.copy(
                        remindMinute = parseClock(remind) ?: spec.remindMinute,
                        fromMinute = parseClock(from) ?: spec.fromMinute,
                        toMinute = parseClock(to) ?: spec.toMinute,
                    )
                    spec = next
                    onSave(next)
                    editing = false
                }) { Text(stringResource(R.string.done)) }
            },
            dismissButton = { TextButton({ editing = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private fun clock(minute: Int): String = "%02d:%02d".format(minute / 60, minute % 60)

private fun parseClock(text: String): Int? {
    val parts = text.trim().split(":", "：")
    if (parts.size != 2) return null
    val hour = parts[0].toIntOrNull() ?: return null
    val minute = parts[1].toIntOrNull() ?: return null
    if (hour !in 0..23 || minute !in 0..59) return null
    return hour * 60 + minute
}
