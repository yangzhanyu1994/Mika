package com.wangzan101.mika.ui

import com.wangzan101.mika.R
import com.wangzan101.mika.i18n.tr
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.ExperimentalFoundationApi
import com.wangzan101.mika.ui.components.MikaDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import com.wangzan101.mika.chat.DeleteBatch
import com.wangzan101.mika.chat.DeleteImpact
import com.wangzan101.mika.i18n.trPlural
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.chat.ConversationHit
import com.wangzan101.mika.chat.ConversationSearch
import com.wangzan101.mika.chat.ConversationSummary
import com.wangzan101.mika.core.miniapp.MiniAppEntry
import com.wangzan101.mika.miniapp.ui.rememberMiniAppEntries
import com.wangzan101.mika.settings.McpServerConfig
import com.wangzan101.mika.settings.Prerequisites
import com.wangzan101.mika.ui.components.GlassBlurSupported
import com.wangzan101.mika.ui.components.KeyboardDismissArea
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import com.wangzan101.mika.ui.components.geminiComposerGlow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.toSize
import com.wangzan101.mika.ui.theme.MikaMotion
import com.wangzan101.mika.ui.components.MikaLogo
import com.wangzan101.mika.ui.components.keepsKeyboard
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import com.wangzan101.mika.ui.components.lazyListScrollbar
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaSize
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale
import com.wangzan101.mika.i18n.uiLocale


private const val DRAWER_RECENT_PREVIEW = 5

private enum class TaskDrawerSection { Running, Scheduled, Automation, Calls }

/**
 * 侧栏:从左边滑出、右边圆角。顶部是新建对话和搜索，中间是会话和功能分组，底部固定应用设置。
 * 打开和关上由外面的抽屉管,这里只摆内容,点了什么交给回调。
 */
