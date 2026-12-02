package com.wangzan101.mika.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.R
import com.wangzan101.mika.core.memory.MemoryItem
import com.wangzan101.mika.core.memory.NoteKind
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.ui.components.keepsKeyboard
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType

/**
 * 结果卡片下的轻量「记忆与技能」可解释闭环：
 * - 极轻量折叠标签行汇总本轮引用的记忆数与新提取/变更数；
 * - 若有待确认记忆/变更或技能提示，默认展开兼容直接操作；纯引用记忆默认折叠，点击展开即可当场修改或忘掉。
 */
internal fun LazyListScope.learningNotes(index: Int, ex: Exchange, vm: ChatViewModel) {
    val runId = ex.runId ?: return
    if (ex.memoryNotes.isEmpty() && ex.skillNotes.isEmpty() && ex.usedMemory.isEmpty()) return
    item("m$index") {
        val allMemoryItems by vm.memoryItems.collectAsState()
        val byId = remember(allMemoryItems) { allMemoryItems.associateBy { it.id } }
        val referenced = remember(byId, ex.usedMemory) { ex.usedMemory.mapNotNull { byId[it] } }
        if (ex.memoryNotes.isEmpty() && ex.skillNotes.isEmpty() && referenced.isEmpty()) return@item

        val hasNotesOrSkills = ex.memoryNotes.isNotEmpty() || ex.skillNotes.isNotEmpty()
        var expanded by rememberSaveable(runId, hasNotesOrSkills) { mutableStateOf(hasNotesOrSkills) }
        var editingItem by remember { mutableStateOf<MemoryItem?>(null) }

        val c = MikaTheme.colors
        val pendingCount = ex.memoryNotes.count { it.pendingId != null }
        val changedCount = ex.memoryNotes.size - pendingCount
        val summaryParts = buildList {
            if (referenced.isNotEmpty()) add(stringResource(R.string.memory_inline_used_n, referenced.size))
            if (pendingCount > 0) add(stringResource(R.string.memory_inline_pending_n, pendingCount))
            if (changedCount > 0) add(stringResource(R.string.memory_inline_new_n, changedCount))
            if (ex.skillNotes.isNotEmpty()) add(stringResource(R.string.memory_inline_skills_n, ex.skillNotes.size))
        }

        Column(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 8.dp).testTag("learning-notes")) {
            Row(
                Modifier
                    .clip(MikaShapes.Pill)
                    .background(if (pendingCount > 0) c.accentSoft else c.fill)
                    .border(0.5.dp, if (pendingCount > 0) c.accent.copy(alpha = 0.25f) else c.hair, MikaShapes.Pill)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .testTag("memory-explain-chip"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    MikaIcons.Heart,
                    null,
                    Modifier.size(12.dp),
                    tint = if (pendingCount > 0) c.accent else c.ink3,
                )
                Text(
                    summaryParts.joinToString(" · "),
                    style = MikaType.Hint,
                    color = if (pendingCount > 0) c.accent else c.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    MikaIcons.Chevron,
                    null,
                    Modifier.size(12.dp).rotate(if (expanded) 90f else 0f),
                    tint = c.ink3,
                )
            }

            if (expanded) {
                Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ex.memoryNotes.forEach { n ->
                        val item = byId[n.memoryId]
                        NoteLine(vm.noteText(n)) {
                            if (n.pendingId != null) {
                                Link(stringResource(R.string.ok_yes)) { vm.approveNote(runId, n) }
                                Link(stringResource(R.string.no_thanks)) { vm.rejectNote(runId, n) }
                            } else {
                                if (item != null && n.kind != NoteKind.forgot) {
                                    Link(stringResource(R.string.edit_it)) { editingItem = item }
                                }
                                if (n.undoToken != null) {
                                    Link(stringResource(R.string.undo)) { vm.undoNote(runId, n) }
                                } else if (item != null && n.kind != NoteKind.forgot) {
                                    Link(stringResource(R.string.memory_inline_forget)) { vm.forgetMemory(runId, item.id) }
                                }
                            }
                        }
                    }
                    if (referenced.isNotEmpty()) {
                        Text(
                            stringResource(R.string.memory_inline_used_header),
                            style = MikaType.Hint,
                            color = c.ink3,
                            modifier = Modifier.padding(top = if (ex.memoryNotes.isNotEmpty()) 4.dp else 0.dp),
                        )
                        referenced.forEach { item ->
                            NoteLine(item.content) {
                                Link(stringResource(R.string.edit_it)) { editingItem = item }
                                Link(stringResource(R.string.memory_inline_forget)) { vm.forgetMemory(runId, item.id) }
                            }
                        }
                    }
                    ex.skillNotes.forEach { n ->
                        NoteLine(n.text) {
                            if (n.draftId != null) Link(stringResource(R.string.take_a_look)) { vm.viewSkill(n) }
                            if (n.suspended != null) {
                                Link(stringResource(R.string.restore)) { vm.restoreSkill(runId, n) }
                                Link(stringResource(R.string.confirm_delete)) { vm.deleteSkill(runId, n) }
                            }
                        }
                    }
                }
            }
        }

        editingItem?.let { target ->
            InlineMemoryEditDialog(
                initial = target.content,
                onDismiss = { editingItem = null },
                onSave = { updated ->
                    vm.editMemory(target.id, updated)
                    editingItem = null
                },
            )
        }
    }
}

@Composable
private fun NoteLine(text: String, buttons: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = MikaType.Hint, color = MikaTheme.colors.ink2)
        buttons()
    }
}

@Composable
private fun InlineMemoryEditDialog(
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var draft by remember(initial) { mutableStateOf(initial) }
    val trimmed = draft.trim()
    MikaDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.memory_inline_edit_title)) },
        text = {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.fillMaxWidth().keepsKeyboard().testTag("inline-memory-edit-field"),
                label = { Text(stringResource(R.string.memory_content)) },
            )
        },
        confirmButton = {
            TextButton(
                onClick = { if (trimmed.isNotEmpty()) onSave(trimmed) },
                enabled = trimmed.isNotEmpty(),
            ) { Text(stringResource(R.string.memory_inline_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

