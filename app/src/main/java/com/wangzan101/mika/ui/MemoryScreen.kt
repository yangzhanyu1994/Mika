package com.wangzan101.mika.ui

import com.wangzan101.mika.R
import com.wangzan101.mika.i18n.tr
import com.wangzan101.mika.i18n.trPlural
import com.wangzan101.mika.i18n.uiLocale
import androidx.compose.ui.res.stringResource
import com.wangzan101.mika.ui.components.keepsKeyboard
import com.wangzan101.mika.ui.components.KeyboardDismissArea
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.ui.components.MikaNoticeDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import com.wangzan101.mika.core.knowledge.GuideCatalog
import com.wangzan101.mika.core.memory.EntityType
import com.wangzan101.mika.core.memory.MemoryKind
import com.wangzan101.mika.core.memory.MemoryRelation
import com.wangzan101.mika.core.memory.PersonalKnowledgeGraph
import com.wangzan101.mika.core.memory.TaskMemory
import com.wangzan101.mika.memory.MemoryRuntime
import com.wangzan101.mika.ui.components.ActionSheet
import com.wangzan101.mika.ui.components.BarIconButton
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.EmptyNote
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.RowActions
import com.wangzan101.mika.ui.components.RowChevron
import com.wangzan101.mika.ui.components.RowValue
import com.wangzan101.mika.ui.components.SearchField
import com.wangzan101.mika.ui.components.SegmentedControl
import com.wangzan101.mika.ui.components.SelectChip
import com.wangzan101.mika.ui.components.SheetAction
import com.wangzan101.mika.ui.components.SubPage
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date

private val SEGMENT_TAGS = Segment.entries.map { "segment-${it.name}" }

/** 记忆按类别分组的顺序和小标题。 */
private val KIND_GROUPS get() = listOf(MemoryKind.fact to tr(R.string.memory_about_you), MemoryKind.preference to tr(R.string.memory_preferences), MemoryKind.procedure to tr(R.string.memory_procedures))
private val KIND_NAMES get() = listOf(tr(R.string.memory_fact), tr(R.string.memory_preferences), tr(R.string.memory_procedures))

private enum class MemoryDataPage { Home, WebSites, Routes }

/** 记忆和个人技能的首次加载会读盘解密。 */
@Composable
internal fun rememberMemoryViewModel(runtime: MemoryRuntime): State<MemoryViewModel?> {
    val scope = rememberCoroutineScope()
    return produceState<MemoryViewModel?>(null, runtime) {
        value = withContext(Dispatchers.IO) {
            val bundled = GuideCatalog.loadBundled()
            MemoryViewModel(
                runtime.store(), runtime.settings(), runtime.skills(), scope, runtime.file().brokenNotice,
                wipe = { runtime.scope.launch(Dispatchers.IO) { runtime.wipeAll() } },
                onForgotten = { id -> runtime.scope.launch(Dispatchers.IO) { runtime.stripMemory(setOf(id)) } },
                runnableScripts = bundled.runnableScripts(),
                appDrafts = runtime.appKnowledge(),
                builtinSkillNames = bundled.items.map { it.name }.toSet(),
                taskMemory = runtime.taskMemory(),
                writeInBackground = { write ->
                    runtime.scope.launch(com.wangzan101.mika.memory.MemoryMaintenance.dispatcher) { write() }
                },
            )
        }
    }
}

/** 记忆与数据:保留原来的记忆 / 技能 / 待确认主页,网站登录和操作路线从这里各进一层。 */
@Composable
fun MemoryDataScreen(
    vm: MemoryViewModel,
    webSites: WebSitesState,
    routes: Int?,
    onClearRoutes: () -> Unit,
    onBack: () -> Unit,
) {
    var page by rememberSaveable { mutableStateOf(MemoryDataPage.Home) }
    val toHome = { page = MemoryDataPage.Home }
    if (page != MemoryDataPage.Home) BackHandler(onBack = toHome)
    when (page) {
        MemoryDataPage.Home -> MemoryScreen(
            vm, onBack,
            webSitesCount = webSites.sites.size, onOpenWebSites = { page = MemoryDataPage.WebSites },
            routes = routes, onOpenRoutes = { page = MemoryDataPage.Routes },
        )
        MemoryDataPage.WebSites -> WebSitesScreen(webSites, onBack = toHome)
        MemoryDataPage.Routes -> RoutesScreen(routes, onClear = onClearRoutes, onBack = toHome)
    }
}

