package com.wangzan101.mika.ui

import com.wangzan101.mika.R
import com.wangzan101.mika.i18n.tr
import com.wangzan101.mika.i18n.trPlural
import com.wangzan101.mika.i18n.uiLocale
import androidx.compose.ui.res.stringResource
import com.wangzan101.mika.ui.components.keepsKeyboard
import com.wangzan101.mika.ui.components.KeyboardDismissArea
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.core.knowledge.GuideCatalog
import com.wangzan101.mika.core.replay.Route as LearnedRoute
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
import java.text.DateFormat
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

/** 记忆管理与知识图谱:保留记忆 / 技能 / 待确认主页，网站登录和操作路线从这里各进一层。 */
@Composable
fun MemoryDataScreen(
    vm: MemoryViewModel,
    webSites: WebSitesState,
    routes: List<LearnedRoute>?,
    onClearRoutes: () -> Unit,
    onBack: () -> Unit,
    importRequest: SkillImportRequest? = null,
    /** 收下导入的路线;第二个参数为真表示覆盖本机同一路线。 */
    onImportRoute: (LearnedRoute, Boolean) -> Unit = { _, _ -> },
) {
    var page by rememberSaveable { mutableStateOf(MemoryDataPage.Home) }
    val toHome = { page = MemoryDataPage.Home }
    if (page != MemoryDataPage.Home) BackHandler(onBack = toHome)
    when (page) {
        MemoryDataPage.Home -> MemoryScreen(
            vm, onBack,
            webSitesCount = webSites.sites.size, onOpenWebSites = { page = MemoryDataPage.WebSites },
            routes = routes?.size, onOpenRoutes = { page = MemoryDataPage.Routes },
            importRequest = importRequest,
        )
        MemoryDataPage.WebSites -> WebSitesScreen(webSites, onBack = toHome)
        MemoryDataPage.Routes -> RoutesScreen(routes, onClear = onClearRoutes, onBack = toHome, onImport = onImportRoute)
    }
}

