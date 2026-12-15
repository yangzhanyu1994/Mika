package com.wangzan101.mika.task

import com.wangzan101.mika.core.run.ManualControl
import kotlinx.coroutines.async
import com.wangzan101.mika.R
import com.wangzan101.mika.chat.WorkReply
import com.wangzan101.mika.i18n.tr
import com.wangzan101.mika.i18n.trPlural
import com.wangzan101.mika.core.uistate.IdleScroll
import com.wangzan101.mika.core.cap.web.PagePacing
import com.wangzan101.mika.core.uistate.PlacePace
import kotlin.random.Random
import com.wangzan101.mika.core.action.OutwardPacing
import com.wangzan101.mika.core.cap.phone.OperatingPace
import com.wangzan101.mika.core.usage.DeepSeekPriceCache
import com.wangzan101.mika.core.usage.DeepSeekRunCost
import com.wangzan101.mika.core.usage.RunUsageTally
import com.wangzan101.mika.core.shell.AccessibilityRepair
import com.wangzan101.mika.core.shell.HelperRestart
import com.wangzan101.mika.ui.StatusCopy
import com.wangzan101.mika.core.cap.sandbox.SandboxStatus
import com.wangzan101.mika.cap.sandbox.SandboxState
import com.wangzan101.mika.cap.sandbox.AndroidSandbox
import com.wangzan101.mika.cap.sandbox.SandboxDirs
import com.wangzan101.mika.chat.SharedFile
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.IBinder
import android.os.RemoteException
import android.os.SystemClock
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import com.wangzan101.mika.BuildConfig
import com.wangzan101.mika.cap.phone.a11y.AndroidScreen
import com.wangzan101.mika.cap.phone.a11y.AppCopyReader
import com.wangzan101.mika.cap.phone.a11y.CalendarBulkWriter
import com.wangzan101.mika.cap.phone.a11y.LazyPhoneScreen
import com.wangzan101.mika.cap.phone.a11y.ScreenAccessibility
import com.wangzan101.mika.cap.phone.a11y.PhoneUnavailable
import com.wangzan101.mika.cap.phone.PhoneServices
import com.wangzan101.mika.cap.phone.setup.RootShell
import com.wangzan101.mika.cap.root.RootCommands
import com.wangzan101.mika.cap.phone.a11y.launchableApps
import com.wangzan101.mika.confirm.ConfirmationNotifier
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.core.action.ConfirmChoice
import com.wangzan101.mika.core.agent.AgentLoop
import com.wangzan101.mika.core.agent.SystemPrompt
import com.wangzan101.mika.core.prompt.PersonaPrompt
import com.wangzan101.mika.core.record.Redactor
import com.wangzan101.mika.core.agent.FailKind
import com.wangzan101.mika.core.agent.ModelRouter
import com.wangzan101.mika.core.memory.MemoryCapturePolicy
import com.wangzan101.mika.core.memory.MemoryStore
import com.wangzan101.mika.core.memory.TaskMemoryRecorder
import com.wangzan101.mika.core.memory.UserUtterances
import com.wangzan101.mika.core.model.ChatModel
import com.wangzan101.mika.core.model.ModelSession
import com.wangzan101.mika.core.skills.SkillDrafter
import com.wangzan101.mika.chat.ConversationStore
import com.wangzan101.mika.memory.MemoryRuntime
import com.wangzan101.mika.settings.MemorySwitches
import com.wangzan101.mika.settings.ProviderStore
import com.wangzan101.mika.core.model.ModelRole
import com.wangzan101.mika.core.record.ConversationTokens
import com.wangzan101.mika.core.record.RunEvent
import com.wangzan101.mika.core.replay.RouteMatcher
import com.wangzan101.mika.core.replay.RouteRecorder
import com.wangzan101.mika.replay.FileRouteStore
import com.wangzan101.mika.core.agent.JudgedOutcome
import com.wangzan101.mika.core.agent.LearnGate
import com.wangzan101.mika.core.agent.OutcomeJudge
import com.wangzan101.mika.core.agent.StopSummary
import com.wangzan101.mika.core.assembly.knownTools
import com.wangzan101.mika.ui.ToolLabels
import com.wangzan101.mika.core.agent.RunOutcome
import com.wangzan101.mika.core.agent.GateReason
import com.wangzan101.mika.core.agent.RunProgress
import com.wangzan101.mika.core.agent.TaskState
import com.wangzan101.mika.core.agent.NoticeTurn
import com.wangzan101.mika.core.agent.Turn
import com.wangzan101.mika.core.run.RunId
import com.wangzan101.mika.core.run.ChannelPeer
import com.wangzan101.mika.core.run.RunSpec
import com.wangzan101.mika.core.run.RunProvenance
import com.wangzan101.mika.core.run.RunOrigin
import com.wangzan101.mika.core.child.ChildAgentRunner
import com.wangzan101.mika.core.run.RunInbox
import com.wangzan101.mika.core.run.RunInput
import com.wangzan101.mika.core.run.InputReceipt
import com.wangzan101.mika.core.run.Delivery
import com.wangzan101.mika.core.knowledge.KnowledgeStore
import com.wangzan101.mika.core.knowledge.AppKnowledgeDrafter
import com.wangzan101.mika.core.knowledge.GuideCatalog
import com.wangzan101.mika.core.record.RunSink
import com.wangzan101.mika.core.resource.ResourceScope
import com.wangzan101.mika.core.tool.HandBack
import com.wangzan101.mika.core.tool.ToolDispatcher
import com.wangzan101.mika.core.vision.VisionService
import com.wangzan101.mika.cap.phone.display.AgentDisplay
import com.wangzan101.mika.cap.phone.display.LazyAgentDisplay
import com.wangzan101.mika.cap.phone.display.PipInput
import com.wangzan101.mika.record.RunHandle
import com.wangzan101.mika.record.RunStore
import com.wangzan101.mika.settings.FeatureFlags
import com.wangzan101.mika.settings.RunApproval
import com.wangzan101.mika.settings.Prerequisites
import com.wangzan101.mika.shell.IMikaShell
import com.wangzan101.mika.takeover.HandoverActivity
import com.wangzan101.mika.takeover.HandoverActivityCounter
import com.wangzan101.mika.takeover.Takeover
import com.wangzan101.mika.takeover.TakeoverPort
import com.wangzan101.mika.takeover.stoppedAt
import com.wangzan101.mika.vision.BitmapImageOps
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import com.wangzan101.mika.core.knowledge.ChannelFacts
import com.wangzan101.mika.core.miniapp.PageValues
import androidx.webkit.WebViewCompat
import com.wangzan101.mika.cap.web.LazyWebPort
import com.wangzan101.mika.cap.web.WebHandover
import com.wangzan101.mika.cap.web.WebSites
import com.wangzan101.mika.cap.web.WebStack
import com.wangzan101.mika.cap.web.KeptOrigin
import com.wangzan101.mika.cap.web.WebTab
import com.wangzan101.mika.browser.PageLoans
import com.wangzan101.mika.browser.UserBrowser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID
import com.wangzan101.mika.core.tool.ToolIndex
import com.wangzan101.mika.core.assembly.legacyNames
import com.wangzan101.mika.core.assembly.toolDispatcher
import com.wangzan101.mika.core.cap.web.WEB

/**
 * 浮层恢复声音的路由:只有真正把 App 交到用户手上的接管才处理;接管对象从任务开跑起就一直存在,
 * 不能仅凭非空提前返回。等待接管、网页接管或没有接管目标时都落到普通手机音频路径。
 */
internal fun restorePipSound(takeover: Takeover?, restorePhone: () -> Unit) {
    if (takeover?.unmute() != true) restorePhone()
}

/** 只有带 MCP 的触发任务才在此处刷新锁屏状态；普通任务仍走原来的手机门控。 */
internal inline fun deferTaskPhoneOpening(origin: RunOrigin, hasMcp: () -> Boolean, refreshLocked: () -> Boolean): Boolean =
    origin == RunOrigin.Trigger && hasMcp() && refreshLocked()

/** 预览与手动操作共用检查；短信隐私优先，取消不能误当成访问被拒。 */
internal suspend inline fun taskPhonePreviewAllowed(imagesPrivate: Boolean, checkAccess: () -> Unit): Boolean {
    if (imagesPrivate) return false
    return try {
        checkAccess()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: com.wangzan101.mika.core.access.AppAccessDenied) {
        false
    }
}

private val deepSeekPrices by lazy { DeepSeekPriceCache(ProviderStore.modelHttp) }

/**
 * 一个任务的全部状态:虚拟屏、循环、关卡、接管、静音、监视。[TaskService] 只管服务生命周期、意图分发与通知。
 * 本任务自己的流只在它是「显示中」的任务([service.taskState.shownRun])时同步写到服务对外的流;
 * 别的任务、或被新任务换下去的旧任务的写入只落在自己这份,不会盖掉显示中的那个。
 * [scope] 是服务的作用域:旁路协程挂在它下面,不随任务协程一起取消,由 [execute] 收尾时取消。
 * [slot] 决定它的通知编号与按钮请求码。
 */