/** 设置 →「记忆与数据」:看得见、改得了、删得掉。分三段:记忆、技能(内容在 [SkillsSection])、待确认。 */
@Composable
fun MemoryScreen(
    vm: MemoryViewModel,
    onBack: () -> Unit,
    webSitesCount: Int? = null,
    onOpenWebSites: () -> Unit = {},
    routes: Int? = null,
    onOpenRoutes: () -> Unit = {},
) {
    BackHandler(onBack = onBack)
    var market by rememberSaveable { mutableStateOf(false) }
    if (market) {
        SkillMarketScreen(onBack = { market = false }, onImport = vm::importSkill)
        return
    }
    val ui by vm.ui.collectAsState()
    var searching by rememberSaveable { mutableStateOf(false) }
    val searchable = ui.segment != Segment.Skills

    SubPage(
        stringResource(R.string.settings_memory_data), onBack,
        right = if (searchable) ({
            BarIconButton(MikaIcons.Search, stringResource(R.string.search), { searching = !searching; if (!searching) vm.search("") })
        }) else null,
    ) {
        ui.brokenNotice?.let {
            GroupCard { Text(stringResource(R.string.memory_unreadable), Modifier.padding(16.dp), style = MikaType.Caption, color = MikaTheme.colors.warn) }
        }

        if (ui.segment == Segment.Memories && ui.query.isBlank()) {
            Text(
                stringResource(R.string.memory_overview, ui.memoryCount, ui.entityCount, ui.candidateCount),
                style = MikaType.Caption,
                color = MikaTheme.colors.ink2,
            )
        }

        val pendingLabel = if (ui.pendingCount > 0) stringResource(R.string.memory_pending_n, ui.pendingCount) else stringResource(R.string.memory_pending)
        SegmentedControl(
            listOf(stringResource(R.string.memory_memory), stringResource(R.string.memory_skills), pendingLabel), Segment.entries.indexOf(ui.segment), { vm.select(Segment.entries[it]) },
            tags = SEGMENT_TAGS,
        )
        if (searchable && (searching || ui.query.isNotEmpty())) {
            SearchField(ui.query, vm::search, stringResource(R.string.search), Modifier.testTag("memory-search"))
        }

        when (ui.segment) {
            Segment.Memories -> MemoryEntries(vm, ui)
            Segment.Skills -> SkillsSection(vm, ui.skills, pending = false, onMarket = { market = true })
            Segment.Pending -> {
                if (ui.pendingCount == 0) {
                    GroupLabel("")
                    EmptyNote(stringResource(R.string.memory_nothing_pending))
                }
                if (ui.pending.isNotEmpty()) {
                    GroupLabel(stringResource(R.string.memory_pending_title))
                    GroupCard {
                        ui.pending.forEachIndexed { i, r ->
                            Column {
                                MemoryRow(r, first = i == 0, onClick = null)
                                RowActions {
                                    MikaButton(stringResource(R.string.ok_yes), { vm.approve(r.id) }, size = ButtonSize.Small)
                                    MikaButton(stringResource(R.string.no_thanks), { vm.reject(r.id) }, kind = ButtonKind.Tonal, size = ButtonSize.Small)
                                }
                            }
                        }
                    }
                }
                SkillsSection(vm, ui.skills, pending = true)
            }
        }

        GroupLabel(stringResource(R.string.memory_switches))
        GroupCard {
            SwitchRow(stringResource(R.string.memory_use), stringResource(R.string.memory_use_sub), ui.switches.useMemory, first = true) { on -> vm.setSwitches { it.copy(useMemory = on) } }
            SwitchRow(stringResource(R.string.memory_auto), stringResource(R.string.memory_auto_sub), ui.switches.autoRemember) { on -> vm.setSwitches { it.copy(autoRemember = on) } }
            SwitchRow(stringResource(R.string.memory_cloud_extract), stringResource(R.string.memory_cloud_extract_sub), ui.switches.cloudExtraction) { on -> vm.setSwitches { it.copy(cloudExtraction = on) } }
            SwitchRow(stringResource(R.string.memory_learn), stringResource(R.string.memory_learn_sub), ui.switches.learnSkills) { on -> vm.setSwitches { it.copy(learnSkills = on) } }
            SwitchRow(stringResource(R.string.memory_tasks), stringResource(R.string.memory_tasks_sub), ui.switches.rememberTasks) { on -> vm.setSwitches { it.copy(rememberTasks = on) } }
        }
        TaskMemoriesSection(vm)
        if (webSitesCount != null || routes != null) {
            GroupLabel(stringResource(R.string.settings_saved_data))
            GroupCard {
                var first = true
                fun take(): Boolean = first.also { first = false }
                webSitesCount?.let {
                    ListRow(MikaIcons.Globe, stringResource(R.string.settings_web_logins), first = take(), onClick = onOpenWebSites) {
                        RowValue(trPlural(R.plurals.settings_count_sites, it))
                        RowChevron()
                    }
                }
                routes?.let {
                    ListRow(MikaIcons.Route, stringResource(R.string.settings_routes), first = take(), onClick = onOpenRoutes) {
                        RowValue(trPlural(R.plurals.settings_count_routes, it))
                        RowChevron()
                    }
                }
            }
        }
        GroupCard {
            ListRow(MikaIcons.Close, stringResource(R.string.routes_clear_all), stringResource(R.string.memory_clear_sub), first = true, titleColor = MikaTheme.colors.bad, tone = TileTone.Bad, onClick = vm::requestClear)
        }
    }

    MemoryMessage(vm, ui.message)
    if (ui.clearStage > 0) {
        MikaDialog(
            onDismissRequest = vm::cancelClear,
            title = { Text(if (ui.clearStage == 1) stringResource(R.string.memory_clear_q) else stringResource(R.string.memory_clear_sure)) },
            text = { Text(if (ui.clearStage == 1) stringResource(R.string.memory_clear_body) else stringResource(R.string.memory_clear_final)) },
            confirmButton = { TextButton(vm::confirmClear, Modifier.testTag("confirm-clear")) { Text(if (ui.clearStage == 1) stringResource(R.string.chat_continue) else stringResource(R.string.routes_clear_all)) } },
            dismissButton = { TextButton(vm::cancelClear) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** 跨会话任务摘要(任务结束自动记的):看得见、删得掉。没有就不占地方。 */
@Composable
private fun TaskMemoriesSection(vm: MemoryViewModel) {
    val tasks by vm.tasks.collectAsState()
    if (tasks.isEmpty()) return
    var acting by remember { mutableStateOf<TaskMemory?>(null) }
    GroupLabel(stringResource(R.string.memory_tasks_title))
    GroupCard {
        tasks.forEachIndexed { i, t ->
            val subtitle = listOfNotNull(
                SimpleDateFormat("yyyy-MM-dd HH:mm", uiLocale()).format(Date(t.createdAt)),
                t.conclusion.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            ListRow(null, t.goal, subtitle, first = i == 0, onClick = { acting = t })
        }
    }
    acting?.let { t ->
        ActionSheet(
            t.goal,
            listOf(SheetAction(stringResource(R.string.confirm_delete), destructive = true) { vm.deleteTask(t.id); acting = null }),
            onDismiss = { acting = null },
        )
    }
}

@Composable
internal fun MemoryEntries(vm: MemoryViewModel, ui: MemoryUi, allowAdd: Boolean = true) {
    var editing by remember { mutableStateOf<Row?>(null) }
    var acting by remember { mutableStateOf<Row?>(null) }
    var adding by remember { mutableStateOf(false) }

    SegmentedControl(
        listOf(stringResource(R.string.memory_view_list), stringResource(R.string.memory_view_graph)),
        MemoryViewMode.entries.indexOf(ui.viewMode),
        { vm.setViewMode(MemoryViewMode.entries[it]) },
        Modifier.padding(top = 8.dp, bottom = 4.dp),
        tags = listOf("memory-view-list", "memory-view-graph"),
    )

    if (ui.viewMode == MemoryViewMode.Graph) {
        MemoryGraphSection(
            vm = vm,
            ui = ui,
            onEditRow = { editing = it },
            onActRow = { acting = it },
        )
    } else {
        if (ui.rows.isEmpty()) {
            GroupLabel("")
            EmptyNote(if (ui.query.isBlank()) stringResource(R.string.memory_empty) else stringResource(R.string.not_found))
        }
        KIND_GROUPS.forEach { (kind, label) ->
            val rows = ui.rows.filter { it.kind == kind }
            if (rows.isNotEmpty()) {
                GroupLabel(label)
                GroupCard {
                    rows.forEachIndexed { i, r ->
                        MemoryRow(r, first = i == 0, onClick = { acting = r })
                    }
                }
            }
        }
    }
    if (allowAdd) {
        GroupLabel("")
        GroupCard {
            ListRow(MikaIcons.Plus, stringResource(R.string.memory_add), first = true, titleColor = MikaTheme.colors.accent, tone = TileTone.Accent, onClick = { adding = true })
        }
    }

    acting?.let { r ->
        ActionSheet(
            r.content,
            buildList {
                add(SheetAction(stringResource(R.string.edit_it)) { editing = r })
                add(SheetAction(if (r.pinned) stringResource(R.string.unpin) else stringResource(R.string.pin)) { vm.setPinned(r.id, !r.pinned) })
                if (!r.captureBlocked) add(SheetAction(stringResource(R.string.memory_block_capture)) { vm.blockCapture(r.id) })
                add(SheetAction(stringResource(R.string.confirm_delete), destructive = true) { vm.delete(r.id) })
            },
            onDismiss = { acting = null },
        )
    }
    editing?.let { r ->
        EditDialog(stringResource(R.string.edit_it), r.content, r.keywords, r.relations, onDismiss = { editing = null }) { content, keywords, relations, _ ->
            vm.edit(r.id, content, keywords, relations)
            editing = null
        }
    }
    if (adding) {
        EditDialog(stringResource(R.string.memory_add), "", emptyList(), emptyList(), onDismiss = { adding = false }, withKind = true) { content, keywords, relations, kind ->
            vm.add(kind, content, keywords, relations)
            adding = false
        }
    }
}

@Composable
internal fun MemoryMessage(vm: MemoryViewModel, message: String?) {
    message?.let { m ->
        MikaNoticeDialog(m, onDismiss = vm::dismissMessage)
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, on: Boolean, first: Boolean = false, onChange: (Boolean) -> Unit) {
    ListRow(null, title, subtitle, first = first) { MikaSwitch(on, onChange) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemoryRow(r: Row, first: Boolean, onClick: (() -> Unit)?) {
    val relPart = if (r.relations.isEmpty()) null
    else r.relations.joinToString(" · ") { "${it.subject}·${it.predicate}→${it.target}" }
    val formatter = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
    val dates = r.createdAt?.let {
        stringResource(
            R.string.memory_timestamps, formatter.format(java.util.Date(it)),
            r.lastUsedAt?.let { used -> formatter.format(java.util.Date(used)) } ?: stringResource(R.string.memory_never_used),
        )
    }
    val subtitle = listOfNotNull(
        relPart,
        (if (r.pinned) stringResource(R.string.memory_pinned_prefix) else "") + r.source,
        dates,
        r.reason?.let { stringResource(R.string.task_reason, stringResource(it)) },
        r.valueScore?.let { stringResource(R.string.memory_value_score, it) },
        if (r.captureBlocked) stringResource(R.string.memory_capture_blocked) else null,
        r.evidence.takeIf { it.isNotEmpty() }?.joinToString("\n"),
        r.replaces?.let { stringResource(R.string.memory_was, it) },
    ).joinToString("\n")
    androidx.compose.foundation.layout.Box(Modifier.testTag("memory-row")) {
        ListRow(null, r.content, subtitle, first = first, onClick = onClick)
    }
}

@Composable
internal fun Link(text: String, onClick: () -> Unit) {
    Text(text, Modifier.clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 2.dp), style = MikaType.Hint, fontWeight = FontWeight.Medium, color = MikaTheme.colors.accent)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditDialog(
    title: String, content: String, keywords: List<String>, existingRelations: List<MemoryRelation>,
    onDismiss: () -> Unit, withKind: Boolean = false,
    onSave: (String, List<String>, List<MemoryRelation>, MemoryKind) -> Unit,
) {
    val c = MikaTheme.colors
    var kind by remember { mutableIntStateOf(0) }
    var text by remember { mutableStateOf(content) }
    var words by remember { mutableStateOf(keywords.joinToString(" ")) }
    var relations by remember { mutableStateOf(existingRelations) }
    var showRelEditor by remember { mutableStateOf(false) }
    var relSubject by remember { mutableStateOf("我") }
    var relPredicate by remember { mutableStateOf("") }
    var relTarget by remember { mutableStateOf("") }
    var relTargetType by remember { mutableStateOf(EntityType.other) }

    MikaDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            KeyboardDismissArea { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (withKind) SegmentedControl(KIND_NAMES, kind, { kind = it }, tags = listOf("memory-kind-fact", "memory-kind-preference", "memory-kind-procedure"))
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().keepsKeyboard().testTag("memory-content"), label = { Text(stringResource(R.string.memory_content)) })
                OutlinedTextField(words, { words = it }, Modifier.fillMaxWidth().keepsKeyboard().testTag("memory-keywords"), label = { Text(stringResource(R.string.memory_keywords)) })

                if (relations.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        relations.forEach { rel ->
                            Row(
                                Modifier.clip(RoundedCornerShape(10.dp))
                                    .background(c.accentSoft)
                                    .clickable { relations = relations.filterNot { it == rel } }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text("${rel.subject} · ${rel.predicate} → ${rel.target} ×", style = MikaType.Hint, color = c.accent)
                            }
                        }
                    }
                }
                Link(if (showRelEditor) stringResource(R.string.memory_rel_hide) else stringResource(R.string.memory_graph_add_relation)) {
                    showRelEditor = !showRelEditor
                }
                if (showRelEditor) {
                    OutlinedTextField(relSubject, { relSubject = it }, Modifier.fillMaxWidth().keepsKeyboard(), label = { Text(stringResource(R.string.memory_rel_subject)) })
                    OutlinedTextField(relPredicate, { relPredicate = it }, Modifier.fillMaxWidth().keepsKeyboard(), label = { Text(stringResource(R.string.memory_rel_predicate)) })
                    OutlinedTextField(relTarget, { relTarget = it }, Modifier.fillMaxWidth().keepsKeyboard(), label = { Text(stringResource(R.string.memory_rel_target)) })
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        EntityType.entries.forEach { t ->
                            SelectChip(entityTypeLabel(t), relTargetType == t, { relTargetType = t })
                        }
                    }
                    TextButton(
                        onClick = {
                            val s = relSubject.trim()
                            val p = relPredicate.trim()
                            val t = relTarget.trim()
                            if (s.isNotEmpty() && p.isNotEmpty() && t.isNotEmpty()) {
                                val sType = if (PersonalKnowledgeGraph.isSelfEntity(s)) EntityType.person else EntityType.other
                                relations = (relations + MemoryRelation(s, p, t, sType, relTargetType)).distinct()
                                relPredicate = ""
                                relTarget = ""
                            }
                        },
                        enabled = relSubject.isNotBlank() && relPredicate.isNotBlank() && relTarget.isNotBlank(),
                    ) {
                        Text(stringResource(R.string.memory_rel_append))
                    }
                }
            } }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val s = relSubject.trim()
                    val p = relPredicate.trim()
                    val t = relTarget.trim()
                    val finalRelations = if (s.isNotEmpty() && p.isNotEmpty() && t.isNotEmpty()) {
                        val sType = if (PersonalKnowledgeGraph.isSelfEntity(s)) EntityType.person else EntityType.other
                        (relations + MemoryRelation(s, p, t, sType, relTargetType)).distinct()
                    } else relations
                    onSave(text, words.split(Regex("\\s+")).filter { it.isNotBlank() }, finalRelations, KIND_GROUPS[kind].first)
                },
                Modifier.testTag("memory-save"),
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