/** 设置 →「记忆管理与知识图谱」:三栏概览、分类卡片列表、交互知识图谱、技能与待确认。 */
@Composable
fun MemoryScreen(
    vm: MemoryViewModel,
    onBack: () -> Unit,
    webSitesCount: Int? = null,
    onOpenWebSites: () -> Unit = {},
    routes: Int? = null,
    onOpenRoutes: () -> Unit = {},
    /** 系统分享来的技能文件:进来就打开导入页预览它。 */
    importRequest: SkillImportRequest? = null,
) {
    BackHandler(onBack = onBack)
    var market by rememberSaveable { mutableStateOf(false) }
    var importing by rememberSaveable(importRequest) { mutableStateOf(importRequest != null) }
    if (market) {
        SkillMarketScreen(vm, onBack = { market = false })
        return
    }
    if (importing) {
        SkillImportScreen(vm, onBack = { importing = false }, request = importRequest)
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

        if (ui.query.isBlank()) {
            MemoryOverviewStrip(
                ui = ui,
                onMemories = { vm.select(Segment.Memories); vm.setViewMode(MemoryViewMode.List) },
                onEntities = { vm.select(Segment.Memories); vm.setViewMode(MemoryViewMode.Graph) },
                onPending = { vm.select(Segment.Pending) },
            )
        }

        val pendingLabel = if (ui.pendingCount > 0) stringResource(R.string.memory_pending_n, ui.pendingCount) else stringResource(R.string.memory_pending)
        SegmentedControl(
            listOf(stringResource(R.string.memory_memory), stringResource(R.string.memory_skills), pendingLabel),
            Segment.entries.indexOf(ui.segment),
            { vm.select(Segment.entries[it]) },
            tags = SEGMENT_TAGS,
        )
        if (searchable && (searching || ui.query.isNotEmpty())) {
            SearchField(ui.query, vm::search, stringResource(R.string.search), Modifier.testTag("memory-search"))
        }

        when (ui.segment) {
            Segment.Memories -> MemoryEntries(vm, ui)
            Segment.Skills -> SkillsSection(vm, ui.skills, pending = false, onMarket = { market = true }, onImport = { importing = true })
            Segment.Pending -> {
                if (ui.pendingCount == 0) {
                    GroupLabel("")
                    EmptyNote(stringResource(R.string.memory_nothing_pending))
                }
                if (ui.pending.isNotEmpty()) {
                    GroupLabel(stringResource(R.string.memory_pending_title))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ui.pending.forEach { r ->
                            MemoryEntryCard(
                                r = r,
                                onClick = null,
                                bottomActions = {
                                    RowActions {
                                        MikaButton(stringResource(R.string.ok_yes), { vm.approve(r.id) }, size = ButtonSize.Small)
                                        MikaButton(stringResource(R.string.no_thanks), { vm.reject(r.id) }, kind = ButtonKind.Tonal, size = ButtonSize.Small)
                                    }
                                },
                            )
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

@Composable
private fun MemoryOverviewStrip(
    ui: MemoryUi,
    onMemories: () -> Unit,
    onEntities: () -> Unit,
    onPending: () -> Unit,
) {
    val c = MikaTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OverviewStatTile(
            count = ui.memoryCount,
            label = stringResource(R.string.memory_stat_memories),
            active = ui.segment == Segment.Memories && ui.viewMode == MemoryViewMode.List,
            accentColor = c.ink,
            onClick = onMemories,
            modifier = Modifier.weight(1f),
        )
        OverviewStatTile(
            count = ui.entityCount,
            label = stringResource(R.string.memory_stat_entities),
            active = ui.segment == Segment.Memories && ui.viewMode == MemoryViewMode.Graph,
            accentColor = c.accent,
            onClick = onEntities,
            modifier = Modifier.weight(1f),
        )
        OverviewStatTile(
            count = ui.pendingCount,
            label = stringResource(R.string.memory_stat_candidates),
            active = ui.segment == Segment.Pending,
            accentColor = if (ui.pendingCount > 0) c.warn else c.ink2,
            onClick = onPending,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun OverviewStatTile(
    count: Int,
    label: String,
    active: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MikaTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .clip(shape)
            .background(if (active) c.accentSoft.copy(alpha = 0.55f) else c.surface)
            .border(1.dp, if (active) c.accent.copy(alpha = 0.55f) else c.edge, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            count.toString(),
            style = MikaType.Title.copy(fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold),
            color = accentColor,
        )
        Text(
            label,
            style = MikaType.Hint,
            color = if (active) c.accent else c.ink2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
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
    var kindFilter by rememberSaveable { mutableStateOf<MemoryKind?>(null) }
    val c = MikaTheme.colors

    // 轻量单行切换栏（列表 / 知识图谱 + 快捷新增），避免双排 SegmentedControl 堆叠
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(11.dp))
                .background(c.fill)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ViewModeChip(
                label = stringResource(R.string.memory_view_list),
                selected = ui.viewMode == MemoryViewMode.List,
                tag = "memory-view-list",
                onClick = { vm.setViewMode(MemoryViewMode.List) },
            )
            ViewModeChip(
                label = stringResource(R.string.memory_view_graph),
                selected = ui.viewMode == MemoryViewMode.Graph,
                tag = "memory-view-graph",
                onClick = { vm.setViewMode(MemoryViewMode.Graph) },
            )
        }
        if (allowAdd) {
            Text(
                "+ " + stringResource(R.string.memory_add),
                Modifier.clip(RoundedCornerShape(10.dp))
                    .background(c.accentSoft)
                    .clickable { adding = true }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                style = MikaType.Hint,
                fontWeight = FontWeight.SemiBold,
                color = c.accent,
            )
        }
    }

    if (ui.viewMode == MemoryViewMode.Graph) {
        MemoryGraphSection(
            vm = vm,
            ui = ui,
            onActRow = { acting = it },
        )
    } else {
        // 按类别快速筛选胶囊
        if (ui.rows.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SelectChip(
                    "${stringResource(R.string.memory_kind_all)} (${ui.rows.size})",
                    kindFilter == null,
                    { kindFilter = null },
                )
                KIND_GROUPS.forEach { (kind, label) ->
                    val count = ui.rows.count { it.kind == kind }
                    if (count > 0) {
                        SelectChip(
                            "$label ($count)",
                            kindFilter == kind,
                            { kindFilter = if (kindFilter == kind) null else kind },
                        )
                    }
                }
            }
        }

        val visibleRows = remember(ui.rows, kindFilter) {
            kindFilter?.let { k -> ui.rows.filter { it.kind == k } } ?: ui.rows
        }

        if (visibleRows.isEmpty()) {
            GroupLabel("")
            EmptyNote(if (ui.query.isBlank()) stringResource(R.string.memory_empty) else stringResource(R.string.not_found))
        } else {
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                visibleRows.forEach { r ->
                    MemoryEntryCard(
                        r = r,
                        onClick = { acting = r },
                        onRelationClick = { rel -> vm.openGraphEntity(PersonalKnowledgeGraph.nodeKey(rel.target)) },
                    )
                }
            }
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
private fun ViewModeChip(label: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    val c = MikaTheme.colors
    Text(
        label,
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) c.surface else Color.Transparent)
            .clickable(onClick = onClick)
            .testTag(tag)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        style = MikaType.Caption,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        color = if (selected) c.accent else c.ink2,
    )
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
internal fun MemoryEntryCard(
    r: Row,
    onClick: (() -> Unit)?,
    onRelationClick: ((MemoryRelation) -> Unit)? = null,
    trailingAction: (@Composable () -> Unit)? = null,
    bottomActions: (@Composable () -> Unit)? = null,
) {
    val c = MikaTheme.colors
    val shape = RoundedCornerShape(16.dp)
    val (kindLabel, kindBg, kindFg) = when (r.kind) {
        MemoryKind.fact -> Triple(stringResource(R.string.memory_about_you), c.accentSoft, c.accent)
        MemoryKind.preference -> Triple(stringResource(R.string.memory_preferences), Color(0xFF7C3AED).copy(alpha = 0.12f), if (c.isDark) Color(0xFFC084FC) else Color(0xFF7C3AED))
        MemoryKind.procedure -> Triple(stringResource(R.string.memory_procedures), c.okSoft, c.ok)
    }
    val formatter = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    val dates = r.createdAt?.let {
        stringResource(
            R.string.memory_timestamps,
            formatter.format(Date(it)),
            r.lastUsedAt?.let { used -> formatter.format(Date(used)) } ?: stringResource(R.string.memory_never_used),
        )
    }

    Box(Modifier.testTag("memory-row")) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(c.surface)
                .border(1.dp, c.edge, shape)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // 1. 顶行：类别标签 + 状态徽章 + 记忆价值分
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BadgeChip(kindLabel, kindBg, kindFg)
                    if (r.pinned) {
                        BadgeChip(stringResource(R.string.pin), c.warnSoft, c.warn)
                    }
                    if (r.captureBlocked) {
                        BadgeChip(stringResource(R.string.memory_capture_blocked), c.greySoft, c.ink2)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    r.valueScore?.let { score ->
                        BadgeChip(stringResource(R.string.memory_value_score, score), c.fill, c.ink2)
                    }
                    trailingAction?.invoke()
                }
            }

            // 2. 主体记忆内容
            Text(
                r.content,
                style = MikaType.BodyStrong.copy(lineHeight = 22.sp),
                color = c.ink,
            )

            // 3. 知识图谱关系胶囊（支持点按跳转到图谱）
            if (r.relations.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    r.relations.forEach { rel ->
                        val chipMod = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(c.accentSoft)
                            .then(if (onRelationClick != null) Modifier.clickable { onRelationClick(rel) } else Modifier)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                        Text(
                            "${rel.subject} · ${rel.predicate} → ${rel.target}",
                            chipMod,
                            style = MikaType.Hint,
                            color = c.accent,
                        )
                    }
                }
            }

            // 4. 整洁脚注（来源、原因、时间与原值）
            val primaryMeta = listOfNotNull(
                r.source,
                r.reason?.let { stringResource(R.string.task_reason, stringResource(it)) },
            ).joinToString(" · ")
            if (primaryMeta.isNotBlank() || dates != null || r.replaces != null || r.evidence.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (primaryMeta.isNotBlank()) {
                        Text(primaryMeta, style = MikaType.Hint, color = c.ink2)
                    }
                    dates?.let {
                        Text(it, style = MikaType.Hint, color = c.ink3)
                    }
                    r.replaces?.let {
                        Text(stringResource(R.string.memory_was, it), style = MikaType.Hint, color = c.ink3)
                    }
                    if (r.evidence.isNotEmpty()) {
                        Text(r.evidence.joinToString(" · "), style = MikaType.Hint, color = c.ink3)
                    }
                }
            }

            bottomActions?.invoke()
        }
    }
}

@Composable
private fun BadgeChip(text: String, bg: Color, fg: Color) {
    Text(
        text,
        Modifier.clip(RoundedCornerShape(7.dp)).background(bg).padding(horizontal = 7.dp, vertical = 2.dp),
        style = MikaType.Hint.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
        color = fg,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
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