@Composable
internal fun ChatDrawer(
    check: Prerequisites.Check,
    sections: DrawerSections,
    canSwitch: Boolean,
    /** 搜索框里的字;非空时侧栏进入搜索结果,入口区让位给结果。 */
    query: String = "",
    onQueryChange: (String) -> Unit = {},
    /** 当前查询的结果;还没搜完时 [DrawerSearch.searching] 为真。 */
    search: DrawerSearch? = null,
    /** 有对话可搜时才显示搜索框。 */
    canSearch: Boolean = false,
    onPlans: () -> Unit,
    onOpenPlan: (String) -> Unit = { onPlans() },
    onOpenCallTask: (String) -> Unit = {},
    tasks: DrawerTasks = DrawerTasks(),
    configuration: DrawerConfiguration? = null,
    onPhoneSetup: () -> Unit = {},
    onWebSearch: () -> Unit = {},
    onScenes: () -> Unit = {},
    onMemory: () -> Unit,
    onKnowledgeGraph: () -> Unit = onMemory,
    onOpenMiniApp: (String) -> Unit = {},
    onCreateMiniApp: () -> Unit = {},
    onModels: () -> Unit = {},
    onSpeechModel: () -> Unit = {},
    onReadoutModel: () -> Unit = {},
    onCalls: () -> Unit = {},
    onScreens: () -> Unit = {},
    onSettings: () -> Unit,
    onWechat: () -> Unit = {},
    onOpen: (DrawerConversation) -> Unit,
    /** 有新版本:「应用设置」带小红点,关于页在设置里。 */
    aboutDot: Boolean = false,
    unhandledCalls: Int = 0,
    callsListening: Boolean = false,
    currentVersion: String = "",
    reduceMotion: Boolean = false,
    /** 长按一条存过的对话:在它原地弹出操作菜单(置顶、改名、删除);带上那一行在窗口里的位置和大小。 */
    onActions: (DrawerConversation, Rect) -> Unit = { _, _ -> },
    onPersonal: () -> Unit = {},
    onNewSideChat: () -> Unit = {},
    /** 多选模式:每行左边出现勾选框,点一行是勾选;底部换成「已选 N 条 / 全选 / 删除」。 */
    selecting: Boolean = false,
    selected: Set<String> = emptySet(),
    onStartSelect: () -> Unit = {},
    onExitSelect: () -> Unit = {},
    onToggleSelect: (DrawerConversation) -> Unit = {},
    onSelectAll: () -> Unit = {},
    onDeleteSelected: () -> Unit = {},
    /** 批量删除的进度和结果;在底部显示,删完过几秒由外面清掉。 */
    deleteBatch: DeleteBatch? = null,
    drawerVisible: Boolean = true,
    miniAppEntries: @Composable () -> List<MiniAppEntry>? = { rememberMiniAppEntries().value },
) {
    val c = MikaTheme.colors
    val motionPaused = com.wangzan101.mika.ui.theme.rememberMotionPaused(reduceMotion, visible = drawerVisible)
    // 能勾的就是列在侧栏里、已经存过的对话(还没存过的当前草稿没有编号,删不了)
    val selectableIds = remember(sections) {
        (sections.running + sections.pinned + sections.recent).mapNotNull { it.id }.toSet()
    }
    val selectedCount = selected.count { it in selectableIds }
    val allSelected = selectableIds.isNotEmpty() && selectedCount == selectableIds.size
    // 搜索时把几个入口收起来，把高度让给结果;清空后原样回来。搜索框在入口上面，位置不跳
    val searchActive = canSearch && !selecting && query.isNotBlank()
    var taskCenterExpanded by rememberSaveable { mutableStateOf(false) }
    var configurationExpanded by rememberSaveable { mutableStateOf(false) }
    var connectorsExpanded by rememberSaveable { mutableStateOf(false) }
    var knowledgeExpanded by rememberSaveable { mutableStateOf(false) }
    var spacesExpanded by rememberSaveable { mutableStateOf(false) }
    val spaces = if (spacesExpanded && drawerVisible && !searchActive && !selecting) {
        miniAppEntries()?.filterNot { it.sidebarHidden }
            ?.sortedWith(compareByDescending<MiniAppEntry> { it.sidebarPinned }.thenByDescending { it.createdMs })
    } else null
    var expandedTask by rememberSaveable { mutableStateOf<TaskDrawerSection?>(null) }
    fun toggleTask(section: TaskDrawerSection) {
        expandedTask = section.takeUnless { it == expandedTask }
    }
    val runningExpanded = expandedTask == TaskDrawerSection.Running
    val scheduledExpanded = expandedTask == TaskDrawerSection.Scheduled
    val automationExpanded = expandedTask == TaskDrawerSection.Automation
    val callsExpanded = expandedTask == TaskDrawerSection.Calls
    var showAllRecent by rememberSaveable { mutableStateOf(false) }
    var conversationMenu by remember { mutableStateOf(false) }
    var addingConnector by remember { mutableStateOf(false) }
    var editingConnector by remember { mutableStateOf<McpServerConfig?>(null) }
    val mcpStore = (LocalContext.current.applicationContext as? com.wangzan101.mika.MikaApp)?.mcpServers

    Column(
        Modifier.fillMaxHeight().widthIn(max = DrawerWidth).fillMaxWidth()
            .clip(DrawerShape).background(c.surface)
            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.navigationBars))
            .testTag("drawer"),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MikaLogo(36.dp, corner = 10.dp)
            Text(
                stringResource(R.string.drawer_brand_title),
                Modifier.weight(1f),
                style = MikaType.Title.copy(fontSize = 15.sp),
                color = c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (selecting) HeaderAction(stringResource(R.string.cancel), "drawer-select-cancel", c.ink2, onExitSelect)
            else IconButton(onClick = onNewSideChat, enabled = canSwitch, modifier = Modifier.background(c.accentSoft, CircleShape)) {
                Icon(MikaIcons.New, stringResource(R.string.drawer_new_side_chat), Modifier.size(20.dp), tint = c.ink)
            }
        }
        if (canSearch && !selecting) DrawerSearchField(query, onQueryChange)
        if (!selecting && !searchActive && sections.running.isNotEmpty()) {
            RunningTasksBanner(
                running = sections.running,
                reduceMotion = motionPaused,
                onClick = onScreens,
            )
        }
        val list = rememberLazyListState()
        LaunchedEffect(searchActive, selecting) { list.scrollToItem(0) }
        val terms = remember(query) { ConversationSearch.termsOf(query) }
        LazyColumn(Modifier.fillMaxWidth().weight(1f).lazyListScrollbar(list).testTag("drawer-list"), state = list) {
            if (searchActive) {
                item("h-search") { SectionLabel(stringResource(R.string.drawer_search_results)) }
                if (!canSwitch) {
                    item("search-busy") {
                        Text(
                            stringResource(R.string.drawer_busy), Modifier.padding(start = 24.dp, end = 24.dp, bottom = 6.dp),
                            style = MikaType.Hint, color = c.ink3,
                        )
                    }
                }
                // 扫正文期间一直提示;标题命中已经列出来时也提示,表示结果还会补全
                if (search?.searching != false) item("searching") { SearchHint(stringResource(R.string.drawer_searching)) }
                items(search?.hits.orEmpty(), key = { "s-${it.id}" }) { ConversationEntry(it, onOpen, onActions, terms) }
                if (search != null && !search.searching && search.hits.isEmpty()) {
                    item("search-empty") { SearchEmpty(query) }
                }
                if (search?.truncated == true) {
                    item("search-more") { SearchHint(stringResource(R.string.drawer_search_truncated, ConversationSearch.MAX_HITS)) }
                }
            } else {
                if (selecting && sections.running.isNotEmpty()) {
                    item("h-running") { SectionLabel(stringResource(R.string.drawer_task_running)) }
                    items(sections.running, key = { "r-${it.id}" }) {
                        ConversationEntry(it, onOpen, onActions, selecting = true, selected = it.id in selected, onToggleSelect = onToggleSelect)
                    }
                }
                if (sections.pinned.isNotEmpty()) {
                    item("h-pinned") { SectionLabel(stringResource(R.string.drawer_pinned)) }
                    items(sections.pinned, key = { "p-${it.id}" }) {
                        ConversationEntry(it, onOpen, onActions, selecting = selecting, selected = it.id in selected, onToggleSelect = onToggleSelect)
                    }
                }
                if (!selecting || sections.recent.isNotEmpty()) item("h-recent") {
                    Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.drawer_recent), Modifier.weight(1f), style = SectionText, color = c.ink3)
                        if (!selecting) Box {
                            IconButton(onClick = { conversationMenu = true }, modifier = Modifier.testTag("drawer-conversation-menu")) {
                                Icon(MikaIcons.More, stringResource(R.string.drawer_actions), Modifier.size(19.dp), tint = c.ink3)
                            }
                            DropdownMenu(expanded = conversationMenu, onDismissRequest = { conversationMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.drawer_select)) },
                                    enabled = selectableIds.isNotEmpty(),
                                    onClick = { conversationMenu = false; onStartSelect() },
                                    modifier = Modifier.testTag("drawer-select"),
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.drawer_main_chat)) },
                                    onClick = { conversationMenu = false; onPersonal() },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.memory_and_skills)) },
                                    onClick = { conversationMenu = false; onMemory() },
                                )
                            }
                        }
                    }
                }
                if (!canSwitch) item("busy") { SearchHint(stringResource(R.string.drawer_busy)) }
                val recent = if (selecting || showAllRecent) sections.recent else sections.recent.take(DRAWER_RECENT_PREVIEW)
                items(recent, key = { "c-${it.id}" }) {
                    ConversationEntry(it, onOpen, onActions, selecting = selecting, selected = it.id in selected, onToggleSelect = onToggleSelect)
                }
                if (!selecting && sections.recent.size > DRAWER_RECENT_PREVIEW) item("recent-more") {
                    HeaderAction(stringResource(if (showAllRecent) R.string.drawer_recent_less else R.string.drawer_recent_more),
                        "drawer-recent-more", c.accent) { showAllRecent = !showAllRecent }
                }
                if (!selecting) {
                    item("task-center") {
                        androidx.compose.material3.HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = c.hair)
                        DrawerTaskLabel(R.string.drawer_task_center, MikaIcons.ListChecks, taskCenterExpanded,
                            onToggle = { taskCenterExpanded = !taskCenterExpanded })
                    }
                    if (taskCenterExpanded) {
                        item("task-sections") {
                            DrawerInset {
                                DrawerTaskLabel(R.string.drawer_task_running, MikaIcons.Activity, runningExpanded,
                                    sections.running.size.takeIf { it > 0 }, trailing = stringResource(R.string.drawer_none).takeIf { sections.running.isEmpty() },
                                    inset = true, onToggle = { toggleTask(TaskDrawerSection.Running) })
                                DrawerTaskLabel(R.string.drawer_task_scheduled, MikaIcons.Clock, scheduledExpanded,
                                    tasks.scheduled.size.takeIf { it > 0 }, inset = true, onToggle = { toggleTask(TaskDrawerSection.Scheduled) })
                                DrawerTaskLabel(R.string.drawer_task_automation, MikaIcons.Bolt, automationExpanded,
                                    tasks.automation.size.takeIf { it > 0 }, inset = true, onToggle = { toggleTask(TaskDrawerSection.Automation) })
                                DrawerTaskLabel(R.string.drawer_task_calls, MikaIcons.Handset, callsExpanded,
                                    tasks.calls.size.takeIf { it > 0 }, unread = unhandledCalls > 0, inset = true, onToggle = { toggleTask(TaskDrawerSection.Calls) })
                            }
                        }
                        if (runningExpanded) {
                            if (sections.running.isEmpty()) item("running-empty") { DrawerTaskEmpty() }
                            items(sections.running, key = { "r-${it.id}" }) { ConversationEntry(it, onOpen, onActions) }
                            if (sections.running.isNotEmpty()) item("running-screens") {
                                NavEntry(MikaIcons.Screens, stringResource(R.string.drawer_screens),
                                    Modifier.fillMaxWidth().padding(horizontal = 12.dp).testTag("drawer-screens"), compact = true, onClick = onScreens)
                            }
                        }
                        if (scheduledExpanded) {
                            if (tasks.scheduled.isEmpty()) item("scheduled-empty") { DrawerTaskEmpty() }
                            items(tasks.scheduled, key = { "splan-${it.id}" }) { task ->
                                DrawerTaskEntry(task.title, task.detail, task.badge) { onOpenPlan(task.id) }
                            }
                            item("scheduled-manage") {
                                NavEntry(MikaIcons.Clock, stringResource(R.string.drawer_plans),
                                    Modifier.fillMaxWidth().padding(horizontal = 12.dp), compact = true, onClick = onPlans)
                            }
                        }
                        if (automationExpanded) {
                            if (tasks.automation.isEmpty()) item("automation-empty") { DrawerTaskEmpty() }
                            items(tasks.automation, key = { "auto-${it.source}-${it.id}" }) { task ->
                                DrawerTaskEntry(task.title, task.detail, task.badge) {
                                    if (task.source == DrawerTaskSource.Plan) onOpenPlan(task.id) else onScenes()
                                }
                            }
                            item("automation-manage") {
                                NavEntry(MikaIcons.Bolt, stringResource(R.string.scene_title),
                                    Modifier.fillMaxWidth().padding(horizontal = 12.dp), compact = true, onClick = onScenes)
                            }
                        }
                        if (callsExpanded) {
                            if (tasks.calls.isEmpty()) item("calls-empty") { DrawerTaskEmpty() }
                            items(tasks.calls, key = { "call-${it.id}" }) { task ->
                                DrawerTaskEntry(task.title, task.detail, task.badge) { onOpenCallTask(task.id) }
                            }
                            item("calls-manage") {
                                NavEntry(MikaIcons.Handset, stringResource(R.string.drawer_calls_title),
                                    Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                                    trailing = if (unhandledCalls > 0) stringResource(R.string.drawer_calls_unread) else null,
                                    flashing = unhandledCalls > 0, reduceMotion = motionPaused,
                                    listening = callsListening, compact = true, onClick = onCalls)
                            }
                        }
                    }
                    item("key-configuration") {
                        DrawerTaskLabel(R.string.drawer_key_configuration, MikaIcons.Sliders, configurationExpanded,
                            onToggle = { configurationExpanded = !configurationExpanded })
                    }
                    if (configurationExpanded) item("key-configuration-entries") {
                        DrawerInset {
                            DrawerStatusEntry(MikaIcons.Hand, stringResource(R.string.drawer_accessibility),
                                configuration?.accessibility, onPhoneSetup)
                            DrawerStatusEntry(MikaIcons.Phone, stringResource(R.string.settings_phone_ops),
                                enabledBadge(check.phoneReady), onPhoneSetup)
                            DrawerStatusEntry(MikaIcons.Spark, stringResource(R.string.drawer_work_model), configuration?.work, onModels)
                            DrawerStatusEntry(MikaIcons.Mic, stringResource(R.string.drawer_stream_model), configuration?.speech, onSpeechModel)
                            val readout = stringResource(R.string.drawer_readout_model)
                            val readoutName = configuration?.readoutName
                            DrawerStatusEntry(MikaIcons.Sound, if (readoutName == null) readout else "$readout · $readoutName",
                                configuration?.readout, onReadoutModel)
                            DrawerStatusEntry(MikaIcons.Globe, stringResource(R.string.drawer_web_search), configuration?.search, onWebSearch)
                            DrawerStatusEntry(MikaIcons.Handset, stringResource(R.string.drawer_phone_listener), enabledBadge(callsListening), onCalls)
                            DrawerStatusEntry(MikaIcons.Bolt, stringResource(R.string.drawer_automation_listener), configuration?.automation, onScenes)
                            val wechat = (LocalContext.current.applicationContext as? com.wangzan101.mika.MikaApp)?.wechat
                            if (wechat != null) {
                                val wechatState by wechat.state.collectAsState()
                                val kind = wechatDrawerKind(wechat.store.account() != null, wechat.store.enabled(), wechatState)
                                DrawerStatusEntry(
                                    MikaIcons.Chats, stringResource(R.string.drawer_wechat), wechatDrawerBadge(kind), onWechat,
                                )
                            }
                        }
                    }
                    if (mcpStore != null) {
                        item("mcp-connectors") {
                            DrawerTaskLabel(R.string.drawer_mcp_connectors, MikaIcons.Link, connectorsExpanded,
                                onToggle = { connectorsExpanded = !connectorsExpanded })
                        }
                        if (connectorsExpanded) item("mcp-connectors-list") {
                            DrawerConnectors(mcpStore, onEdit = { editingConnector = it }, onAdd = { addingConnector = true })
                        }
                    }
                    item("knowledge-graph") {
                        DrawerTaskLabel(R.string.memory_view_graph, MikaIcons.Chart, knowledgeExpanded,
                            onToggle = { knowledgeExpanded = !knowledgeExpanded })
                    }
                    if (knowledgeExpanded) item("knowledge-graph-entries") {
                        DrawerInset {
                            NavEntry(MikaIcons.Chart, stringResource(R.string.drawer_view_knowledge_graph),
                                Modifier.fillMaxWidth().testTag("drawer-view-knowledge-graph"), compact = true, onClick = onKnowledgeGraph)
                            NavEntry(MikaIcons.Book, stringResource(R.string.memory_memory),
                                Modifier.fillMaxWidth().testTag("drawer-memory"), compact = true, onClick = onMemory)
                        }
                    }
                    item("space-builder") {
                        DrawerTaskLabel(R.string.drawer_space_builder, MikaIcons.Apps, spacesExpanded,
                            onToggle = { spacesExpanded = !spacesExpanded })
                    }
                    if (spacesExpanded) {
                        item("space-builder-new") {
                            DrawerInset {
                                NavEntry(MikaIcons.Plus, stringResource(R.string.drawer_create_space),
                                    Modifier.fillMaxWidth().testTag("drawer-create-space"), compact = true,
                                    onClick = onCreateMiniApp)
                            }
                        }
                        if (spaces?.isEmpty() == true) item("space-builder-empty") { DrawerTaskEmpty() }
                        items(spaces.orEmpty(), key = { "space-${it.id}" }) { space ->
                            DrawerInset {
                                NavEntry(if (space.sidebarPinned) MikaIcons.Pin else MikaIcons.Apps, space.name,
                                    Modifier.fillMaxWidth().testTag("drawer-space-${space.id}"), compact = true,
                                    onClick = { onOpenMiniApp(space.id) })
                            }
                        }
                    }
                }
            }
            item("end") { Box(Modifier.height(12.dp)) }
        }
        // 批量删除的进度 / 结果在底部停留几秒
        deleteBatch?.let { DeleteStatusBar(it) }
        if (selecting) {
            SelectBar(selectedCount, allSelected, onSelectAll, onDeleteSelected)
        } else {
            // 应用设置固定在侧栏最底下,对话再多也不被挤走。关于和退出在设置页里。
            Row(
                Modifier.fillMaxWidth().drawBehind { drawLine(c.hair, Offset(0f, 0f), Offset(size.width, 0f), 0.5.dp.toPx()) }
                    .padding(horizontal = 12.dp, vertical = 6.dp).testTag("drawer-footer"),
            ) {
                NavEntry(MikaIcons.Gear, stringResource(R.string.settings_title), Modifier.fillMaxWidth(),
                    trailing = if (aboutDot) stringResource(R.string.drawer_update_available) else currentVersion.takeIf { it.isNotBlank() },
                    flashing = aboutDot, reduceMotion = motionPaused, onClick = onSettings)
            }
        }
    }
    if (mcpStore != null && (addingConnector || editingConnector != null)) {
        val closeConnector = { addingConnector = false; editingConnector = null }
        McpServerDialog(mcpStore, editingConnector, closeConnector, closeConnector)
    }
}