class TaskRun(
    val conversationId: String,
    val goal: String,
    private val service: TaskService,
    private val scope: CoroutineScope,
    val slot: Int = 0,
) {
    internal var provenance = RunProvenance()
    /**
     * 创建(入队)时这个对话的持久代次,和运行账本里存的是同一份;收尾写回带上它,
     * 对话在收尾前被删了(代次已加一)的那一轮就写不回来。
     */
    @Volatile internal var conversationEpoch: Long = 0L
    internal var triggerWindowKey: String? = null
    internal var triggerActionGoal: String? = null
    /** 条件检查运行时用户写的条件原文;对话和通知显示它,不显示生成的检查目标 [goal]。 */
    internal var triggerCondition: String? = null
    internal var triggerThreadId: String? = null
    /** 小应用数据来源的 Run:只许写这个小应用(见 [com.wangzan101.mika.core.run.RunSpec.miniappScope]);别的为 null。 */
    internal var miniappScope: String? = null
    /** 为哪条数据来源跑(见 [com.wangzan101.mika.core.run.RunSpec.miniappFeed]);别的为 null。 */
    internal var miniappFeed: String? = null
    /** 小应用数据来源的 Run 给人看的那句(数据来源的名字);存对话轮次、显示任务标题用。 */
    internal var feedTitle: String? = null
    internal var mcpExternalId: String? = null
    internal var workflowAttemptId: String? = null
    internal var channelPeer: ChannelPeer? = null
    internal var channelMessageId: String? = null
    /** 主循环已经给出结局的时间；与结果实际发出之间的耗时用于定位渠道回传延迟。 */
    @Volatile internal var resultReadyAtMs = 0L
        private set
    internal val conditionCheck get() = triggerActionGoal != null
    internal fun shouldSendWechat(): Boolean = com.wangzan101.mika.core.wechat.shouldSendOwnerResult(
        provenance.origin, goal, conditionCheck,
        provenance.origin == RunOrigin.Trigger && TriggerRuntime.sendsWechat(service, triggerWindowKey),
    )
    @Volatile private var children: ChildAgentRunner? = null
    /** 这次任务连上的外部 MCP server;结束时关闭会话。 */
    @Volatile private var mcpConnections: com.wangzan101.mika.settings.McpConnections? = null

    /**
     * 这次任务接上的全部外部 MCP 端点,交给 toolDispatcher 的就这一份。别的来源(以后的扩展等)也提供这类端点时在这里拼上,
     * 不给 toolDispatcher 另加参数;各来源连上的都要归任务的 ResourceScope,收尾时一起关。
     */
    private fun mcpEndpoints(): List<com.wangzan101.mika.core.cap.mcp.McpConnection> = buildList {
        mcpConnections?.let { addAll(it.connections) }
    }
    /** 自己的一份;显示中时同步写到服务对外的那份。[show] 时整份抄过去。 */
    /** App 给的模型来源、评测钩子、屏幕画面的开关。 */
    private val env = TaskEnvironment.of(service)
    /** 这段对话对外的会话号:这次运行建的模型(主、轻量、看图,及核查、意图判断、停止交代等旁路)都用它。 */
    private val session = ModelSession.of(conversationId)
    /** App 给的手机服务(共用的 shell 连接、「去设置」提示)、记忆、经验路线、异常退出后的恢复。 */
    private val phoneServices = PhoneServices.of(service)
    private val memoryRuntime = MemoryRuntime.of(service)
    private val routeStore = FileRouteStore.shared(service)
    private val recovery = TaskRecovery.of(service)

    private inner class Mirrored<T>(initial: T, private val shown: MutableStateFlow<T>) {
        private val own = MutableStateFlow(initial)
        val flow: StateFlow<T> = own.asStateFlow()
        var value: T
            get() = own.value
            set(v) {
                synchronized(service.taskState.shownLock) {
                    own.value = v
                    if (service.taskState.shownRun === this@TaskRun) shown.value = v
                }
            }
        fun copyOut() { shown.value = own.value }
    }

    /** 静音等恢复记录按它分开,几个任务各记各的。 */
    val key: String = UUID.randomUUID().toString()
    private val inbox = RunInbox()

    private val _runId = Mirrored<String?>(null, service.taskState._runId)
    private val _sharedFiles = Mirrored<List<SharedFile>>(emptyList(), service.taskState._sharedFiles)
    private val _audios = Mirrored<List<com.wangzan101.mika.core.chat.GeneratedAudio>>(emptyList(), service.taskState._audios)
    private val _miniapps = Mirrored<List<com.wangzan101.mika.core.miniapp.MiniAppMark>>(emptyList(), service.taskState._miniapps)
    private val _state = Mirrored<TaskState>(TaskState.Running(0, TaskService.PREPARING), service.taskState._state)
    /** 同一状态带上对话编号,和 [_state] 一起写:界面据此只收屏上那个对话的状态。 */
    private val _tagged = Mirrored<Pair<String, TaskState>?>(conversationId to _state.value, service.taskState._shownTask)
    private val _takeoverStage = Mirrored(Takeover.Stage.None, service.taskState._takeoverStage)
    private val _frames = Mirrored<Bitmap?>(null, service.taskState._frames)
    private val _phoneFrames = MutableStateFlow<Bitmap?>(null)
    private val _activities = Mirrored<List<RunEvent.Activity>>(emptyList(), service.taskState._activities)
    /** 活动只追加;发布的是前 n 条的只读视图,每来一条不复制已有的。 */
    private val activityLog = ArrayList<RunEvent.Activity>()
    private fun logView(n: Int): List<RunEvent.Activity> = object : AbstractList<RunEvent.Activity>() {
        override val size = n
        override fun get(index: Int): RunEvent.Activity = synchronized(activityLog) { activityLog[index] }
    }
    private val _steers = Mirrored<List<SteerNote>>(emptyList(), service.taskState._steers)
    private val _displayId = Mirrored(-1, env.agentDisplayId)
    /** 小窗直接操作的口子:屏建好才有,释放时清空。 */
    private val pipControl = ManualControl { (pipInput.value as? PipInputImpl)?.cancelActiveTouch() }
    private val _pipInput = Mirrored<PipInput?>(null, service.taskState._pipInput)
    /** 虚拟屏上打开过 App:画中画据此才出来(只建了空屏、没打开过 App 时没有画面)。 */
    private val _appShown = Mirrored(false, env.agentAppShown)
    /** 正在用内置浏览器:画中画改显示网页画面。 */
    private val _webOpen = Mirrored(false, env.webScreenOpen)

    val state: StateFlow<TaskState> = _state.flow
    val runId: StateFlow<String?> = _runId.flow
    /** 本任务导出的文件;结束时随这一轮存进对话。 */
    val sharedFiles: StateFlow<List<SharedFile>> = _sharedFiles.flow
    /** 本任务生成并留在工作区里的音频;结束时随这一轮存进对话。 */
    val audios: StateFlow<List<com.wangzan101.mika.core.chat.GeneratedAudio>> = _audios.flow
    /** 本任务建好或写入的小应用标记;结束时随这一轮存进对话。 */
    val miniapps: StateFlow<List<com.wangzan101.mika.core.miniapp.MiniAppMark>> = _miniapps.flow
    val takeoverStage: StateFlow<Takeover.Stage> = _takeoverStage.flow
    val frames: StateFlow<Bitmap?> = _frames.flow
    /** 个人助手的缩略图只收本任务获准展示的手机画面。 */
    val phoneFrames: StateFlow<Bitmap?> = _phoneFrames.asStateFlow()
    /** 本任务到此刻的活动(实际做过的事);悬浮胶囊的卡片按任务取,不只看显示中的那个。 */
    val activities: StateFlow<List<RunEvent.Activity>> = _activities.flow
    /** 本任务的虚拟屏编号;屏到用到系统命令、事件工具或第一次打开 App 时才建,之前和释放之后为 -1。 */
    val displayId: StateFlow<Int> = _displayId.flow
    /** 本任务小窗的直接操作口;屏建好才有,释放后回到 null。 */
    val pipInput: StateFlow<PipInput?> = _pipInput.flow
    /** 此刻在用内置浏览器(工具的界面是网页);没用、任务结束后为 false。 */
    val webOpen: StateFlow<Boolean> = _webOpen.flow
    /** 本任务进行中插的话和它们的去向;悬浮胶囊的对话卡片按任务取。 */
    val steers: StateFlow<List<SteerNote>> = _steers.flow
    // 带对话编号的那份先写:收不带编号的状态时读到的编号就已经是这个任务的(界面据此不把别的对话的状态接到屏上)
    private val mirrored = listOf(_runId, _sharedFiles, _audios, _miniapps, _tagged, _state, _takeoverStage, _frames, _displayId, _pipInput, _appShown, _webOpen, _activities, _steers)

    private fun setState(s: TaskState) = synchronized(service.taskState.shownLock) {
        _tagged.value = conversationId to s
        _state.value = s
    }

    /** 让界面显示这个任务:成为显示中的任务,并把自己的各项抄到服务对外的流。 */
    fun show() = synchronized(service.taskState.shownLock) {
        service.taskState.shownRun = this
        mirrored.forEach { it.copyOut() }
    }

    /** 跑 [execute] 的协程,由服务启动后填上。 */
    @Volatile var job: Job? = null
        internal set(v) {
            field = v
            if (cancelRequested) v?.cancel()
        }
    @Volatile private var cancelRequested = false
    /** 用户点了停止:还没交给模型的插话一起作废,不当成下一件事。 */
    @Volatile private var stopPressed = false
    @Volatile private var loop: AgentLoop? = null
    val activeAsk: Delivery.Ask? get() = loop?.activeAsk
    @Volatile private var gate: TaskGate? = null
    @Volatile var takeover: Takeover? = null
        private set
    @Volatile var muteFailedFor: String? = null
        private set
    @Volatile private var awake: KeepAwake? = null
    /**
     * 收尾时还有任务排着:先替接班的拿一份屏幕锁再放开自己的,服务收尾时交给放出来的那个,它开跑拿上自己那份后放开;
     * 没人接班、或没跑起来就结束了,由服务放开。否则这里一放开,屏幕若已过了系统的熄屏时间就当场熄掉,
     * 接班的拿锁点不亮屏幕,一开跑就停在等解锁。重复放开不会多算(见 [SharedWakeLock])。
     */
    @Volatile internal var wakeHandoff: WakeLockPort? = null
    /** shell 进程没了,虚拟屏和上面的 App 一起没了;任务没法接着做。 */
    @Volatile var shellDied = false
        internal set
    /** 已接上的手机侧;浮层恢复声音据此找到当前目标 App,收尾时清空。 */
    @Volatile private var phone: PhoneSide? = null
    /** 发布与收尾互斥;[ended] 之后不再写状态,迟到的发布不能盖掉终态或重新拿锁。 */
    private val publishLock = Any()
    private var ended = false

    fun cancel() {
        stopPressed = true
        children?.cancelAll(RunId(key))
        val running = loop
        val t = takeover
        when {
            t != null -> scope.launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    t.cancel()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "task stopped but takeover cleanup failed", e)
                }
            }
            running != null -> inbox.cancel()
            else -> {
                // 刚从队里放出来、协程还没挂上时点的取消:挂上时立即取消
                cancelRequested = true
                job?.cancel()
            }
        }
    }

    fun resume() {
        val g = gate ?: return
        val wasOnPage = g.userOnPagePending
        val wasMovedAway = g.movedAwayPending
        g.resume()
        // 用户在页面上操作的那种暂停:循环可能还没走到关卡(还在想),按它此刻的状态重新显示,不再写着暂停
        if (wasOnPage) loop?.state?.value?.takeIf { it is TaskState.Running }?.let(::publish)
        if (wasMovedAway) {
            scope.launch {
                val ok = try {
                    g.recoverMovedAway()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    false
                }
                if (ok) {
                    loop?.state?.value?.takeIf { it is TaskState.Running }?.let(::publish)
                } else {
                    val why = if (!g.isShellAvailable) TaskGate.SHELL_DOWN else TaskGate.MOVE_BACK_FAILED
                    publish(TaskState.Held(TaskGate.paused(why)))
                }
            }
        }
    }
    private suspend fun beginPipControl(session: ManualControl.Session, ready: suspend () -> Boolean): Boolean {
        if (!pipControl.begin(session = session)) return false
        return try {
            val accepted = pipControl.userInput(session) { withContext(Dispatchers.IO) { ready() } } == true
            if (accepted) loop?.state?.value?.let(::publish) else endPipControl(session)
            accepted
        } catch (e: CancellationException) {
            withContext(NonCancellable) { endPipControl(session) }
            throw e
        } catch (_: Exception) {
            endPipControl(session)
            false
        }
    }

    private suspend fun endPipControl(session: ManualControl.Session): Boolean {
        var released = false
        pipControl.end(session) { released = true; true }
        if (released) loop?.state?.value?.let(::publish)
        return released
    }

    private fun continueAfterPipControl(): kotlinx.coroutines.Deferred<Unit> {
        val session = pipControl.currentSession
        val waiting = takeover?.takeIf { it.stage.value == Takeover.Stage.Waiting }
        val waitKey = waiting?.waitKey
        return scope.async {
            if (session != null && endPipControl(session)) waiting?.handBack(waitKey)
        }
    }

    fun takeOver(waitKey: Int?) {
        takeover?.let { t -> scope.launch {
            if (pipControl.state.value == ManualControl.State.Automatic) {
                pipControl.reconfigure {
                    pipControl.state.value == ManualControl.State.Automatic && t.handOver(waitKey)
                }
            }
        } }
    }
    fun handBack(waitKey: Int?) { takeover?.let { t -> scope.launch { t.handBack(waitKey) } } }
    fun finishedMyself(waitKey: Int?) { takeover?.let { t -> scope.launch { t.finishedMyself(waitKey) } } }
    fun skip(waitKey: Int?) { takeover?.let { t -> scope.launch { t.skip(waitKey) } } }
    fun putAside(waitKey: Int?) { takeover?.let { t -> scope.launch { t.putAside(waitKey) } } }

    /** 浮层上的一次性「恢复声音」;重复点击会重试真实恢复,没有手机侧或目标 App 时不动。 */
    fun unmute() {
        scope.launch(Dispatchers.IO) {
            restorePipSound(takeover) {
                val p = phone ?: return@restorePipSound
                val target = p.screen.target.value ?: return@restorePipSound
                if (!p.audio.unmute(target.packageName, copyUser(target.userId))) {
                    Log.w(TAG, "could not restore sound of ${target.packageName} from pip")
                }
            }
        }
    }

    /** 回答提问;已经不在等(超时后才答、已答过)时调 [tooLate] 告诉用户这条回答没用上。 */
    fun answer(text: String, tooLate: () -> Unit) {
        if (loop == null) return
        if (_state.value is TaskState.WaitingInput) scope.launch {
            if (inbox.send(RunInput.Answer(text)) != InputReceipt.Accepted) tooLate()
        }
        else tooLate()
    }

    /** 渠道已经核对过提问编号；仍由同一个收件箱回答，避免绕过运行生命周期。 */
    suspend fun answerFromChannel(text: String, askId: String): Boolean =
        inbox.send(RunInput.Answer(text, askId)) == InputReceipt.Accepted

    /** 新指令取代尚未回答的普通提问；旧任务按取消收尾，排队的新指令随后执行。 */
    fun cancelAsk(askId: String): Boolean = loop?.cancelInput(askId) == true

    /**
     * 同一对话在任务进行中的新原话，交给下一次模型步；准备阶段也会先排在 Inbox。
     * [messageId] 是界面给这句话的编号,界面据此标出它的去向(见 [SteerNote])。
     */
    fun steer(text: String, messageId: String = UUID.randomUUID().toString()) {
        synchronized(service.taskState.shownLock) {
            _steers.value = _steers.value + SteerNote(messageId, text, SteerState.Pending)
            // 收件箱收下了就马上告诉用户:模型此刻的请求已撤掉,下一步就带着这句话想(交给模型时再改成已加入)
            if (inbox.steer(messageId, text) == InputReceipt.Accepted) markSteers(setOf(messageId), SteerState.Received, from = SteerState.Pending)
            else {
                if (stopPressed) markSteers(setOf(messageId), SteerState.Cancelled)
                else {
                    markSteers(setOf(messageId), SteerState.Next)
                    service.deferMessage(conversationId, text, messageId)
                }
            }
        }
    }

    /** 远程追加只归当前任务;与状态发布互斥,收件箱再原子核对是否已经结束/取消。 */
    fun steerRemote(text: String): String? = synchronized(publishLock) delivery@{
        if (ended || stopPressed || mcpExternalId == null || _state.value !is TaskState.Running) return@delivery null
        if (loop?.state?.value?.let { it !is TaskState.Running } == true) return@delivery null
        val id = UUID.randomUUID().toString()
        synchronized(service.taskState.shownLock) {
            // 先记消息,再唤醒模型;消费事件可能紧跟着发生,不能把 Joined 改回 Received。
            _steers.value = _steers.value + SteerNote(id, text, SteerState.Received, remote = true)
            if (inbox.steerCurrent(id, text) != InputReceipt.Accepted) {
                _steers.value = _steers.value.filterNot { it.id == id }
                return@delivery null
            }
            id
        }
    }

    /** 撤回手机上插的、模型还没取走的那句;已取走、已收尾或是电脑追加的(收件箱拒绝)返回 false,去向不变。 */
    fun withdrawSteer(messageId: String): Boolean = synchronized(service.taskState.shownLock) {
        if (!inbox.withdrawSteer(messageId)) return@synchronized false
        markSteers(setOf(messageId), SteerState.Withdrawn)
        true
    }

    /** 手机插话可转下一任务;远程插话只能用于当前任务,未消费的一律作废,不改变来源和权限。 */
    fun handoffUnconsumed(cancelled: Boolean = stopPressed) {
        val left = inbox.handoffUnconsumed()
        val (discard, next) = left.partition { cancelled || it.currentTaskOnly }
        markSteers(discard.map { it.messageId }.toSet(), SteerState.Cancelled)
        markSteers(next.map { it.messageId }.toSet(), SteerState.Next)
        next.forEach { service.deferMessage(conversationId, it.text, it.messageId) }
    }

    /** 已交给这个任务的插话,随这一轮存进对话。 */
    /** 这次任务真的用过的能力组(手机、网页、沙箱);记进这一轮,下一轮开局预先展开。 */
    @Volatile var usedGroups: List<String> = emptyList()
        private set

    fun joinedSteers(): List<String> = joined().map { it.text }

    /** 和 [joinedSteers] 一一对应:每句插话打断的那段回复,没打断的是空串。 */
    fun joinedInterrupted(): List<String> = joined().map { it.interrupted.orEmpty() }

    /** 和 [joinedSteers] 一一对应:每句插话交给模型之前已经说完的那段回复,没有的是空串。 */
    fun joinedFinished(): List<String> = joined().map { it.finished.orEmpty() }

    private fun joined() = _steers.value.filter { it.state == SteerState.Joined }

    /** 插话撤掉的那段回复,等这一批插话里第一句交给模型时挂到它上面。 */
    private val steerJoin = SteerJoin()

    private fun joinSteer(id: String) {
        synchronized(service.taskState.shownLock) { _steers.value = steerJoin.joined(_steers.value, id) }
    }

    /** 把 [ids] 这几句改成 [to];给了 [from] 时只改还在那个状态的(收下和交给模型可能先后颠倒,不往回改)。 */
    private fun markSteers(ids: Set<String>, to: SteerState, from: SteerState? = null) {
        if (ids.isEmpty()) return
        synchronized(service.taskState.shownLock) {
            _steers.value = _steers.value.map { if (it.id in ids && (from == null || it.state == from)) it.copy(state = to) else it }
        }
    }

    private val _conversationUsage = MutableStateFlow(ConversationTokens(0L, 0, 0))
    internal val conversationUsage = _conversationUsage.asStateFlow()

    /** 运行事件里界面要跟的两样:实际做过的事,和插话已交给模型。 */
    private val liveEvents = object : RunSink {
        override fun event(e: RunEvent) {
            when {
                e is RunEvent.Activity -> synchronized(service.taskState.shownLock) {
                    val n = synchronized(activityLog) { activityLog += e; activityLog.size }
                    _activities.value = logView(n)
                }
                e is RunEvent.State && e.name == "reply_interrupted" -> steerJoin.interrupted(e.detail)
                e is RunEvent.State && e.name == "reply_finished_before_steer" -> steerJoin.finished(e.detail)
                e is RunEvent.State && e.name == "steer_received" -> joinSteer(e.detail)
            }
        }
    }

    /** 通知和卡片的按钮都带着它所属的申报 [key];点在已经换掉的旧通知、旧卡片上不算数。 */
    fun confirm(choice: ConfirmChoice, key: Int?) {
        val running = loop
        val waiting = _state.value as? TaskState.WaitingConfirmation
        if (running != null && waiting != null && key == ConfirmationNotifier.requestKey(waiting)) {
            scope.launch { inbox.send(RunInput.Confirm(choice)) }
        }
    }

    /**
     * 任务的终态:[execute] 收尾之后才写,不经 [publish]。不论显示的是不是自己,都先把本次的运行编号记到
     * 自己对话名下([TaskService.endedRunIds]),界面收到结束状态时按对话取;显示中时也写 [TaskService.endedRunId]。
     */
    fun end(end: TaskState) = synchronized(service.taskState.shownLock) {
        service.taskState._endedRunIds.value = service.taskState._endedRunIds.value + (conversationId to _runId.value)
        if (service.taskState.shownRun === this) service.taskState._endedRunId.value = _runId.value
        setState(end)
    }

    /** 超出并行上限在排队;放出来开跑时 [dequeue]。 */
    fun queue(position: Int) { setState(TaskState.Held(GateReason.queued(trPlural(R.plurals.queue_ahead, position)))) }
    fun dequeue() { setState(TaskState.Running(0, TaskService.PREPARING)) }

    /** 本任务的沙箱:一个任务一份(导出额度按任务算),工作区是本对话的。 */
    private val sandbox by lazy { AndroidSandbox(service, SandboxState.get(service), onShared = ::addShared) }

    private val audioSettings by lazy { com.wangzan101.mika.settings.VoiceSettings.get(service) }

    /** 本任务的转写端口:用户选的是服务商转写模型或已下载本机离线 SenseVoice、且这是手机上开始的任务时才建。 */
    private val transcribePort by lazy {
        val choice = com.wangzan101.mika.voice.SpeechSettings.get(service).choice.value
        val supported = choice is com.wangzan101.mika.voice.SpeechChoice.Provider ||
            (choice is com.wangzan101.mika.voice.SpeechChoice.LocalSenseVoice &&
                com.wangzan101.mika.voice.LocalSpeechModels.isReady(service))
        if (!supported || provenance.origin != RunOrigin.Ui) null
        else com.wangzan101.mika.media.AndroidTranscribePort(service, conversationId, choice)
    }

    /** 把工作区里的一段音频复制成别的 App 可读的 content URI(分享用);越界、不是音频、太大时为 null。 */
    private suspend fun shareWorkspaceAudio(path: String): com.wangzan101.mika.media.ShareableFile? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val trimmed = path.trim()
        val prefix = com.wangzan101.mika.core.workspace.SandboxPaths.WORKSPACE + "/"
        if (!trimmed.startsWith(prefix)) return@withContext null
        val rel = trimmed.removePrefix(prefix)
        if (rel.isEmpty() || rel.split('/').any { it.isEmpty() || it == "." || it == ".." }) return@withContext null
        val dirs = com.wangzan101.mika.cap.sandbox.SandboxDirs(service)
        val bytes = dirs.tree.shared {
            dirs.gate.openRead(dirs.workspace(conversationId), rel).use { g ->
                if (g.size > 20L * 1024 * 1024) null else g.read(0, g.size.toInt())
            }
        } ?: return@withContext null
        val mime = android.webkit.MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(trimmed.substringAfterLast('.', "").lowercase())
            ?.takeIf { it.startsWith("audio/") } ?: "audio/wav"
        com.wangzan101.mika.media.AudioShareExporter(service).save(bytes, mime, trimmed.substringAfterLast('/'))
    }

    /**
     * 本任务的音频端口:用户配置并打开了声音模型、且这是手机上开始的任务时才建。
     * 定时、远程、子任务、条件检查没有它,音频工具也就不会发给模型。
     */
    private val audioPort by lazy {
        val state = audioSettings.state.value
        val choice = state.choice.takeUnless { state.useDoubao || state.useLocalTts }
        val app = service.application as com.wangzan101.mika.MikaApp
        val localReady = com.wangzan101.mika.voice.LocalTtsModels.isReady(app)
        if (!state.enabled || !state.hasModel(app.calls.settings.state.value.credentialsConfigured, localReady) ||
            provenance.origin != RunOrigin.Ui) null
        else audioSettings.capabilities()?.let { caps ->
            val voiceModel = when {
                state.useLocalTts -> app.localTtsReadout(caps)
                state.useDoubao -> app.doubaoReadout(caps)
                else -> choice?.let { app.providers.ttsModel(it, caps) }
            }
            voiceModel?.let { model ->
                val speed = if (state.useLocalTts) state.localTtsSpeed else choice?.speed ?: 1f
                com.wangzan101.mika.media.AndroidAudioPort(service, conversationId, model, caps, onSaved = ::addSavedAudio,
                    onGenerated = ::addAudio, defaultVoice = choice?.voice?.ifBlank { null }, defaultSpeed = speed,
                    onSpeak = { response -> app.voicePlayer.play(response.bytes, response.mime) })
            }
        }
    }

    /** 沙箱导出了一个文件(share_file 或 `mika share`)。 */
    fun addShared(f: SharedFile) = synchronized(service.taskState.shownLock) { _sharedFiles.value = _sharedFiles.value + f }

    /** 音频能力生成了一段音频(写进工作区时由端口回调)。 */
    fun addAudio(a: com.wangzan101.mika.core.chat.GeneratedAudio) = synchronized(service.taskState.shownLock) {
        _audios.value = _audios.value + a
    }

    /** 小应用能力新建或写入一条数据后记上标记,结束时随这一轮存进对话。 */
    fun addMiniApp(m: com.wangzan101.mika.core.miniapp.MiniAppMark) = synchronized(service.taskState.shownLock) {
        _miniapps.value = (_miniapps.value.filterNot { it.id == m.id } + m)
    }

    /** 音频能力把一段音频存进了音乐库:当作这一轮导出的文件,聊天里出现卡片。 */
    fun addSavedAudio(s: com.wangzan101.mika.core.model.SavedAudio) {
        addShared(SharedFile(s.savedAs.substringAfterLast('/'), s.bytes, s.savedAs, s.uri))
    }

    fun clearTakeoverStage() { _takeoverStage.value = Takeover.Stage.None }

    /** 此刻要显示的状态;已收尾时为空,不再重画通知。 */
    fun shownState(): TaskState? = synchronized(publishLock) { if (ended) null else _state.value }

    /** 因模型失败、主模型在它那家还没测试通过时,提示去那家「重新测试」(见 [RetestHint])。测试换了主模型时不看设置里的配置。 */
    private fun withRetestHint(end: TaskState): TaskState {
        if (end !is TaskState.Failed || env.modelFactory !== TaskEnvironment.defaultModelFactory) return end
        return RetestHint.apply(end, ProviderStore.get(service).untestedMainProvider()) { tr(R.string.fail_model_untested, it) }
    }

    private suspend fun openRunRecord(
        onStore: (RunStore) -> Unit,
        onRecord: (RunHandle) -> Unit,
    ): RunHandle? = withContext(Dispatchers.IO) {
        runCatching {
            val runs = RunStore(service).also(onStore)
            val opened = runs.open(goal)
            onRecord(opened)
            _runId.value = opened.runId
            service.rememberRecord(this@TaskRun, opened.runId)
            mcpExternalId?.let { ext ->
                (service.application as? MikaApp)?.remoteTasks?.rememberRun(ext, opened.runId)
            }
            opened
        }.onFailure { Log.w(TAG, "run record unavailable, running without it", it) }.getOrNull()
    }

    // Keep this interface conversion outside the large suspend method's register flow.
    private fun recordSink(record: RunHandle?): RunSink = record ?: RunSink.NONE

    private suspend fun loadLaunchAppsCatalog(
        apps: List<Pair<String, String>>,
    ): List<com.wangzan101.mika.core.agent.AppLaunch.App> = withContext(Dispatchers.IO) {
        val copies = phoneServices.hub.shell.value?.let { s ->
            runCatching { AppCopyReader.read(s, apps) }.getOrNull()
        }.orEmpty()
        com.wangzan101.mika.core.agent.AppLaunchFiles(service.filesDir).load(
            apps,
            copies.map { Triple(it.packageName, it.userId, it.userName) },
        )
    }

    suspend fun execute(priorTurns: List<Turn>): TaskState {
        noticeTainted = NoticeTurn.tainted(priorTurns)
        phone = null
        return Execution().start(priorTurns)
    }

    /** 每轮独立的资源与状态。所有提前返回、异常和取消都走同一个收尾入口。 */
    private inner class Execution {
        // 手机一侧(内置助手、无障碍、虚拟屏)第一次 launch_app 时才接上:只用网页、沙箱的任务不需要它们
        private var connection: com.wangzan101.mika.cap.phone.shell.ShellBinding? = null
        private var smsLogin: com.wangzan101.mika.cap.phone.sms.AndroidSmsLogin? = null
        // 虚拟屏、网页显示等:建好当场归它,收尾时一起放掉;不经「建完再记到变量」,取消落在中间也不会漏
        private val resources = ResourceScope()
        private var watcher: DeviceStateWatcher? = null
        private var mute: AudioMute? = null
        // 模型标下的任务结束时各 App 的去留(在手机端口上);收尾时交给内置助手
        private var afterTask: com.wangzan101.mika.core.uistate.AfterTaskMarks? = null
        private var shellDeath: IBinder.DeathRecipient? = null
        private var shellBinder: IBinder? = null
        private val traces = (service.application as MikaApp).detailedTraces
        private val traceTicket = traces.ticket()
        private var record: RunHandle? = null
        private var runStore: RunStore? = null
        // 整个运行共用一份已报告 Token 预算；子任务沿用协程上下文里的这份，不另开额度。
        private val tokenBudget = if (conditionCheck) null else FeatureFlags.get(service).taskTokenBudget()
        private val tally = RunUsageTally(tokenBudget, deepSeekCost =
            if (FeatureFlags.get(service).showTaskCost()) DeepSeekRunCost() else null) { usage, attempts ->
            _conversationUsage.update { total ->
                val used = usage?.let { it.inputTokens.toLong() + it.outputTokens } ?: 0L
                val unreported = if (usage == null) attempts.coerceAtLeast(1) else (attempts - 1).coerceAtLeast(0)
                ConversationTokens(total.tokens + used, total.turns + 1, total.missing + unreported)
            }
        }
        // 第一次打开网址时才建;没建过就不用关
        private var webStack: WebStack? = null
        // 当前界面(手机/网页)要看分发器;画中画的画面来源随它切换
        private var dispatcher: ToolDispatcher? = null
        private var mcpEvents: AutoCloseable? = null
        private var liveFeed: AutoCloseable? = null
        // 询问 / 自主:开工时取一份,开发者选项里换开关时跟着变;收尾时交还
        private val approvalControl = (service.application as MikaApp).approvalControl
        private var approval: RunApproval? = null
        // 任务期间的旁路协程(助手连接状态、静音与挪走监视、状态发布),任务结束一并取消
        private val side = CoroutineScope(
            scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]) +
                CoroutineExceptionHandler { _, e -> Log.w(TAG, "task side job failed", e) },
        )
        private var deferRelockForCompletion = false

        suspend fun start(priorTurns: List<Turn>): TaskState {
            sideScope = side
            return try {
                prepareSession(priorTurns)
            } finally {
                finalizeRun()
            }
        }

        private suspend fun prepareSession(priorTurns: List<Turn>): TaskState {
            // 用户在「干活时」关掉了常亮就不拿唤醒锁;开跑就按此刻的状态(准备中)拿上:
            // 开模型、读知识、选路线、判断意图这些第一步之前的准备和推理期间屏幕也不熄
            awake = if (FeatureFlags.get(service).keepScreenOn()) KeepAwake(service.wakeLock.lease(), side).also { it.onState(_state.value) } else null
            // 前一个任务替这个拿着的那份,自己的拿上了就放开
            wakeHandoff?.release()
            wakeHandoff = null
            val model = env.modelFactory(service, session) ?: return TaskState.Failed(tr(R.string.fail_no_main_model), FailKind.Environment)
            // 用户在浏览器页上对着一页问的:那一页借给这个任务当当前网页标签(见 PageLoans);开跑时页面还开着才借得到
            val pageLoan = if (provenance.origin == RunOrigin.Ui) withContext(Dispatchers.Main) { UserBrowser.existing()?.claim(conversationId, key) } else null
            val light = env.lightModelFactory(service, session)
            // 同一模型分成两个实例并不会更便宜或更快;禁止它给批量/收尾工具反而只会增加改派和逐步操作。
            // 这只跳过逐步分工,轻量角色仍可用于意图判断、标题和收尾等辅助调用。
            val routedLight = light?.takeIf {
                !ProviderStore.get(service).roles.value.sameModel(ModelRole.Main, ModelRole.Light)
            }
            val vision = env.visionModelFactory(service, session)?.let { VisionService(it, BitmapImageOps) }

            val (knowledge, skills) = withContext(Dispatchers.IO) {
                // 用户对某个 App/站点的补充放在私有目录 personal/apps、personal/sites 下
                val userNotes = KnowledgeStore.loadNotes(File(service.filesDir, "personal"))
                // 自学的 App 知识里改名前写下的工具名换成现在的
                val learnedNotes = legacyNames().let { legacy -> memoryRuntime.appKnowledge().notes().mapValues { it.value.copy(text = legacy.rewrite(it.value.text)) } }
                KnowledgeStore(KnowledgeStore.loadBundled(), userNotes, learnedNotes) to GuideCatalog.loadBundled()
            }
            return setupSessionCapabilities(priorTurns, pageLoan, model, light, routedLight, vision, knowledge, skills)
        }

        /** 只装配端口与访问边界，延迟到手机端口首次使用时才占座、连接和创建显示。 */
        private inner class PhoneSession(private val skills: GuideCatalog) {
            private val appAccess = (service.application as MikaApp).appAccess
            val metrics = mainScreenMetrics()
            // 在 App 里操作的节奏(设置 › 任务运行);评测、真机验收按钩子覆盖
            val pace = env.evalHooks.operatingPace ?: FeatureFlags.get(service).operatingPace()
            // 助手是否连着;没接上手机之前当作连着(网页、沙箱的步骤不看它)
            val shellUp = MutableStateFlow(true)
            val states = DeviceStateWatcher(service) { id -> phone?.shell?.topTaskId(id) ?: -1 }.also { watcher = it }
            val phoneScreen = LazyPhoneScreen(metrics.widthPixels, metrics.heightPixels,
                listApps = { withContext(Dispatchers.IO) { launchableApps(service.packageManager, service.packageName) } },
                // 另一份用户里的 App 要问内置助手:助手已经连着才问,不为它去接
                appCopies = {
                    phoneServices.hub.shell.value?.let { s ->
                        withContext(Dispatchers.IO) { runCatching { AppCopyReader.read(s, launchableApps(service.packageManager, service.packageName)) }.getOrNull() }
                    }.orEmpty()
                },
                // shareWorkspaceAudio is always supplied to AndroidScreen, so this capability check stays lazy.
                canShareAudio = true,
                calendarBulkWriter = { events ->
                    withContext(Dispatchers.IO) { CalendarBulkWriter.insert(service, events) }
                },
            ) { connectPhone() }
            // 预览与工具共用同一个应用访问和短信隐私边界，窗口未变时可复用核对结果。
            val accessedPhone = com.wangzan101.mika.core.uistate.AppAccessScreenPort(
                phoneScreen, appAccess,
                packages = { phone?.screen?.accessPackages().orEmpty() },
                protectedUi = { appAccess.sensitiveUi }, ownPackage = service.packageName,
                windowToken = { ScreenAccessibility.windowGeneration() },
            )
            val privatePhone = com.wangzan101.mika.core.cap.phone.sms.SmsPrivateScreen(accessedPhone)

            private suspend fun previewAllowed(): Boolean =
                taskPhonePreviewAllowed(privatePhone.imagesPrivate) { accessedPhone.checkAppAccess() }

            /** 第一次接手机前取一个手机座位(座位一直留到任务收尾,由 [TaskCenter] 收尾时放)。 */
            private suspend fun takePhoneSeat() {
                val before = _state.value
                var waiting: TaskState? = null
                service.seats.take(key) { holders ->
                    val holderConv = holders.firstOrNull()?.let { service.center.byKey(it) }?.conversationId
                    val title = holderConv?.let { ConversationStore.shared(service).title(it) }
                    val held = TaskState.Held(GateReason.waitingSeat(seatWaitCopy(title), holderConv))
                    waiting = held
                    publish(held)
                }
                if (waiting != null && _state.value == waiting) publish(before)
            }

            /** 接上手机:连内置助手、等无障碍、备好(到第一次 launch_app 才建的)虚拟屏;缺一样就报 phone_unavailable。 */
            private suspend fun connectPhone(): AndroidScreen {
                // 版本要求只属于手机操作;旧系统仍可聊天、使用网页和沙箱,也不应被引导去配对不支持的助手。
                if (Build.VERSION.SDK_INT < Prerequisites.MIN_SDK) throw PhoneUnavailable(TaskService.TOO_OLD)
                takePhoneSeat()
                val conn = connection ?: phoneServices.sharedShell.acquire().also { connection = it }
                val shell = withTimeoutOrNull(SHELL_WAIT_MS) { conn.shell.filterNotNull().first() }
                    ?: run {
                        phoneServices.setupPrompt.request()
                        // 只用 USB 命令起过的助手停了:照实说要再运行命令,不让人去找无线调试
                        throw PhoneUnavailable(
                            when (phoneServices.shellControl.restart) {
                                HelperRestart.UsbCommand, HelperRestart.LocalPort -> NO_PHONE_HELPER_USB
                                HelperRestart.Shizuku -> NO_PHONE_HELPER_SHIZUKU
                                HelperRestart.Wireless, HelperRestart.None -> NO_PHONE_HELPER
                            },
                        )
                    }
                // 服务卡在「开着却没运行」、正在自动重启时多等一会儿,修好了接着做,放弃了照常报错
                val a11y = AccessibilityRepair.awaitService(ScreenAccessibility.instance, phoneServices.recovery.accessibilityRepair.phase, A11Y_WAIT_MS)
                    ?: throw PhoneUnavailable(StatusCopy.accessibilityUnavailable(phoneServices.recovery.accessibility.value.enabled))
                recovery.beginRun(shell, key)
                if (FeatureFlags.get(service).animationsOffInTasks()) recovery.holdAnimations(shell)
                // 只有用过手机的任务才跟着 shell 的死活:shell 没了,虚拟屏和上面的 App 一起没了
                shellDeath = IBinder.DeathRecipient {
                    shellDied = true
                    val running = loop
                    if (running != null) running.cancel() else job?.cancel()
                }.also {
                    try {
                        shell.asBinder().linkToDeath(it, 0)
                    } catch (_: RemoteException) {
                        throw PhoneUnavailable(NO_PHONE_HELPER)
                    }
                }
                shellBinder = shell.asBinder()
                side.launch { conn.shell.map { it != null }.collect { shellUp.value = it } }
                val agentDisplay = LazyAgentDisplay(metrics.widthPixels, metrics.heightPixels) {
                    prepareDisplay(shell)
                }
                val audio = recovery.audioMute(shell, key).also { mute = it }
                val muter = appMuter(shell, audio)
                // 占用登记里的名字:另一份用户里的那份单独占,和本来那份互不挡;占着的任务还在不在用它,问内置助手
                fun claimKey(pkg: String, user: Int?) = if (user == null) pkg else "$pkg@$user"
                fun stillUsed(pkg: String, user: Int?): () -> Boolean = {
                    runCatching { if (user == null) shell.displayOfPackage(pkg) else shell.displayOfPackageInUser(pkg, user) }.getOrDefault(-1) >= 0
                }
                val screen = resources.acquire(kotlin.coroutines.EmptyCoroutineContext, AndroidScreen::close) {
                    AndroidScreen(
                        a11y, shell, agentDisplay, { recovery.markClipHeld(it) },
                        clipLock = service.clipLock, checkOtherTasks = true,
                        reserve = { pkg -> service.reservePackage(pkg, key, stillUsed(pkg, null)) },
                        reserveCopy = { pkg, user -> service.reservePackage(claimKey(pkg, user), key, stillUsed(pkg, user)) },
                        appFree = { pkg, user -> service.packageFree(claimKey(pkg, user), key, stillUsed(pkg, user)) },
                        // 模型要了等:等的时候界面写「等另一个任务用完某 App」(仍是在干活,不算要你处理),等完放回原来那句
                        awaitApp = { pkg, user, timeoutMs, free ->
                            waitingForApp(ConfirmationNotifier.appLabel(service, pkg)) { service.awaitPackage(claimKey(pkg, user), key, timeoutMs, free) }
                        },
                        clipSaved = { original, ours -> recovery.saveClip(original, ours) },
                        handedOver = { handoverRef?.handedOver == true },
                        // 打字一段一段出来;App 知识说限制浏览快慢的 App 打得更慢
                        typing = { pkg -> pace.typing(PlacePace.of(pkg?.let(skills::appPace))) },
                        // 启动前就静上,开头几秒也没声;启动被拒就还原
                        beforeOpen = muter::beforeOpen,
                        notOpened = muter::notOpened,
                        appAccess = appAccess,
                        shareAudioFile = { path -> shareWorkspaceAudio(path) },
                    )
                }
                val side0 = PhoneSide(shell, a11y, screen, agentDisplay, muter)
                phone = side0
                watchTarget(side0, states)
                return screen
            }

            private suspend fun acquireDisplay(shell: IMikaShell): AgentDisplay =
                resources.acquire(Dispatchers.IO, AgentDisplay::release) {
                    AgentDisplay(shell, metrics.widthPixels, metrics.heightPixels, metrics.densityDpi, service.getSystemService(DisplayManager::class.java))
                }

            private suspend fun prepareDisplay(shell: IMikaShell): AgentDisplay {
                return try {
                    acquireDisplay(shell)
                } catch (e: Exception) {
                    if (e is CancellationException || e !is IllegalStateException && e !is RemoteException) throw e
                    if (!service.otherRunHasDisplay(this@TaskRun)) throw e
                    // 外壳建不出第二块屏:本任务排在后面,等别的任务的屏都放掉再建
                    publish(TaskState.Held(GateReason.queued(WAITING_DISPLAY)))
                    while (service.otherRunHasDisplay(this@TaskRun)) delay(DISPLAY_RETRY_MS)
                    acquireDisplay(shell)
                }.also { bindPreview(shell, it) }
            }

            private suspend fun manualTargetReady(d: AgentDisplay): Boolean {
                states.refresh()
                return !stopPressed && job?.isActive == true && shellUp.value && !states.locked.value &&
                    !conditionCheck && _displayId.value == d.displayId && _frames.value != null &&
                    dispatcher?.surface != WEB && gate?.movedAwayPending != true &&
                    gate?.userOnPagePending != true && takeover?.stage?.value != Takeover.Stage.HandedOver &&
                    previewAllowed()
            }

            private fun bindPreview(shell: IMikaShell, d: AgentDisplay) {
                _displayId.value = d.displayId
                _pipInput.value = PipInputImpl(
                    shell, d, pipControl,
                    beginControlFn = { session -> beginPipControl(session) { manualTargetReady(d) && shell.topTaskId(d.displayId) >= 0 } },
                    endControlFn = this@TaskRun::continueAfterPipControl,
                    releaseControlFn = { session -> scope.launch { endPipControl(session) } },
                    targetReady = { manualTargetReady(d) },
                )
                side.launch {
                    combine(d.frames, _appShown.flow) { frame, shown -> frame to shown }.collect { (frame, shown) ->
                        if (dispatcher?.surface != WEB) {
                            val allowed = frame.takeIf { previewAllowed() }
                            if (dispatcher?.surface != WEB) {
                                _frames.value = allowed
                                _phoneFrames.value = allowed.takeIf { shown }
                            }
                        }
                    }
                }
                side.launch {
                    appAccess.state.collect {
                        if (dispatcher?.surface != WEB && !previewAllowed()) {
                            _frames.value = null
                            _phoneFrames.value = null
                        }
                    }
                }
            }
        }

        private fun prepareRunSpec(priorTurns: List<Turn>): RunSpec {
            val stepLimit = if (conditionCheck) null else FeatureFlags.get(service).taskStepLimit()
            val executionGoal = if (shouldSendWechat()) goal + "\n\n结果将由 Mika 程序在任务结束后发送到已绑定的微信。请只汇报实际结果，不要打开微信、网页或尝试自行发送，也不要声称已经发送。" else goal
            val runSource = if (provenance.origin == RunOrigin.Trigger) {
                provenance.copy(externalSchedule = TriggerRuntime.externalSchedule(service, triggerWindowKey))
            } else provenance
            return RunSpec(RunId(key), executionGoal, conversationId,
                priorTurns,
                runSource, if (conditionCheck) setOf("web", "sandbox") else null, readOnly = conditionCheck,
                stepBudget = stepLimit, tokenBudget = tokenBudget,
                miniappScope = miniappScope.takeIf { !conditionCheck },
                miniappFeed = miniappFeed.takeIf { !conditionCheck })
        }

        private suspend fun connectMcp() {
            // 外部 MCP server 只在主任务接;子任务/条件检查/评测不接,避免绕过父任务审批、影响评测可复现
            if (!conditionCheck) {
                // 连上的当场归 resources:收尾(含取消、失败、连到一半被停)关作用域时一起关,stdio server 的进程和沙箱租约跟着放掉
                mcpConnections = (service.application as MikaApp).mcpServers.connectionsFor(
                    resources,
                    com.wangzan101.mika.mcp.ConversationMcpResultStore(SandboxDirs(service), conversationId),
                    conversationId,
                    lazy = true,
                )
                // 连接失败、超过总时限没连上的只在任务卡片上提示一句,不打断任务;详情在设置页的健康状态里
                mcpConnections?.failures?.takeIf { it.isNotEmpty() }?.let { failures ->
                    val store = (service.application as MikaApp).mcpServers
                    val names = store.servers.value.associate { it.id to it.name }
                    (_state.value as? TaskState.Running)?.let {
                        publish(it.copy(note = tr(R.string.mcp_servers_run_failed, failures.joinToString(", ") { f -> names[f.first] ?: f.first })))
                    }
                }
            }
        }

        private suspend fun setupSessionCapabilities(
            priorTurns: List<Turn>,
            pageLoan: PageLoans.Loan<WebTab>?,
            model: ChatModel,
            light: ChatModel?,
            routedLight: ChatModel?,
            vision: VisionService?,
            knowledge: KnowledgeStore,
            skills: GuideCatalog,
        ): TaskState {
            val ports = PhoneSession(skills)
            val phoneScreen = ports.phoneScreen
            val states = ports.states
            afterTask = phoneScreen.afterTask
            val taskGate = createTaskGate(states, ports.shellUp) { record }
            gate = taskGate
            val registeredRecord = openRunRecord(onStore = { runStore = it }, onRecord = { record = it })
            val trace = record?.takeIf { traceTicket != null }?.let { run ->
                resources.acquire(Dispatchers.IO, traces.store::finish) { traces.start(traceTicket, run.runId) }
            }
            // 装了哪些 App:每个任务读一次,读不到就当没有;参考资料用
            val apps = try { phoneScreen.listApps() } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() }
            val speed = FeatureFlags.get(service).speedFlags()
            // 记忆与个人技能:进程内同一份;总开关关着就不给记忆(不检索、不注入、不提取、没有记忆工具)
            val switches = memoryRuntime.settings().switches.value.let { sw ->
                sw.copy(learnSkills = env.evalHooks.learnSkills ?: sw.learnSkills, autoRemember = env.evalHooks.rememberMemory ?: sw.autoRemember)
            }
            val (memory, taskMemory, profileSnapshot) = loadMemoryContext(switches)
            // 用户本次说的话:记忆的引文、按用户要求写下技能的引文都据此核对(只在内存里,任务开始清空)
            val utterances = UserUtterances()
            // 改名前沉淀的个人技能:里面的旧工具名载入时换成现在的
            // 插件技能取任务开始时的快照:任务中途启停插件,下一次任务才生效
            val catalog = GuideCatalog.withPersonal(
                skills, memoryRuntime.skills(), legacyNames()::rewrite,
                plugins = (service.application as MikaApp).plugins.skillsSnapshot(),
            )
            // 内置浏览器:每个任务自己的后台网页显示、标签池和脚本引擎,第一次打开网址时才建(只用手机的任务不建);
            // 系统里没有 WebView 时不提供网页工具
            val webInstalled = runCatching { WebViewCompat.getCurrentWebViewPackage(service) != null }.getOrDefault(false)
            if (conditionCheck && !webInstalled) return TaskState.Failed(tr(R.string.fail_no_web), FailKind.Environment)
            val web = createWebPort(webInstalled, ports.metrics, resources, side, pageLoan, phoneScreen, { webStack = it }, { dispatcher })
            // 这个对话里用户发来的屏幕(跟着对话存在工作区里)
            val userScreens = (service.application as MikaApp).userScreens.source(conversationId)
            // 人格只属于这个对话;条件检查是内部只读 JSON 检查,不继承人格。
            // 人格被删除时 get 返回 null,按无人格跑;界面另行提示。
            val persona = if (conditionCheck || !FeatureFlags.get(service).persona()) null else {
                val app = service.application as MikaApp
                app.conversations.persona(conversationId)?.personaId?.let(app.personas::get)
            }
            // 人格拼在身份、准则、通用规则之后;子任务和主任务用同一份。
            // 正文为空时没有可拼的层,也不记成「这一轮用了某个人格」。
            val personaLayer = persona?.let { PersonaPrompt.layer(it.name, it.prompt) }
            val basePrompt = SystemPrompt.withPersona(SystemPrompt.identity(), personaLayer)
            val personaLabel = if (personaLayer != null && persona != null) {
                Redactor.text("${persona.name} · v${persona.revision}")
            } else null
            val runSpec = prepareRunSpec(priorTurns)
            connectMcp()
            // 无人值守、脚本、MCP 和带通知的运行不能继承全局自主授权，运行中切换也不生效。
            val runApproval = approvalControl.start(alwaysAsk = runSpec.provenance.requiresApprovalChecks || noticeTainted).also { approval = it }
            // 插件:环境变量、工具规格、提示词钩子共用同一个脚本入口
            val pluginRunner = com.wangzan101.mika.plugin.PluginScriptRunner(
                envProvider = { com.wangzan101.mika.settings.EnvVarStore.get(service).all() })
            val pluginTools = (service.application as MikaApp).plugins.toolSpecs()
            val promptHook = com.wangzan101.mika.plugin.PluginPromptHook(
                (service.application as MikaApp).plugins, pluginRunner, { model.name },
                { com.wangzan101.mika.settings.EnvVarStore.get(service).all() })
            val miniApps = createMiniAppPort()
            val privatePhone = ports.privatePhone
            val pace = ports.pace
            val childRunner = if (provenance.origin == RunOrigin.Ui && web != null) {
                createChildRunner(privatePhone, model, vision, web, catalog, pace, sandbox, speed, miniApps, basePrompt, runApproval, promptHook, personaLabel).also { children = it }
            } else null
            // 自身端口:只给手机上、有用户的 UI 主任务;子任务、条件检查、定时、渠道、MCP 都没有。
            // 状态只读工具一直给;操作类工具等用户打开「允许 Mika 操作自己的界面」。
            val selfPort = if (provenance.origin == RunOrigin.Ui && !conditionCheck) {
                (service.application as? MikaApp)?.let { app -> com.wangzan101.mika.self.AndroidSelfPort(app, conversationId, key) }
            } else null
            val tools = createMainTools(MainToolsArgs(
                privatePhone = privatePhone, model = model, catalog = catalog, vision = vision,
                accessedPhone = ports.accessedPhone, speed = speed, memory = memory, taskMemory = taskMemory,
                utterances = utterances, web = web, pace = pace, sandbox = sandbox,
                runSpec = runSpec, userScreens = userScreens, childRunner = childRunner, selfPort = selfPort,
                pluginTools = pluginTools, pluginRunner = pluginRunner, miniApps = miniApps,
                onSmsLogin = { smsLogin = it },
            ))
            tools.manualControl = pipControl
            dispatcher = tools
            val observed = loadObserved()
            val miniAppIndex = loadMiniAppIndex(runSpec.miniappScope)
            val agent = createAgentLoop(AgentLoopArgs(
                model = model, light = light, routedLight = routedLight, tools = tools,
                basePrompt = basePrompt, promptHook = promptHook, phoneScreen = phoneScreen,
                taskGate = taskGate, dispatcherRef = { dispatcher }, knowledge = knowledge,
                deferPhoneOpening = {
                    deferTaskPhoneOpening(provenance.origin, { mcpEndpoints().isNotEmpty() }) {
                        states.refresh()
                        states.locked.value
                    }
                },
                trace = trace, registeredRecord = registeredRecord, apps = apps, web = web,
                runSpec = runSpec, runApproval = runApproval, observed = observed,
                miniAppIndex = miniAppIndex, speed = speed, routeStore = routeStore,
                catalog = catalog, memory = memory, profileSnapshot = profileSnapshot,
                userScreens = userScreens, personaLabel = personaLabel,
            ))
            loop = agent
            liveFeed = agent.events.subscribe(liveEvents)
            mcpExternalId?.let { mcpEvents = (service.application as MikaApp).remoteTasks.attach(it, agent.events) }
            kit = LearnKit(switches, memory, utterances, tools, agent, catalog, knowledge, model, light, runStore, agent.flags.replay, priorTurns)
            attachTakeover(side, tools, agent) { webStack }
            return runAgentCore(agent, runSpec)
        }

        private suspend fun runAgentCore(agent: AgentLoop, runSpec: RunSpec): TaskState {
            val end = withContext(tally) { agent.run(runSpec, inbox) }
            resultReadyAtMs = SystemClock.elapsedRealtime()
            usedGroups = agent.usedGroups.toList()
            val result = withRetestHint(end)
            deferRelockForCompletion = TaskEdgeLight.showsCompletion(result, conditionCheck)
            return result
        }

        private suspend fun finalizeRun() {
            if (resultReadyAtMs == 0L) resultReadyAtMs = SystemClock.elapsedRealtime()
            handoffUnconsumed()
            side.cancel()
            _frames.value = null
            _phoneFrames.value = null
            _webOpen.value = false
            synchronized(publishLock) { ended = true }
            if (awake != null && service.hasQueuedRuns()) wakeHandoff = service.wakeLock.lease().also { it.acquire() }
            awake?.close()
            awake = null
            shellDeath?.let { d -> runCatching { shellBinder?.unlinkToDeath(d, 0) } }
            loop = null
            children = null
            // 早点关:后面收尾要等屏和网页;resources 关时还会再关一次(只关一次,不重复)
            runCatching { mcpConnections?.close() }.onFailure { Log.w(TAG, "mcpConnections close failed", it) }
            mcpConnections = null
            runCatching { mcpEvents?.close() }.onFailure { Log.w(TAG, "mcpEvents close failed", it) }
            runCatching { liveFeed?.close() }.onFailure { Log.w(TAG, "liveFeed close failed", it) }
            approval?.let { runCatching { approvalControl.end(it) }.onFailure { e -> Log.w(TAG, "approval end failed", e) } }
            withContext(NonCancellable) { pipControl.close() }
            gate = null
            takeover = null
            handoverRef = null
            sideScope = null
            // 借来的页面还回浏览器页(在关掉网页这一套之前)
            withContext(Dispatchers.Main + NonCancellable) { runCatching { UserBrowser.existing()?.loans?.end(key) } }
            teardownIo(afterTask, record, runStore, tally, mute, connection, watcher, resources, smsLogin)
            phone = null
            // 屏释放后、对外报结束前清掉:界面看到任务结束时已经没有屏了
            _displayId.value = -1
            // 屏放了座位一起放(onEnded 里还会再放一次,重复放无害):防止两个任务同时收尾互等对方放座位
            service.seats.release(key)
            _pipInput.value = null
            _appShown.value = false
            if (connection != null) runCatching { phoneServices.sharedShell.release() }.onFailure { Log.w(TAG, "sharedShell release failed", it) }
            // A normal result publishes its completion light in TaskService before re-locking.
            if (!deferRelockForCompletion) {
                withContext(Dispatchers.Main + NonCancellable) {
                    runCatching { service.finishLocalUnlock(this@TaskRun) }.onFailure { Log.w(TAG, "finishLocalUnlock failed", it) }
                }
            }
        }
    }

    /** 创建解锁与用户接管门控（从 execute() 拆出以降低寄存器占用）。 */
    private fun createTaskGate(
        states: DeviceStateWatcher,
        shellUp: MutableStateFlow<Boolean>,
        recordRef: () -> RunHandle?,
    ): TaskGate {
        val app = service.application as MikaApp
        // 远程渠道各自声明能否解锁、各用当前绑定会话的独立授权；仍保留 Channel 来源及原有确认/接管规则。
        val unlockAuthorized = taskUnlockAuthorization(
            provenance.origin,
            channelPeer,
            localUnlockEnabled = { app.deviceAccess.settings.localEnabled },
            channelUnlock = app.channels::unlockCheck,
        )
        var lastUnlockDetail: String? = null
        return TaskGate(states.locked, shellUp,
            refreshLocked = states::refresh,
            unattendedUnlock = unlockAuthorized?.let { authorized ->
                {
                    val local = provenance.origin in setOf(RunOrigin.Ui, RunOrigin.Trigger) && app.deviceAccess.settings.localEnabled
                    // The local path must have accessibility available to restore the lock afterward.
                    if (local && ScreenAccessibility.instance.value == null) {
                        states.refresh()
                        lastUnlockDetail = com.wangzan101.mika.device.KeyguardDiagnostics.explainFailure("accessibility_unavailable")
                        "accessibility_unavailable"
                    } else if (local && !service.startLocalUnlockGuard()) {
                        states.refresh()
                        lastUnlockDetail = com.wangzan101.mika.device.KeyguardDiagnostics.explainFailure("notification_unavailable")
                        "notification_unavailable"
                    } else {
                        val result = try {
                            if (local) app.deviceAccess.access.unlockLocal(authorized) else app.deviceAccess.access.unlock(authorized)
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            // The system may complete injected input after cancellation.
                            if (local) service.notifyLocalRelockFailed()
                            throw e
                        } catch (e: Exception) {
                            if (local) service.notifyLocalRelockFailed()
                            throw e
                        }
                        if (local && result.performedUnlock) service.noteLocalUnlock()
                        states.refresh()
                        if (local && !result.performedUnlock) {
                            if (result.status == "unlocked") service.notifyLocalRelockFailed()
                            else service.clearLocalUnlockGuardIfSafe()
                        }
                        lastUnlockDetail = if (result.status != "unlocked") {
                            com.wangzan101.mika.device.KeyguardDiagnostics.explainFailure(
                                result.status,
                                result.storedKind,
                                result.detectedKind,
                                result.keyguardDiagnostics,
                            )
                        } else null
                        if (result.status != "unlocked") {
                            lastUnlockDetail?.let { detail ->
                                recordRef()?.event(RunEvent.State(System.currentTimeMillis(), "unlock_failed", "${result.status}: $detail"))
                            }
                        }
                        Log.i(TAG, "${provenance.origin} unlock finished: ${result.status} diag=${result.keyguardDiagnostics.joinToString()}")
                        result.status
                    }
                }
            },
            recoverUnlockFailure = {
                provenance.origin in setOf(RunOrigin.Ui, RunOrigin.Trigger) && app.deviceAccess.settings.localEnabled
            },
            onRecoveryFailure = { status -> service.notifyUnlockRecoveryNeeded(conversationId, status) },
            unlockFailureMessage = {
                tr(when {
                    provenance.origin == RunOrigin.Channel -> R.string.wechat_unlock_failed
                    provenance.origin in setOf(RunOrigin.Ui, RunOrigin.Trigger) && app.deviceAccess.settings.localEnabled -> R.string.device_local_unlock_failed
                    else -> R.string.trigger_unlock_failed
                })
            },
            unlockFailureDetail = { lastUnlockDetail },
        ) {
            val s = phone?.screen
            val t = s?.target?.value
            val moved = t != null && t.taskId >= 0 && moveBackToAgent(t.taskId)
            if (moved) true
            else if (s != null && t != null && t.packageName.isNotBlank()) {
                val relaunched = if (t.userId >= 0) s.openAppCopy(t.packageName, t.userId, cold = false)
                    else s.openApp(t.packageName, cold = false)
                relaunched is com.wangzan101.mika.core.uistate.ActionResult.Ok &&
                    relaunched.opened == null && relaunched.chooser == null
            } else false
        }
    }

    /** 创建内置浏览器端口并绑定用户借出标签页（从 execute() 拆出以降低寄存器占用）。 */
    private suspend fun createWebPort(
        webInstalled: Boolean,
        metrics: DisplayMetrics,
        resources: ResourceScope,
        side: CoroutineScope,
        pageLoan: PageLoans.Loan<WebTab>?,
        phoneScreen: LazyPhoneScreen,
        onWebStack: (WebStack) -> Unit,
        dispatcherRef: () -> ToolDispatcher?,
    ): LazyWebPort? {
        var localStack: WebStack? = null
        val web = if (!webInstalled) null else LazyWebPort {
            val stack = resources.acquire(Dispatchers.Main, WebStack::close) { WebStack.create(
                service, key, metrics.widthPixels, metrics.heightPixels, metrics.densityDpi,
                // 下载、上传走本对话的工作区:只是 App 私有目录里的文件夹,不要求沙箱已装好
                workspace = SandboxDirs(service).let { d -> WebStack.Workspace(d.workspace(conversationId), d.gate, d.tree) },
            ) }
            localStack = stack
            onWebStack(stack)
            // 模型用 web_keep_open 标过的那一页,任务结束时留在后台,记在这一轮名下(对话里那一轮下面显示、关了补一句)
            stack.keepOrigin = { KeptOrigin(conversationId, _runId.value, goal) }
            side.launch {
                // 网页界面时画中画显示网页显示的画面;换界面时先清掉上一边的画面;怎么显示见 WebPreview
                var last: String? = null
                while (true) {
                    delay(WEB_FRAME_MS)
                    val surface = dispatcherRef()?.surface
                    if (surface == WEB) _phoneFrames.value = null
                    if (surface != last) {
                        _frames.value = null
                        last = surface
                    }
                    // 当前标签是借来的那一页时它就在用户眼前,和接管中一样不放画面
                    val show = WebPreview.of(onWeb = surface == WEB, hasTab = stack.hasVisibleTab, handedOver = stack.handedOver || stack.onBorrowedTab)
                    when (show) {
                        WebPreview.Frames -> withContext(Dispatchers.IO) { stack.host.latestFrame() }?.let { _frames.value = it }
                        WebPreview.Hidden, WebPreview.NoPage -> _frames.value = null
                        WebPreview.Off -> Unit
                    }
                    _webOpen.value = show.open
                }
            }
            stack.screen
        }
        // 借来的页面:开局就建好网页这一套,把它当当前标签借进去;用户摸了它就暂停(此刻正在手机屏上操作时不算)
        if (pageLoan != null && web != null && web.prepare()) localStack?.let { stack ->
            withContext(Dispatchers.Main) {
                stack.borrowedTouches = { pageLoan.touches }
                UserBrowser.existing()?.loans?.bind(pageLoan, object : PageLoans.Borrower<WebTab> {
                    override fun take(tab: WebTab) = stack.borrow(tab)
                    override fun giveBack(tab: WebTab) = stack.giveBack(tab)
                    override fun swap(prev: WebTab, next: WebTab) = stack.swapBorrowed(prev, next)
                    override fun adopt(tab: WebTab) = stack.adopt(tab)
                    override fun touched() {
                        if (stack.onBorrowedTab && !(phoneScreen.acquired && dispatcherRef()?.surface != WEB)) userOnPage()
                    }
                })
            }
        }
        return web
    }

    /** 创建子智能体运行器（从 execute() 拆出以降低主协程与 lambda 寄存器占用）。 */
    private fun createChildRunner(
        privatePhone: com.wangzan101.mika.core.cap.phone.sms.SmsPrivateScreen,
        model: ChatModel,
        vision: VisionService?,
        web: LazyWebPort,
        catalog: GuideCatalog,
        pace: com.wangzan101.mika.core.cap.phone.OperatingPace,
        sandbox: AndroidSandbox,
        speed: com.wangzan101.mika.core.agent.SpeedFlags,
        miniApps: com.wangzan101.mika.core.miniapp.MiniAppPort?,
        basePrompt: String,
        runApproval: RunApproval,
        promptHook: com.wangzan101.mika.plugin.PluginPromptHook,
        personaLabel: String?,
    ): ChildAgentRunner = ChildAgentRunner(
        create = { childSpec ->
            val (childSearch, childFetch) = resolveWebSearchAndFetch()
            val childTools = toolDispatcher(privatePhone, model.capabilities.vision,
                vision = vision, imageOps = BitmapImageOps,
                deviceLocation = com.wangzan101.mika.location.AndroidDeviceLocation(service),
                clock = true,
                calendar = com.wangzan101.mika.calendar.AndroidCalendarToday(service),
                weather = com.wangzan101.mika.weather.AndroidWeather(com.wangzan101.mika.location.AndroidDeviceLocation(service)),
                web = web, webPacing = { PagePacing.human() }, webPlacePace = { PlacePace.of(catalog.sitePace(it)) },
                webIdleScroll = { IdleScroll(Random.Default) },
                appPacing = { pace.appPacing() }, appPace = { PlacePace.of(catalog.appPace(it)) }, appIdleScroll = { IdleScroll(Random.Default) },
                sandbox = sandbox, workspace = { conversationId }, runSpec = childSpec,
                conversationId = conversationId, inlineScreen = speed.inlineScreen,
                adaptiveVision = speed.adaptiveVision,
                webSearch = childSearch, webFetch = childFetch,
                miniapps = miniApps).also { it.manualControl = pipControl }
            AgentLoop(model, childTools, basePrompt, maxSteps = childSpec.stepBudget ?: AgentLoop.UNLIMITED_STEPS,
                // 子任务跟着询问 / 自主;询问时它也过关卡,子任务里花钱的一步一律不做
                confirmations = runApproval.gate(), approvals = runApproval, autonomous = runApproval.startedAutonomous,
                promptTransform = { promptHook.transform(it) },
                reviewFinalAnswer = false, flags = speed, outwardPacing = OutwardPacing.human(), personaLabel = personaLabel)
        },
        store = (service.application as MikaApp).childRuns,
        ownerAlive = { job?.isActive == true },
    )

    /** 读取本轮所需的记忆与画像快照（拆出 execute() 减少协程帧寄存器数量）。 */
    private suspend fun loadMemoryContext(
        switches: MemorySwitches,
    ): Triple<com.wangzan101.mika.core.memory.MemoryStore?, com.wangzan101.mika.core.memory.TaskMemoryStore?, List<com.wangzan101.mika.core.memory.ProfileEntry>> {
        val memory = if (switches.useMemory) withContext(Dispatchers.IO) { memoryRuntime.store() } else null
        val taskMemory = if (switches.useMemory && switches.rememberTasks) withContext(Dispatchers.IO) { memoryRuntime.taskMemory() } else null
        val profileSnapshot = if (switches.useMemory) withContext(Dispatchers.IO) {
            runCatching { memoryRuntime.profile().snapshot() }.onFailure { Log.w(TAG, "profile unavailable", it) }.getOrDefault(emptyList())
        } else emptyList()
        return Triple(memory, taskMemory, profileSnapshot)
    }

    private class MainToolsArgs(
        val privatePhone: com.wangzan101.mika.core.cap.phone.sms.SmsPrivateScreen,
        val model: ChatModel,
        val catalog: GuideCatalog,
        val vision: VisionService?,
        val accessedPhone: com.wangzan101.mika.core.uistate.AppAccessScreenPort,
        val speed: com.wangzan101.mika.core.agent.SpeedFlags,
        val memory: com.wangzan101.mika.core.memory.MemoryStore?,
        val taskMemory: com.wangzan101.mika.core.memory.TaskMemoryStore?,
        val utterances: UserUtterances,
        val web: LazyWebPort?,
        val pace: com.wangzan101.mika.core.cap.phone.OperatingPace,
        val sandbox: AndroidSandbox,
        val runSpec: RunSpec,
        val userScreens: com.wangzan101.mika.core.userscreen.UserScreenSource,
        val childRunner: ChildAgentRunner?,
        val selfPort: com.wangzan101.mika.self.AndroidSelfPort?,
        val pluginTools: List<com.wangzan101.mika.core.plugin.PluginToolSpec>,
        val pluginRunner: com.wangzan101.mika.plugin.PluginScriptRunner,
        val miniApps: com.wangzan101.mika.core.miniapp.MiniAppPort?,
        val onSmsLogin: (com.wangzan101.mika.cap.phone.sms.AndroidSmsLogin) -> Unit,
    )

    /** 组合网页搜索与直读抓取:保留外配抓取优先，否则按 Ollama 或内置直读兜底。 */
    private fun resolveWebSearchAndFetch(): Pair<com.wangzan101.mika.core.search.WebSearch?, com.wangzan101.mika.core.fetch.WebFetch> {
        val searchSettings = com.wangzan101.mika.settings.WebSearchSettings.get(service)
        val externalFetch = com.wangzan101.mika.settings.WebFetchSettings.get(service).service()
        val fetch = externalFetch?.let {
            com.wangzan101.mika.core.fetch.FallbackFetch(it, com.wangzan101.mika.core.search.DirectFetch())
        } ?: searchSettings.fetch()
        return searchSettings.service() to fetch
    }

    private fun createMainTools(a: MainToolsArgs): ToolDispatcher = run {
        val (resolvedSearch, resolvedFetch) = resolveWebSearchAndFetch()
        toolDispatcher(
        a.privatePhone, a.model.capabilities.vision, a.catalog, recordFrames = true,
        vision = a.vision,
        smsLogin = if (provenance.origin == RunOrigin.Ui && !conditionCheck && !a.runSpec.readOnly) {
            com.wangzan101.mika.cap.phone.sms.AndroidSmsLogin(
                service, phoneServices.smsLogin, (service.application as MikaApp).appAccess,
                a.accessedPhone, a.privatePhone,
            ) { phone?.screen }.also(a.onSmsLogin)
        } else null,
        phoneCalls = (service.application as MikaApp).callPort.takeIf {
            !conditionCheck && (service.application as MikaApp).calls.settings.state.value.enabled
        },
        phoneData = (service.application as MikaApp).phoneData.takeIf { !conditionCheck },
        deviceLocation = com.wangzan101.mika.location.AndroidDeviceLocation(service),
        clock = provenance.origin == RunOrigin.Ui,
        calendar = if (provenance.origin == RunOrigin.Ui && !conditionCheck)
            com.wangzan101.mika.calendar.AndroidCalendarToday(service) else null,
        weather = if (provenance.origin == RunOrigin.Ui && !conditionCheck)
            com.wangzan101.mika.weather.AndroidWeather(com.wangzan101.mika.location.AndroidDeviceLocation(service)) else null,
        selfConfig = if (FeatureFlags.get(service).selfConfig()) {
            com.wangzan101.mika.settings.SelfConfigImpl(FeatureFlags.get(service))
        } else null,
        stableRefs = a.speed.inlineScreen, inlineScreen = a.speed.inlineScreen,
        adaptiveVision = a.speed.adaptiveVision,
        deepLinks = a.speed.deepLinks, memory = a.memory, profile = if (a.memory != null) memoryRuntime.profile() else null,
        taskMemory = a.taskMemory,
        utterances = a.utterances, conversationId = conversationId,
        web = a.web,
        webPacing = { PagePacing.human() },
        webIdleScroll = { IdleScroll(Random.Default) },
        appPacing = { a.pace.appPacing() },
        appIdleScroll = { IdleScroll(Random.Default) },
        workspacePath = a.web?.let { { p: String -> a.sandbox.uploadCheck(conversationId, p) } },
        sandbox = a.sandbox, workspace = { conversationId },
        audio = audioPort,
        transcribe = transcribePort,
        audioSaveEnabled = audioSettings.state.value.saveEnabled,
        audioAskBeforeSave = audioSettings.state.value.askBeforeSave,
        audioSpeakTool = audioSettings.state.value.speakTool,
        deviceFiles = if (provenance.origin == RunOrigin.Ui && !conditionCheck && FeatureFlags.get(service).deviceFiles()) {
            AndroidDeviceFiles(phoneServices.hub, com.wangzan101.mika.cap.sandbox.SandboxDirs(service), a.sandbox,
                com.wangzan101.mika.settings.DeviceDirectoryStore.get(service), DeviceImportStore.get(service))
        } else null,
        onSandboxCommand = { sandboxNote(StatusCopy.sandboxCommand(it, sandboxOnline())) },
        onSandboxProgress = { sandboxNote(StatusCopy.sandboxProgress(it, sandboxOnline())) },
        onSandboxPreparing = { sandboxNote(StatusCopy.RUNTIME_PREPARING) },
        onSandboxScript = { sandboxNote(StatusCopy.sandboxScript(sandboxOnline())) },
        imageOps = BitmapImageOps, runSpec = a.runSpec,
        userScreens = a.userScreens,
        scheduleTrigger = if (provenance.origin == RunOrigin.Ui) { trigger -> TriggerRuntime.schedule(service, trigger) } else null,
        scheduleAdmin = if (provenance.origin == RunOrigin.Ui) LocalScheduleAdmin(service) else null,
        childHost = a.childRunner,
        personalSkills = memoryRuntime.skills(),
        runRecords = RunStore(service).reader(),
        notices = if (provenance.origin == RunOrigin.Ui && !conditionCheck && FeatureFlags.get(service).proactive()) {
            (service.application as MikaApp).proactive.noticeSource()
        } else null,
        otpSource = if (provenance.origin == RunOrigin.Ui && !conditionCheck) {
            (service.application as MikaApp).proactive.otpSource()
        } else null,
        mcpServers = mcpEndpoints(),
        webSearch = resolvedSearch,
        webFetch = resolvedFetch,
        skillFetch = com.wangzan101.mika.skills.SkillSources.fetch,
        root = phoneServices.shellManager.root.takeIf { !conditionCheck && it.commandsAllowed() }
            ?.let { r -> RootCommands(RootShell::su, r::commandsAllowed) { a1 -> if (a1 == null) r.suGone() else r.commandsDenied(a1) } },
        self = a.selfPort,
        selfOperate = a.selfPort?.takeIf { FeatureFlags.get(service).selfOperate() },
        pluginTools = a.pluginTools, pluginScriptRunner = a.pluginRunner,
        pluginArgsDir = java.io.File(service.cacheDir, "plugin-args"),
        miniapps = a.miniApps,
    )
    }

    private class AgentLoopArgs(
        val model: ChatModel,
        val light: ChatModel?,
        val routedLight: ChatModel?,
        val tools: ToolDispatcher,
        val basePrompt: String,
        val promptHook: com.wangzan101.mika.plugin.PluginPromptHook,
        val phoneScreen: LazyPhoneScreen,
        val taskGate: TaskGate,
        val dispatcherRef: () -> ToolDispatcher?,
        val deferPhoneOpening: () -> Boolean,
        val knowledge: KnowledgeStore,
        val trace: com.wangzan101.mika.core.trace.RunTrace?,
        val registeredRecord: RunHandle?,
        val apps: List<Pair<String, String>>,
        val web: LazyWebPort?,
        val runSpec: RunSpec,
        val runApproval: RunApproval,
        val observed: String?,
        val miniAppIndex: String?,
        val speed: com.wangzan101.mika.core.agent.SpeedFlags,
        val routeStore: com.wangzan101.mika.replay.FileRouteStore,
        val catalog: GuideCatalog,
        val memory: com.wangzan101.mika.core.memory.MemoryStore?,
        val profileSnapshot: List<com.wangzan101.mika.core.memory.ProfileEntry>,
        val userScreens: com.wangzan101.mika.core.userscreen.UserScreenSource,
        val personaLabel: String?,
    )

    private fun createAgentLoop(a: AgentLoopArgs): AgentLoop {
        val chainStore = ProviderStore.get(service)
        val (chainModels, chainFbTags) = if (env.modelFactory === TaskEnvironment.defaultModelFactory)
            chainStore.mainFallbackChain(session) else (emptyList<ChatModel>() to emptyList<String?>())
        val chainTags = listOf(chainStore.mainProviderTag()) + chainFbTags
        val resultStyle = if (provenance.origin == RunOrigin.Ui && !conditionCheck && workflowAttemptId == null)
            WORK_RESULT_STYLE else ""
        return AgentLoop(
            a.model, a.tools,
            a.basePrompt + USER_REPLY_STYLE + resultStyle +
                (if (mcpEndpoints().isNotEmpty()) MCP_LOOKUP_STYLE else ""),
            promptTransform = { a.promptHook.transform(it) },
            deferPhoneOpening = a.deferPhoneOpening,
            gate = { w ->
                if (a.phoneScreen.acquired && a.dispatcherRef()?.surface != WEB) phone?.screen?.let { awaitUserPick(it, a.taskGate, w) }
                if (a.taskGate.pass({ a.phoneScreen.acquired && a.dispatcherRef()?.surface != WEB }, w))
                    throw com.wangzan101.mika.core.gate.ScreenRecoveryRequired()
            },
            knowledge = a.knowledge,
            screenMaps = memoryRuntime.screenMaps(),
            sink = recordSink(a.registeredRecord),
            trace = a.trace,
            installedApps = { a.apps },
            appKinds = com.wangzan101.mika.cap.phone.SystemAppKinds(service),
            channelFacts = {
                val registry = WebSites.registry(service)
                ChannelFacts(
                    installed = a.apps.map { it.first }.toSet(),
                    loggedInSites = withContext(Dispatchers.IO) { registry.list().filter { it.loggedInByUser }.map { it.host }.toSet() },
                    webAvailable = a.web != null,
                    challengedSites = withContext(Dispatchers.IO) { registry.challengedSites() },
                )
            },
            maxSteps = env.evalHooks.maxSteps ?: a.runSpec.stepBudget ?: AgentLoop.UNLIMITED_STEPS,
            reviewFinalAnswer = false,
            inputTimeoutMs = TaskService.INPUT_TIMEOUT_MS,
            confirmations = a.runApproval.gate(),
            approvals = a.runApproval,
            autonomous = a.runApproval.startedAutonomous,
            observed = a.observed,
            miniapps = a.miniAppIndex,
            confirmTimeoutMs = TaskService.CONFIRM_TIMEOUT_MS,
            selfPackage = service.packageName,
            flags = a.speed,
            modelFallbacks = chainModels, modelChainTags = chainTags,
            router = a.routedLight?.let { ModelRouter(a.model, it) },
            intentJudge = if (provenance.origin == RunOrigin.Ui) a.light ?: a.model else null,
            routes = if (a.speed.replay) RouteMatcher(a.light ?: a.model, a.routeStore, a.knowledge) else null,
            skills = a.catalog,
            memory = a.memory,
            interaction = service.interaction(conversationId, channelPeer, key),
            profileSnapshot = a.profileSnapshot,
            streamReplies = true,
            userScreens = a.userScreens,
            outwardPacing = OutwardPacing.human(),
            personaLabel = a.personaLabel,
            launchApps = if (conditionCheck) null else ({ loadLaunchAppsCatalog(a.apps) }),
            launchPrefs = if (conditionCheck || provenance.origin != RunOrigin.Ui) null else com.wangzan101.mika.core.agent.AppLaunchFiles(service.filesDir),
        )
    }

    /** 构造本轮小应用端口；条件检查不需要。 */
    private fun createMiniAppPort(): com.wangzan101.mika.core.miniapp.MiniAppPort? = runCatching {
        val appsCap = com.wangzan101.mika.miniapp.MiniApps
        if (appsCap.toolsWanted(conditionCheck)) appsCap.get(service).taskPort(::addMiniApp) else null
    }.onFailure { Log.w(TAG, "mini apps unavailable for this task", it) }.getOrNull()

    /** 主动能力从通知里攒下、够格带进任务的那一段；仅用户手机发起的任务读取。 */
    private suspend fun loadObserved(): String? {
        if (provenance.origin != RunOrigin.Ui || conditionCheck || !FeatureFlags.get(service).proactive()) return null
        return try {
            (service.application as MikaApp).proactive.observedForTasks()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "could not read what was gathered from notifications: ${e.javaClass.simpleName}")
            null
        }
    }

    /** 挪回虚拟屏或主屏后等窗口出现，Agent 接下来读屏才读得到。 */
    private suspend fun moveTask(taskId: Int, to: Int): Boolean {
        val p = phone ?: return false
        val moved = withContext(Dispatchers.IO) { runCatching { p.shell.moveTask(taskId, to) }.getOrDefault(false) }
        if (moved && to == p.display.current?.displayId) p.screen.awaitContent()
        return moved
    }

    /** 挪回去的 App 原本就在虚拟屏上；没有屏就没有可挪回的。 */
    private suspend fun moveBackToAgent(taskId: Int): Boolean {
        val id = phone?.display?.current?.displayId ?: return false
        return moveTask(taskId, id)
    }

    /** 开局的小应用索引：拆出 execute() 以减少协程状态机跨越 IO 挂起点的寄存器压力。 */
    private suspend fun loadMiniAppIndex(scope: String?): String? {
        if (!com.wangzan101.mika.miniapp.MiniApps.indexWanted(provenance.origin, scope, conditionCheck)) return null
        return withContext(Dispatchers.IO) {
            runCatching { com.wangzan101.mika.miniapp.MiniApps.get(service).index(goal, conversationId, scope) }
                .onFailure { Log.w(TAG, "could not build the mini app index", it) }.getOrNull()
        }
    }

    /** 绑定接管控制器及界面/无障碍监听旁路协程。 */
    private fun attachTakeover(
        side: CoroutineScope,
        tools: ToolDispatcher,
        agent: AgentLoop,
        webStackProvider: () -> WebStack?,
    ) {
        suspend fun <T> io(fallback: T, call: () -> T): T =
            withContext(Dispatchers.IO) { runCatching(call).getOrDefault(fallback) }
        var counter: HandoverActivityCounter? = null
        var counting: Job? = null
        val handover = Takeover(object : TakeoverPort {
            override suspend fun agentTopTask() = phone?.let { p -> p.display.current?.let { d -> io(-1) { p.shell.topTaskId(d.displayId) } } } ?: -1
            override suspend fun targetTask() = phone?.screen?.target?.value?.taskId ?: -1
            override fun targetPackage() = phone?.screen?.target?.value?.packageName
            override suspend fun packageOf(taskId: Int) = phone?.let { p -> io(null) { p.shell.packageOfTask(taskId) } }
            override suspend fun displayOf(taskId: Int) = phone?.let { p -> io(-1) { p.shell.displayOfTask(taskId) } } ?: -1
            override suspend fun moveToMain(taskId: Int) = moveTask(taskId, Display.DEFAULT_DISPLAY)
            override suspend fun moveBack(taskId: Int) = moveBackToAgent(taskId)
            override fun setSound(packageName: String, on: Boolean) {
                val p = phone ?: return
                val user = p.screen.target.value?.takeIf { it.packageName == packageName }?.let { copyUser(it.userId) }
                if (on) {
                    if (!p.audio.release(packageName, user)) Log.w(TAG, "could not restore sound of $packageName for takeover")
                } else {
                    p.audio.opened(packageName, user)
                }
            }
            override fun unmute(packageName: String) {
                val p = phone ?: return
                val user = p.screen.target.value?.takeIf { it.packageName == packageName }?.let { copyUser(it.userId) }
                if (!p.audio.unmute(packageName, user)) Log.w(TAG, "could not restore sound of $packageName from pip takeover")
            }
            override fun watchInput(packageName: String) {
                counting?.cancel()
                val c = HandoverActivityCounter(packageName).also { counter = it }
                val a11y = phone?.a11y ?: return
                counting = side.launch(start = CoroutineStart.UNDISPATCHED) {
                    a11y.eventsFor(Display.DEFAULT_DISPLAY).collect { e ->
                        c.onEvent(Display.DEFAULT_DISPLAY, e.packageName, e.eventType, e.className, e.eventTime, e.windowId to e.source?.hashCode())
                    }
                }
            }
            override suspend fun handoverActivity(): HandoverActivity? {
                val c = counter ?: return null
                val pm = service.packageManager
                val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(c.packageName, 0)).toString() }.getOrNull()
                return HandoverActivity(c.inputCount, stoppedAt(phone?.a11y?.let { mainWindowTitle(it, c.packageName) }, label, c.lastActivity))
            }
            override fun stopWatching() {
                counting?.cancel()
                counting = null
                counter = null
            }
            override suspend fun resume(result: HandBack) { inbox.send(RunInput.HandBack(result)) }
            override fun cancel() { inbox.cancel() }

            override suspend fun showWeb(reason: String, key: Int): Boolean? {
                val w = webStackProvider() ?: return null
                if (tools.surface != WEB) return null
                val message = takeoverMessage(_state.value)
                return withContext(Dispatchers.Main) {
                    w.showForTakeover(reason, message, key, WebHandover.taskActions(service, key, this@TaskRun.key)) { takeover?.waitKey }
                }
            }

            override fun webBusy() = WebHandover.loginOpen

            override suspend fun returnWeb(loggedIn: Boolean): HandoverActivity? =
                webStackProvider()?.let { w -> withContext(Dispatchers.Main) { w.returnFromTakeover(loggedIn) } }
        }, side, queue = service.takeoverQueue, remind = { service.refreshNotifications(this@TaskRun) })
        takeover = handover
        handoverRef = handover

        side.launch {
            agent.state.collect {
                if (it == TaskState.Idle) return@collect
                if (it is TaskState.Running && it.preview != null && (gate?.movedAwayPending == true || gate?.userOnPagePending == true)) return@collect
                val previous = _state.value as? TaskState.Running
                if (it is TaskState.Running && previous != null && previous.preview != it.preview &&
                    previous.copy(preview = it.preview) == it) {
                    synchronized(publishLock) { if (!ended) setState(it) }
                    return@collect
                }
                handover.onState(it)
                publish(it)
                env.evalHooks.answerFor(it)?.let { answer -> agent.answerInput(answer) }
                env.evalHooks.decisionFor(it)?.let { approved -> agent.answerConfirmation(approved) }
            }
        }
        side.launch { service.takeoverQueue.changes.collect { service.refreshNotifications(this@TaskRun) } }
        side.launch {
            combine(handover.stage, handover.problem) { stage, _ -> stage }.collect {
                _takeoverStage.value = it
                service.refreshNotifications(this@TaskRun)
            }
        }
    }

    /** 结束后的 IO 清理、费用统计、记录收口与资源释放。 */
    private suspend fun teardownIo(
        afterTask: com.wangzan101.mika.core.uistate.AfterTaskMarks?,
        record: RunHandle?,
        runStore: RunStore?,
        tally: RunUsageTally,
        mute: AudioMute?,
        connection: com.wangzan101.mika.cap.phone.shell.ShellBinding?,
        watcher: DeviceStateWatcher?,
        resources: ResourceScope,
        smsLogin: com.wangzan101.mika.cap.phone.sms.AndroidSmsLogin?,
    ) {
        withContext(Dispatchers.IO + NonCancellable) {
            try {
                val apps = phone?.takeIf { !shellDied }?.let { p ->
                    p.display.current?.let { d -> AppsAfterTaskEnd.finish(p.shell, d.displayId, afterTask) }
                }
                record?.let { r ->
                    apps?.let { r.event(RunEvent.State(System.currentTimeMillis(), "apps_after_task", it.detail)) }
                    val cost = tally.deepSeekCost?.let { usage ->
                        val table = if (usage.hasUsage()) {
                            withTimeoutOrNull(2_000L) { deepSeekPrices.prices() }.also {
                                if (it == null) Log.d(TAG, "DeepSeek 价目表暂不可用")
                            }
                        } else null
                        usage.estimate(table)
                    }
                    r.event(tally.event(System.currentTimeMillis(), cost))
                    r.close()
                    if (BuildConfig.DEBUG) runStore?.mirrorToExternal(r.runId)
                }
                try { mute?.restoreAll() } finally { recovery.endRun(key) }
                if (connection != null) runCatching { recovery.releaseAnimations(phone?.shell?.takeIf { !shellDied }) }
                watcher?.close()
            } catch (e: Throwable) {
                Log.w(TAG, "task teardown failed", e)
            } finally {
                runCatching { resources.close() }.onFailure { Log.w(TAG, "resources close failed", it) }
                runCatching { smsLogin?.close() }.onFailure { Log.w(TAG, "smsLogin close failed", it) }
            }
        }
    }

    /** 手机一侧:用过手机的任务才有。 */
    private class PhoneSide(
        val shell: com.wangzan101.mika.shell.IMikaShell, val a11y: ScreenAccessibility, val screen: AndroidScreen,
        val display: LazyAgentDisplay, val audio: AppMuter,
    )

    /**
     * 这次任务的静音规则(见 [AppMuter]):Mika 自己不静;没有桌面入口的系统包不静(系统界面、选择框一类);
     * 用户在主屏上看得见的不静;没静成的记下,任务进度上提示可能出声。
     */
    private fun appMuter(shell: com.wangzan101.mika.shell.IMikaShell, audio: AudioMute): AppMuter {
        val pm = service.packageManager
        val own = service.packageName
        fun system(pkg: String) = runCatching {
            pm.getApplicationInfo(pkg, 0).flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        }.getOrElse { runCatching { shell.isSystemPackage(pkg) }.getOrDefault(false) }
        return AppMuter(
            audio,
            enabled = { FeatureFlags.get(service).muteTarget() },
            mutable = { pkg -> pkg != own && (runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull() != null || !system(pkg)) },
            onMainScreen = { pkg, user -> runCatching { shell.visibleOnMainScreen(pkg, user ?: AppCopyReader.myUser) }.getOrDefault(true) },
            failed = { pkg ->
                muteFailedFor = pkg
                publish(_state.value)
            },
        )
    }

    /** 任务所属的用户 → 静音按哪一份:本来那份(或读不到)为 null,另一份用户里的为那个用户编号。 */
    private fun copyUser(userId: Int): Int? = userId.takeIf { it >= 0 && it != AppCopyReader.myUser }

    @Volatile private var handoverRef: Takeover? = null
    @Volatile private var sideScope: CoroutineScope? = null

    /**
     * 系统在用户主屏上问打开哪一个(见 [AndroidScreen.userPick]):停在这里,胶囊上请用户在屏幕上选一下,选好自动接着做;
     * 选出来的 App 要用户亲手处理的,留在主屏,请用户处理好了点继续。不在等时直接返回。
     */
    private suspend fun awaitUserPick(screen: AndroidScreen, gate: TaskGate, setWaiting: (TaskState?) -> Unit) {
        val pick = screen.userPick.value ?: return
        setWaiting(TaskState.Held(TaskGate.userStep(TaskGate.pickCopy(pick.app))))
        val r = screen.awaitUserPick() as? AndroidScreen.PickResult.NeedsUser ?: return
        gate.pauseForUser(TaskGate.finishCopy(r.app), setWaiting)
        screen.afterUserStep(r)
    }

    /**
     * 目标 App 换了就静音(启动前多半已静上,这里补上没静成的),并盯着它有没有被用户挪到主屏。
     * Mika 屏上冒出别的 App(从目标 App 里点开的、另一份顶上来的)也是第一次看到就静;静音按「包 + 用户」,另一份单独静。
     * 用户接管期间屏上的事归用户,不去静。
     */
    private fun watchTarget(p: PhoneSide, states: DeviceStateWatcher) {
        val side = sideScope ?: return
        side.launch(Dispatchers.IO) {
            p.screen.foregroundApps().collect { t ->
                if (handoverRef?.handedOver != true) p.audio.opened(t.packageName, copyUser(t.userId))
                // 窗口变得很密:两次之间至少隔一会儿,中间的变化合成一次
                delay(FOREGROUND_GAP_MS)
            }
        }
        side.launch(Dispatchers.IO) {
            p.screen.target.filterNotNull().collectLatest { t ->
                _appShown.value = true
                if (handoverRef?.handedOver != true) p.audio.opened(t.packageName, copyUser(t.userId))
                // 有目标 App 就说明 launch_app 已经建好了屏
                val displayId = p.display.current?.displayId
                if (t.taskId >= 0 && displayId != null) {
                    states.taskMovedAway(displayId, t.taskId).collect {
                        // 用户点「我来处理」后 App 本来就该在主屏
                        if (handoverRef?.handedOver == true) return@collect
                        gate?.onTaskMovedAway()
                        publish(_state.value) // 立即显示暂停,不等下一个改动屏幕的工具
                    }
                }
            }
        }
    }

    /**
     * 用户在浏览器页上亲手摸了借给这个任务的页面:正在干活时马上显示暂停,下一个会改动屏幕的工具之前停下,
     * 用户点「继续」再接着做(见 [TaskGate.onUserOnPage])。等用户回答、接管中等别的状态不动。主线程。
     */
    private fun userOnPage() {
        if (_state.value !is TaskState.Running) return
        val g = gate ?: return
        g.onUserOnPage()
        publish(_state.value)
    }

    /** 任务收尾后判结局、学东西要用的;[execute] 里填上。 */
    private class LearnKit(
        val switches: MemorySwitches, val memory: MemoryStore?, val utterances: UserUtterances?, val dispatcher: ToolDispatcher,
        val agent: AgentLoop, val catalog: GuideCatalog, val knowledge: KnowledgeStore,
        val model: ChatModel, val light: ChatModel?, val runStore: RunStore?,
        val routesOn: Boolean, val priorTurns: List<Turn>,
    )
    @Volatile private var kit: LearnKit? = null

    /** 停下时正在写的那段字(模型请求已流出的可见文字);收尾前取,收尾后状态就换成终态了。 */
    fun draftText(): String? = (_state.value as? TaskState.Running)?.preview?.takeIf(String::isNotBlank)

    /** 停止后有没有可交代的:做过至少一件事,或停下时已经写出了字。 */
    fun hasStopMaterial(draft: String?): Boolean = synchronized(activityLog) { activityLog.isNotEmpty() } || !draft.isNullOrBlank()

    /** 真正失败后的断点交代:只按记录拼,不再请模型,也不把短失败原因改写成成功。 */
    suspend fun checkpointSummary(): String? {
        val k = kit
        val runId = _runId.value
        val recorded = withContext(Dispatchers.IO) {
            try {
                runId?.let { id -> k?.runStore?.events(id) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        val events = recorded?.takeIf { StopSummary.worthSaying(it, null) } ?: synchronized(activityLog) { activityLog.toList() }
        if (!StopSummary.worthSaying(events, null)) return null
        val labels = ToolLabels(knownTools())
        return StopSummary.plain(k?.agent?.taskText ?: goal, events, null, labels::label) {
            ConfirmationNotifier.appLabel(service, it)
        }
    }

    /**
     * 用户停止之后:按这次已经做了的事写几行交代(见 [StopSummary]),只读运行记录,不再操作任何东西。
     * 轻量模型优先,没配用主模型;没模型、出错、超时就按记录直接拼。没什么可交代的为 null。
     */
    suspend fun stopSummary(draft: String?): String? {
        val k = kit
        val runId = _runId.value
        val recorded = withContext(Dispatchers.IO) { runId?.let { id -> runCatching { k?.runStore?.events(id) }.getOrNull() } }
        val events = recorded?.takeIf { e -> e.any { it is RunEvent.Activity } } ?: synchronized(activityLog) { activityLog.toList() }
        if (!StopSummary.worthSaying(events, draft)) return null
        // 还没开出模型就停下的(准备阶段):按设置现取
        val (main, light) = if (k != null) k.model to k.light else withContext(Dispatchers.IO) {
            runCatching { env.modelFactory(service, session) }.getOrNull() to runCatching { env.lightModelFactory(service, session) }.getOrNull()
        }
        val labels = ToolLabels(knownTools())
        return StopSummary(light ?: main, main).summarize(k?.agent?.taskText ?: goal, events, draft, labels::label) {
            ConfirmationNotifier.appLabel(service, it)
        }
    }

    /**
     * 结果交给用户之后调用(不拖慢、不改交出的回答):回答按用户的要求判结局([OutcomeJudge],轻量模型优先),
     * 记进运行记录和这一轮对话;只有办成的([LearnGate])才记路线、给回放的路线记成功。
     * 放弃、失败、取消的不判(结局已经清楚),返回 null;判不成是 [RunOutcome.Unknown]。
     */
    suspend fun settleOutcome(end: TaskState, conversations: ConversationStore): JudgedOutcome? {
        val k = kit ?: return null
        if (end !is TaskState.Succeeded) return null
        val judged = OutcomeJudge(k.light ?: k.model, k.model).judge(k.agent.taskText ?: goal, end.answer, k.priorTurns)
        val runId = _runId.value
        if (runId != null) withContext(Dispatchers.IO) {
            k.runStore?.append(runId, judged.event(System.currentTimeMillis()))
            if (BuildConfig.DEBUG) k.runStore?.mirrorToExternal(runId)
            runCatching { conversations.updateTurn(conversationId, runId) { it.copy(result = judged.outcome.wire) } }
                .onFailure { Log.w(TAG, "could not save run outcome", it) }
        }
        k.agent.noteOutcome(judged.outcome)
        // 只有办成的才记成路线;从落盘的运行事件里取
        if (allowMemoryCapture && workflowAttemptId == null && runId != null && LearnGate.shouldSaveRoute(k.routesOn, end, judged.outcome, runId, goal)) k.runStore?.let { s ->
            saveRoute(goal, withContext(Dispatchers.IO) { s.events(runId) }, k.dispatcher.index)
        }
        return judged
    }

    /**
     * 结果通知发出之后调用:记下用到的个人技能的结果、提取记忆、起草技能,提示挂到这一轮的结果卡片上并存进对话。
     * 在进程级的作用域里跑,服务退出也不中断。
     */
    /** 开工时这段对话里有没有通知提醒(见 [NoticeTurn]);[execute] 一开始按存着的全部轮次定。 */
    @Volatile private var noticeTainted = false
    @Volatile private var allowMemoryCapture = provenance.allowMemoryCapture

    fun suppressMemoryCapture() {
        allowMemoryCapture = false
    }

    suspend fun learnAfter(end: TaskState, outcome: RunOutcome?, conversations: ConversationStore) {
        if (!allowMemoryCapture) return
        rememberTask(end, outcome)
        val k = kit ?: return
        val runId = _runId.value
        val learning = RunLearning(
            k.switches, k.memory, memoryRuntime.skills(), k.catalog,
            extractor = null,
            enqueueCapture = { aftermath ->
                val id = checkNotNull(aftermath.runId)
                memoryRuntime.maintenance.enqueue(conversationId, id, System.currentTimeMillis(), "Work", aftermath.utterances)
            },
            drafter = SkillDrafter(k.model),
            appDrafter = AppKnowledgeDrafter(k.light ?: k.model),
            appDrafts = memoryRuntime.appKnowledge(),
            screenMaps = memoryRuntime.screenMaps(),
            ids = { UUID.randomUUID().toString() },
            autoApprove = env.evalHooks.autoApproveSkillDrafts,
            yieldToForeground = { while (service.hasActiveRuns()) delay(500) },
        )
        val notes = learning.learn(RunAftermath(
            conversationId, runId, k.agent.taskText ?: goal, end, k.utterances.takeIf { k.memory != null }?.all.orEmpty(), k.dispatcher.savedChanges, k.agent.usedMemoryIds,
            k.dispatcher.definitions().map { it.name }.toSet(), k.dispatcher.index,
            events = { withContext(Dispatchers.IO) { runId?.let { k.runStore?.events(it) }.orEmpty() } },
            origin = provenance.origin,
            knowledge = k.knowledge,
            outcome = outcome ?: RunOutcome.Unknown,
            // 对话里有通知提醒,或这次开工时带了从通知里得来的那一段:都不自动提取记忆
            noticeTainted = noticeTainted || k.agent.carriedObserved,
        ))
        if (runId == null || notes.memoryNotes.isEmpty() && notes.usedMemory.isEmpty() && notes.skillNotes.isEmpty()) return
        memoryRuntime.publish(notes)
        withContext(Dispatchers.IO) {
            runCatching {
                conversations.updateTurn(conversationId, runId) { it.copy(memoryNotes = (it.memoryNotes + notes.memoryNotes).distinct(), usedMemory = notes.usedMemory, skillNotes = notes.skillNotes) }
            }.onFailure { Log.w(TAG, "could not save memory notes", it) }
        }
    }

    /** Keep verified paths and failed-run lessons separate in the encrypted task history. */
    private suspend fun rememberTask(end: TaskState, outcome: RunOutcome?) {
        val runId = _runId.value ?: return
        if (noticeTainted || kit?.agent?.carriedObserved == true) return
        if (kit?.utterances?.all.orEmpty().any { !MemoryCapturePolicy.accepts(it) }) return
        val memorySwitches = memoryRuntime.settings().switches.value
        if (!memorySwitches.useMemory || !memorySwitches.rememberTasks || !MemoryCapturePolicy.accepts(goal)) return
        val events = withContext(Dispatchers.IO) { runCatching { kit?.runStore?.events(runId) }.getOrNull() } ?: return
        if (events.filterIsInstance<RunEvent.Activity>().any { it.label == com.wangzan101.mika.core.general.NOTICES_READ }) return
        val labels = ToolLabels(knownTools())
        val recorded = TaskMemoryRecorder.record(goal, events, System.currentTimeMillis(), runId, labels::label) {
            ConfirmationNotifier.appLabel(service, it)
        } ?: return
        val experience = when {
            outcome == RunOutcome.Done -> com.wangzan101.mika.core.memory.TaskExperience.verified
            end is TaskState.Failed || outcome == RunOutcome.Partial || outcome == RunOutcome.NotPossible ->
                com.wangzan101.mika.core.memory.TaskExperience.lesson
            end is TaskState.Succeeded -> com.wangzan101.mika.core.memory.TaskExperience.unverified
            else -> return
        }
        val task = recorded.copy(
            conclusion = TaskMemoryRecorder.outcome(events),
            steps = if (experience == com.wangzan101.mika.core.memory.TaskExperience.verified)
                recorded.steps.filter { MemoryCapturePolicy.accepts(it.label) }.map { it.copy(detail = "") }
            else emptyList(),
            sourceRunId = runId,
            sourceConversationId = conversationId,
            experience = experience,
        )
        withContext(Dispatchers.IO) {
            runCatching {
                val settings = memoryRuntime.settings().switches.value
                if (settings.useMemory && settings.rememberTasks) memoryRuntime.taskMemory().add(task)
            }
                .onFailure { Log.w(TAG, "task memory not saved", it) }
        }
    }

    /** 办成的运行记成路线;记不成(不该记、写盘失败)不影响任务结局。 */
    private suspend fun saveRoute(goal: String, events: List<RunEvent>, tools: ToolIndex) = withContext(Dispatchers.IO) {
        runCatching {
            val route = RouteRecorder.record(goal, events, System.currentTimeMillis(), tools) ?: return@runCatching
            val versions = route.packages.mapNotNull { p ->
                runCatching { service.packageManager.getPackageInfo(p, 0).versionName }.getOrNull()?.let { p to it }
            }.toMap()
            routeStore.putReplacing(route.copy(appVersions = versions))
        }.onFailure { Log.w(TAG, "route not saved", it) }
    }

    /** 主屏上该包最上面那个窗口的标题;窗口按从上到下排列。 */
    private fun mainWindowTitle(a11y: ScreenAccessibility, packageName: String): String? = runCatching {
        a11y.windowsOn(Display.DEFAULT_DISPLAY).firstNotNullOfOrNull { w ->
            w.title?.toString()?.takeIf { it.isNotBlank() && w.root?.packageName?.toString() == packageName }
        }
    }.getOrNull()

    /** 沙箱这一步的说明写到任务卡片上(当前这一步的 note)。 */
    private fun sandboxNote(text: String) {
        val s = _state.value as? TaskState.Running ?: return
        publish(s.copy(note = text))
    }

    private fun sandboxOnline() = (sandbox.status() as? SandboxStatus.Ready)?.network == true

    /**
     * 等另一个任务放开 [app] 的这段时间:对外的进展写「等另一个任务用完 [app]」,仍是 Running,不是暂停、也不要你处理;
     * 等完(放开了、等不到、被停掉)把等之前那一句放回去。等之前不在干活(比如已经停下来要你处理)就不改。
     */
    private suspend fun <T> waitingForApp(app: String, wait: suspend () -> T): T {
        val before = _state.value as? TaskState.Running ?: return wait()
        val waiting = before.copy(progress = RunProgress.WaitingForApp(app))
        publish(waiting)
        try {
            return wait()
        } finally {
            if (_state.value == waiting) publish(before)
        }
    }

    private fun publish(state: TaskState) {
        // 被挪走后到 gate 拦下之前,循环可能还在推理:对外先显示暂停
        // 循环自己报的终态不往外发:终态只由 [end] 在记好运行编号之后写,否则界面先收到结束、拿不到编号
        if (!TaskService.loopMayPublish(state)) return
        val shown = when {
            state is TaskState.Running && pipControl.state.value == ManualControl.State.Manual ->
                TaskState.Held(GateReason("paused", tr(R.string.pip_control_paused)))
            state is TaskState.Running && gate?.movedAwayPending == true -> TaskState.Held(TaskGate.paused(TaskGate.MOVED_AWAY))
            // 用户在借出的页面上操作:到关卡之前也先显示暂停
            state is TaskState.Running && gate?.userOnPagePending == true -> TaskState.Held(TaskGate.paused(TaskGate.USER_ON_PAGE))
            else -> state
        }
        synchronized(publishLock) {
            if (ended) return
            setState(shown)
            awake?.onState(state)
        }
        service.refreshNotifications(this)
    }

    @Suppress("DEPRECATION")
    private fun mainScreenMetrics(): DisplayMetrics = DisplayMetrics().also {
        service.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(it)
    }

    /** 网页接管界面顶部的说明:接管原因的话,付款时再带上商品、金额、地址。 */
    private fun takeoverMessage(state: TaskState): String? {
        val w = state as? TaskState.WaitingTakeover ?: return null
        return listOfNotNull(
            w.message.takeIf { it.isNotBlank() },
            w.item?.let { tr(R.string.payment_item, it) },
            w.amount?.let { tr(R.string.payment_amount, it) },
            w.address?.let { tr(R.string.payment_address, it) },
        ).joinToString("\n").ifEmpty { null }
    }

    private companion object {
        /** 网页界面时画中画取画面的间隔。 */
        const val WEB_FRAME_MS = 500L
        const val SHELL_WAIT_MS = 15_000L
        const val DISPLAY_RETRY_MS = 1_000L
        /** Mika 屏上的前台 App 两次重读之间至少隔这么久。 */
        const val FOREGROUND_GAP_MS = 300L
        val WAITING_DISPLAY: String get() = tr(R.string.task_waiting_display)
        const val A11Y_WAIT_MS = 5_000L
        val NO_PHONE_HELPER: String get() = tr(R.string.task_no_phone_helper)
        val NO_PHONE_HELPER_USB: String get() = tr(R.string.task_no_phone_helper_usb)
        val NO_PHONE_HELPER_SHIZUKU: String get() = tr(R.string.task_no_phone_helper_shizuku)
        const val TAG = "MikaTask"
    }
}

private const val USER_REPLY_STYLE = """

User-facing progress and final replies:
- Keep progress updates to one short sentence when the user needs an update.
- Start the final answer with the outcome and any immediate decision the user must make.
- For simple actions, one sentence with the essential receipt is enough.
- For lookups, list the requested results with the details the user needs.
- For partial or blocked work, give the confirmed portion and the specific blocker.
- Leave out generic advice, repeated context, a play-by-play and offers to do more unless asked.
- If the user explicitly requests weather near their current location, use a weather app's
  available current-location view or another authorized location capability first. If none
  provides the current area, ask for the city or district. Do not guess their location.
- Continue to follow any required output format for machine-readable results.
"""

private const val WORK_RESULT_STYLE = """

For the final text shown on the work result card:
- Lead with a short result that directly answers the request. For a lookup, name
  the observed state or values first. "I found it" and a source or update time alone do not answer
  a lookup. Put the essential findings and any relevant anomaly or unconfirmed fact before the
  marker so the summary can stand on its own.
- When returning several fields about one subject, give the two or three most important fields as
  separate Markdown bullets, each formatted "- **Label**: value". Weather and vehicle status are
  examples of this layout. Group closely related readings under a short label. Use the user's
  language and only facts observed in the current task. Give further readings, update time or
  source when relevant, using the same layout so a reader can scan each field.
- For simple results, stop there. When supporting detail is useful, put it below
  ${WorkReply.DETAILS_MARKER}
  on its own line, followed by the supplementary facts or evidence. Do not repeat the summary.
- Leave out unrelated fields (such as IDs or addresses), unavailable secondary readings, and
  routine steps. Put extended readings and evidence below the marker.
- If the user requires a specific output format, follow it without adding the marker.
"""

private const val MCP_LOOKUP_STYLE = """

Efficient read-only MCP lookups:
- Start with the most direct read tool whose required arguments are already known.
  Discover homes, rooms, or inventory only to resolve a missing identifier or requested detail.
- Reuse IDs and results already established in the current task when they still apply.
  If the tool supports a list of IDs, use the largest documented batch that fits the requested scope.
- A second status lookup should cover missing IDs, a new page, a required refresh, or recovery
  from a specific error. A repeated tool name alone does not mean the arguments are the same.
- If a result includes a fullResult reference and its preview is truncated, read the saved result
  when needed rather than repeating the same query. Stop reading when the requested scope is covered.
"""