private val DrawerWidth = 304.dp
private val DrawerShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp)

/**
 * 对话页和它的侧栏:左上角菜单从左边滑出侧栏,外面一层遮罩;点遮罩、往左滑、按返回都关上。
 * 侧栏打开时才去读对话列表。进了别的页面再回来,侧栏是关着的。[content] 拿到「打开侧栏」放到菜单按钮上。
 */
@Composable
fun ChatWithDrawer(
    vm: ChatViewModel,
    check: Prerequisites.Check,
    reduceMotion: Boolean,
    conversations: () -> List<ConversationSummary>,
    /** 存储里改过的对话(见 `ConversationStore.changes`);侧栏开着时别处存进来的对话也当场列出。 */
    conversationChanges: Flow<String> = emptyFlow(),
    /** 对话起好的标题;当前对话还没存进列表时(任务刚开始)也能叫出名字。 */
    conversationTitle: (String) -> String? = { null },
    /** 侧栏搜索用的索引;没有时侧栏不显示搜索框。 */
    search: ConversationSearch? = null,
    accessibilityEnabled: Boolean? = null,
    onPhoneSetup: () -> Unit = {},
    onWebSearch: () -> Unit = {},
    onPlans: () -> Unit,
    onOpenPlan: (String) -> Unit = { onPlans() },
    onOpenCallTask: (String) -> Unit = {},
    onScenes: () -> Unit = {},
    onMemory: () -> Unit,
    onKnowledgeGraph: () -> Unit = onMemory,
    onOpenMiniApp: (String) -> Unit = {},
    onCreateMiniApp: () -> Unit = {},
    onModels: () -> Unit = {},
    onSpeechModel: () -> Unit = {},
    onReadoutModel: () -> Unit = {},
    onCalls: () -> Unit = {},
    onScreens: () -> Unit = {},
    onSettings: () -> Unit,
    onWechat: () -> Unit = {},
    /** 有新版本:侧栏「应用设置」带小红点。关于页在设置里。 */
    updateAvailable: Boolean = false,
    unhandledCalls: Int = 0,
    callsListening: Boolean = false,
    currentVersion: String = "",
    /** 从侧栏进去的页面刚退回来:当场打开侧栏,回到进去之前的样子。 */
    reopen: Boolean = false,
    onReopened: () -> Unit = {},
    onPersonal: () -> Unit = {},
    onNewSideChat: () -> Unit = {},
    onRegularChat: () -> Unit = {},
    /** 外部跳回对话页时变化:若之前因返回键留在展开的侧栏,当场收起侧栏。 */
    resetKey: Int = 0,
    content: @Composable (openDrawer: () -> Unit) -> Unit,
) {
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    LaunchedEffect(reopen) {
        if (reopen) {
            drawer.snapTo(DrawerValue.Open)
            onReopened()
        }
    }
    val ui by vm.ui.collectAsState()
    val others by vm.otherRunning.collectAsState()
    fun close(then: () -> Unit = {}) {
        scope.launch {
            if (reduceMotion) drawer.snapTo(DrawerValue.Closed) else drawer.close()
        }
        then()
    }
    /** 去别的页面:先当场关上侧栏,回来时就是关着的。 */
    fun leave(go: () -> Unit) {
        scope.launch { drawer.snapTo(DrawerValue.Closed) }
        go()
    }
    val open = drawer.targetValue == DrawerValue.Open || drawer.isOpen
    /** 搜索框里的字和已经拿到的结果;侧栏关掉就清空。 */
    var query by remember { mutableStateOf("") }
    var searchOutcome by remember { mutableStateOf<SearchOutcome?>(null) }
    /** 多选模式:进去以后每行可勾选,底部换成批量删除的操作条;侧栏关上就退出。 */
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    /** 等用户确认的批量删除(对话编号)。 */
    var confirmingMany by remember { mutableStateOf<List<String>?>(null) }
    val deleteBatch by vm.deleteBatch.collectAsState()
    // 删除结果在底部停留几秒;下一批开始前不动它
    LaunchedEffect(deleteBatch) {
        val batch = deleteBatch ?: return@LaunchedEffect
        if (batch.finished) {
            delay(if (batch.failed == 0) 2_500L else 5_000L)
            vm.clearDeleteBatch()
        }
    }
    LaunchedEffect(open, search) {
        if (!open) {
            query = ""
            searchOutcome = null
            selecting = false
            selected = emptySet()
            // 正文索引只在侧栏开着时有用,关掉就放掉,长时间使用不会一直占着全部对话的正文
            search?.clear()
        }
    }
    // 对话页上返回(侧滑)先打开侧栏;侧栏开着时再返回才离开 App(退到后台,和桌面返回一样)。
    // 搜索时先清掉搜索,再按才离开。对话页里面板、画中画等自己的返回在内层,先于这里处理
    val activity = LocalContext.current.findActivity()
    BackHandler {
        when {
            selecting -> {
                selecting = false
                selected = emptySet()
            }
            query.isNotEmpty() -> query = ""
            open -> activity?.moveTaskToBack(true)
            else -> scope.launch { if (reduceMotion) drawer.snapTo(DrawerValue.Open) else drawer.open() }
        }
    }
    var revision by remember { mutableIntStateOf(0) }
    LaunchedEffect(conversationChanges) { conversationChanges.collect { revision++ } }
    val deleted by vm.deleted.collectAsState()
    /** 长按了的那条和它在窗口里的位置;菜单开着(收起的动画放完才清掉)。 */
    var acting by remember { mutableStateOf<Pair<DrawerConversation, Rect>?>(null) }
    /** 菜单出现的进度:0 是没有,1 是完全出来;关了动画时直接到位。 */
    val lift = remember { Animatable(0f) }
    LaunchedEffect(acting) {
        if (acting != null) {
            if (reduceMotion) lift.snapTo(1f) else lift.animateTo(1f, tween(MENU_IN_MS, easing = MikaMotion.Decelerate))
        }
    }
    /** 收起菜单:倒着放一遍出现的动画,放完再清掉;[then] 当场做(改名、删除的弹窗不用等菜单收完)。 */
    fun closeMenu(then: () -> Unit = {}) {
        then()
        scope.launch {
            if (reduceMotion) lift.snapTo(0f) else lift.animateTo(0f, tween(MENU_OUT_MS, easing = MikaMotion.Decelerate))
            acting = null
        }
    }
    /** 正在改名的那条。 */
    var renaming by remember { mutableStateOf<DrawerConversation?>(null) }
    /** 要删的那条和删它会连带什么;确认弹窗开着。 */
    var confirming by remember { mutableStateOf<Pair<DrawerConversation, DeleteImpact>?>(null) }
    var lastReset by remember { mutableIntStateOf(resetKey) }
    LaunchedEffect(resetKey) {
        if (resetKey != lastReset) {
            lastReset = resetKey
            acting = null
            renaming = null
            confirming = null
            selecting = false
            selected = emptySet()
            confirmingMany = null
            query = ""
            searchOutcome = null
            drawer.snapTo(DrawerValue.Closed)
        }
    }
    val menuOpen = acting != null
    Box(Modifier.fillMaxSize()) {
        ModalNavigationDrawer(
            // 菜单开着时后面整屏(对话页和侧栏)模糊(安卓 12 起;更早的只变暗),无障碍也只读菜单
            modifier = if (!menuOpen) Modifier else Modifier
                .then(
                    if (GlassBlurSupported) Modifier.graphicsLayer {
                        val r = MenuBlur.toPx() * lift.value
                        renderEffect = if (r >= 0.5f) BlurEffect(r, r, TileMode.Clamp) else null
                    } else Modifier,
                )
                .clearAndSetSemantics {},
            drawerContent = {
                // 只在打开时读盘;每次打开、开着时存储里有对话改过都重读一次
                val history = remember(open, revision) { if (open) conversations() else emptyList() }
                val drafts by vm.draftConversations.collectAsState()
                val all = remember(open, history, drafts, revision) { if (open) vm.withDrafts(history) else emptyList() }
                val stored = remember(open, revision, ui.conversationId) { if (open) ui.conversationId?.let(conversationTitle) else null }
                val last = ui.exchanges.lastOrNull()
                val running = vm.busy()
                val current = CurrentConversation(
                    ui.conversationId, running,
                    stored ?: ChatCopy.title(ui.exchanges),
                    if (running) ChatCopy.subtitle(last, last?.let(vm::livePlace))?.first.orEmpty() else "",
                )
                val canSwitch = vm.canSwitch()
                // 搜索候选:标题换成侧栏里显示的样子(去掉附件行、网页说明),和行上看到的一致
                val candidates = remember(all, deleted) {
                    all.filter { it.id !in deleted }.map { it.copy(title = ChatCopy.plainTitle(it.title)) }
                }
                val engine = search
                LaunchedEffect(open, query, revision, candidates.size, engine) {
                    val q = query.trim()
                    if (engine == null || !open || q.isEmpty() || candidates.isEmpty()) {
                        searchOutcome = null
                        return@LaunchedEffect
                    }
                    // 标题命中不用等正文,先列出来;正文扫完再整体换掉
                    searchOutcome = SearchOutcome(q, engine.titleMatches(q, candidates), searching = true)
                    delay(180)
                    val result = withContext(Dispatchers.IO) { engine.search(q, candidates) }
                    searchOutcome = SearchOutcome(q, result.hits, searching = false, truncated = result.truncated)
                }
                val byId = remember(candidates) { candidates.associateBy { it.id } }
                val now = System.currentTimeMillis()
                val runningIds = remember(others, ui.conversationId, running) {
                    (others + listOfNotNull(ui.conversationId?.takeIf { running })).toSet()
                }
                val searchView = searchOutcome?.takeIf { it.query == query.trim() }?.let { outcome ->
                    DrawerSearch(
                        outcome.hits.mapNotNull { hit ->
                            val s = byId[hit.id] ?: return@mapNotNull null
                            val time = if (s.updatedAt != 0L) conversationTime(s.updatedAt, now) else ""
                            drawerEntry(
                                s, ui.conversationId, canSwitch, running = hit.id in runningIds,
                                time = time, subtitle = hit.snippet.orEmpty(), target = hit.target,
                            )
                        },
                        outcome.searching,
                        outcome.truncated,
                    )
                }
                // 删掉的对话当场不列,不等后台删完
                val sections = remember(all, current, others, canSwitch, deleted) {
                    drawerSections(all.filter { it.id !in deleted }, current, others.filter { it !in deleted }, vm::runningGoal, canSwitch, System.currentTimeMillis())
                }
                // 能勾的就是此刻列在侧栏里的对话;别处删了、列表变了,勾选里已经不存在的当场去掉
                val selectableIds = remember(sections) {
                    (sections.running + sections.pinned + sections.recent).mapNotNull { it.id }.toSet()
                }
                LaunchedEffect(selectableIds) { selected = selected intersect selectableIds }
                val tasks = rememberDrawerTasks(open)
                ChatDrawer(
                    check, sections, canSwitch, tasks = tasks,
                    query = query,
                    onQueryChange = { query = it },
                    search = searchView,
                    canSearch = candidates.isNotEmpty(),
                    onPersonal = { leave(onPersonal) },
                    onNewSideChat = { close(onNewSideChat) },
                    configuration = rememberDrawerConfiguration(open, accessibilityEnabled),
                    onPhoneSetup = { leave(onPhoneSetup) },
                    onWebSearch = { leave(onWebSearch) },
                    onPlans = { leave(onPlans) },
                    onOpenPlan = { id -> leave { onOpenPlan(id) } },
                    onOpenCallTask = { id -> leave { onOpenCallTask(id) } },
                    onScenes = { leave(onScenes) },
                    onMemory = { leave(onMemory) },
                    onKnowledgeGraph = { leave(onKnowledgeGraph) },
                    // MiniApp 在单独的 Activity 打开，返回时保留已展开的侧栏。
                    onOpenMiniApp = onOpenMiniApp,
                    onCreateMiniApp = { leave(onCreateMiniApp) },
                    onModels = { leave(onModels) },
                    onSpeechModel = { leave(onSpeechModel) },
                    onReadoutModel = { leave(onReadoutModel) },
                    onSettings = { leave(onSettings) },
                    onWechat = { leave(onWechat) },
                    onCalls = { leave(onCalls) },
                    onScreens = { leave(onScreens) },
                    aboutDot = updateAvailable,
                    unhandledCalls = unhandledCalls,
                    callsListening = callsListening,
                    currentVersion = currentVersion,
                    reduceMotion = reduceMotion,
                    drawerVisible = open,
                    onActions = { item, bounds -> if (item.id != null) acting = item to bounds },
                    onOpen = { item ->
                        close {
                            val id = item.id
                            when {
                                id == null -> Unit
                                item.target != null -> vm.openConversationAt(id, item.target)
                                id == ui.conversationId -> Unit
                                item.running -> vm.switchTo(id)
                                else -> vm.openConversation(id)
                            }
                            onRegularChat()
                        }
                    },
                    selecting = selecting,
                    selected = selected,
                    onStartSelect = { selecting = true },
                    onExitSelect = {
                        selecting = false
                        selected = emptySet()
                    },
                    onToggleSelect = { item ->
                        item.id?.let { id -> selected = if (id in selected) selected - id else selected + id }
                    },
                    onSelectAll = {
                        selected = if (selectableIds.isNotEmpty() && selectableIds.all { it in selected }) emptySet() else selectableIds
                    },
                    onDeleteSelected = {
                        val ids = selectableIds.filter { it in selected }
                        if (ids.isNotEmpty()) confirmingMany = ids
                    },
                    deleteBatch = deleteBatch,
                )
            },
            drawerState = drawer,
            // 对话页上从左往右划拉出侧栏(拖着跟手);能左右滚的内容(宽表格、代码块等)先自己滚。
            // 从左边缘往里滑是系统的返回手势,上面的返回处理同样是打开侧栏
            gesturesEnabled = true,
            scrimColor = MikaTheme.colors.floatShadow.copy(alpha = 0.28f),
        ) {
            content { scope.launch { if (reduceMotion) drawer.snapTo(DrawerValue.Open) else drawer.open() } }
        }
        acting?.let { (item, bounds) ->
            val id = item.id ?: return@let
            ConversationMenu(
                item, bounds, progress = { lift.value },
                onPin = { closeMenu { vm.setPinned(id, !item.pinned) } },
                onRename = { closeMenu { renaming = item } },
                onTerminal = { closeMenu { activity?.let { a -> com.wangzan101.mika.ui.terminal.TerminalLauncher.open(a, id, item.title) } } },
                onDelete = { closeMenu { confirming = item to vm.deleteImpact(id) } },
                onDismiss = { closeMenu() },
            )
        }
    }
    renaming?.let { item ->
        RenameConversationDialog(
            item.title,
            onSave = { t ->
                renaming = null
                item.id?.let { vm.renameConversation(it, t) }
            },
            onDismiss = { renaming = null },
        )
    }
    confirming?.let { (item, impact) ->
        DeleteConversationDialog(
            item.title, impact,
            onConfirm = {
                confirming = null
                item.id?.let(vm::deleteConversation)
            },
            onDismiss = { confirming = null },
        )
    }
    confirmingMany?.let { ids ->
        // 弹窗里要写几条任务会停、几条定时任务保留;打开时算一次就够
        val impacts = remember(ids) { ids.map(vm::deleteImpact) }
        DeleteManyConversationsDialog(
            count = ids.size,
            runningTasks = impacts.count { it.runningTask },
            schedules = impacts.sumOf { it.schedules },
            onConfirm = {
                confirmingMany = null
                selecting = false
                selected = emptySet()
                vm.deleteConversations(ids)
            },
            onDismiss = { confirmingMany = null },
        )
    }
}
