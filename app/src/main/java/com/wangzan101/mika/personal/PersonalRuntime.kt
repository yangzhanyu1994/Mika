package com.wangzan101.mika.personal

import android.graphics.Bitmap
import android.util.AtomicFile
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.capsule.previewFrames
import com.wangzan101.mika.capsule.sameFrame
import com.wangzan101.mika.core.agent.TaskState
import com.wangzan101.mika.core.agent.Turn
import com.wangzan101.mika.core.memory.*
import com.wangzan101.mika.core.model.ModelRole
import com.wangzan101.mika.core.model.ModelSession
import com.wangzan101.mika.core.personal.*
import com.wangzan101.mika.core.run.RunPhase
import com.wangzan101.mika.takeover.Takeover
import com.wangzan101.mika.task.TaskRun
import com.wangzan101.mika.task.TaskService
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

class FilePersonalStore(file: File) : PersonalStore {
    private val atomic = AtomicFile(file)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _state = MutableStateFlow(
        if (!file.exists() && !File(file.path + ".bak").exists()) PersonalState()
        else runCatching { json.decodeFromString<PersonalState>(atomic.openRead().bufferedReader().use { it.readText() }) }
            .getOrElse {
                // Preserve the corrupt input for recovery, never silently overwrite the only copy.
                file.copyTo(File(file.path + ".unreadable-" + System.currentTimeMillis()), overwrite = false)
                PersonalState(messages = listOf(PersonalMessage(UUID.randomUUID().toString(), "assistant",
                    "历史记录暂时无法读取，原文件已保留备份。可以继续聊；请保留备份以便恢复。", System.currentTimeMillis(), error = true)))
            }
    )
    override val state = _state.asStateFlow()

    @Synchronized override fun update(change: (PersonalState) -> PersonalState) {
        val next = change(_state.value)
        if (next == _state.value) return
        val stream = atomic.startWrite()
        try {
            stream.write(json.encodeToString(next).toByteArray(Charsets.UTF_8))
            atomic.finishWrite(stream)
        } catch (e: Exception) {
            atomic.failWrite(stream)
            throw e
        }
        _state.value = next
    }
}

internal data class PersonalPhonePreview(val conversationId: String, val frame: Bitmap)

/** Process-owned chat coordinator; execution/approvals/recovery remain with TaskService. */
class PersonalRuntime(private val app: MikaApp) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val store = FilePersonalStore(File(app.filesDir, "personal/main-v1.json"))
    private val replays by lazy { PersonalReplayStore(File(app.filesDir, "personal/replays")) }
    private val actions = object : PersonalActions {
        override fun start(conversationId: String, goal: String) {
            app.conversations.setTitle(conversationId, goal.take(50))
            TaskService.start(app, goal, conversationId)
        }
        override fun revise(conversationId: String, instruction: String): String {
            val run = app.taskState.run(conversationId) ?: error("任务还未就绪或已经结束，请先查看任务详情。")
            require(run.state.value !is TaskState.Terminal) { "任务已结束，请明确交代新的任务。" }
            run.steer(instruction)
            return "补充已交给原任务。"
        }
        override fun cancel(conversationId: String): String {
            val run = app.taskState.run(conversationId) ?: error("任务还未就绪或已经结束，请查看任务详情。")
            TaskService.cancel(app, run.key)
            return "已请求停止，等待执行服务交代当前进展。"
        }
        override fun remember(text: String, quote: String): String {
            require(app.memory.settings().switches.value.useMemory) { "记忆已关闭，可在记忆与技能里开启。" }
            require(Regex("记住|记一下|记下来|别忘|remember", RegexOption.IGNORE_CASE).containsMatchIn(quote)) { "只有明确要求记住的内容才会存入长期记忆。" }
            val source = MemorySource("user_said", quote.take(4000), "personal-main", System.currentTimeMillis())
            val result = app.memory.store().add(MemoryKind.preference, text, emptyList(), source).getOrThrow()
            return "已保存：" + result.item.content
        }
        override fun memory(): String {
            if (!app.memory.settings().switches.value.useMemory) return "用户关闭了长期记忆。"
            return app.memory.store().items.value.filter { it.status == MemoryStatus.active }
                .sortedWith(compareByDescending<MemoryItem> { it.pinned }.thenByDescending { it.updatedAt })
                .take(40).joinToString("\n") { it.content }.take(6500)
        }
    }
    val agent = PersonalAgent(store, scope, { app.tasks.modelFactory(app, ModelSession.of("personal-main")) }, actions)
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    fun clearError() { _error.value = null }
    val state get() = agent.state

    @OptIn(ExperimentalCoroutinesApi::class)
    internal fun phonePreview(conversationIds: List<String>) = app.taskState.runs.flatMapLatest { runs ->
        val sources = conversationIds.mapNotNull { id ->
            runs.firstOrNull { it.conversationId == id }?.phoneFrames?.map { frame ->
                frame?.let { PersonalPhonePreview(id, it) }
            }
        }
        if (sources.isEmpty()) flowOf(null) else combine(sources) { previews -> previews.firstOrNull { it != null } }
    }

    internal suspend fun replayFrames(conversationId: String) = withContext(Dispatchers.IO) {
        replays.frames(conversationId)
    }

    init {
        scope.launch {
            while (isActive) {
                try { refresh() } catch (e: CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("PersonalAgent", "task refresh failed", e) }
                delay(if (state.value.tasks.any { !it.terminal }) 900L else 5000L)
            }
        }
        scope.launch {
            val recordingJobs = mutableMapOf<String, Job>()
            val activeIds = state.map { snapshot ->
                snapshot.tasks.filterNot { it.terminal }.mapTo(mutableSetOf()) { it.conversationId }
            }.distinctUntilChanged()
            combine(app.taskState.runs, activeIds) { runs, ids ->
                runs.filter { it.conversationId in ids }
            }.distinctUntilChanged().collect { runs ->
                val keys = runs.mapTo(mutableSetOf()) { it.key }
                recordingJobs.keys.filterNot { it in keys }.forEach { recordingJobs.remove(it)?.cancelAndJoin() }
                runs.forEach { run -> recordingJobs.getOrPut(run.key) { scope.launch { record(run) } } }
            }
        }
    }

    private suspend fun record(run: TaskRun) {
        val id = run.conversationId
        replays.begin(id)
        try {
            run.phoneFrames.filterNotNull().previewFrames(intervalMs = 500, same = ::sameFrame).collect { frame ->
                if (run.takeoverStage.value != Takeover.Stage.HandedOver && run.phoneFrames.value != null && !frame.isRecycled) {
                    val bytes = ByteArrayOutputStream()
                    if (frame.compress(Bitmap.CompressFormat.JPEG, 55, bytes)) replays.append(id, bytes.toByteArray())
                }
            }
        } finally {
            replays.end(id)
        }
    }
    internal fun researchHistory(): List<Turn> = store.state.value.messages.zipWithNext().mapNotNull { (question, answer) ->
        if (question.role == "user" && answer.role == "assistant" && !answer.error && answer.taskId == null) {
            Turn(question.text, answer.conversationText(), "succeeded", atMs = question.at)
        } else null
    }

    internal fun recordResearch(turn: Turn) = recordConversationTurns(listOf(turn))

    internal fun recordConversationTurns(turns: List<Turn>) {
        val messages = turns.flatMap { turn ->
            val at = turn.atMs ?: System.currentTimeMillis()
            buildList {
                if (turn.userText.isNotBlank()) add(PersonalMessage(UUID.randomUUID().toString(), "user", turn.userText, at))
                if (turn.outcome.isNotBlank()) add(PersonalMessage(UUID.randomUUID().toString(), "assistant", turn.outcome, at,
                    error = turn.status != "succeeded", reportedTokens = turn.reportedTokens, usageIncomplete = turn.usageIncomplete))
            }
        }
        store.update { it.copy(messages = it.messages + messages) }
    }

    private val submit = Mutex()
    suspend fun send(text: String) = submit.withLock {
        val clean = text.trim()
        if (clean.isEmpty()) return@withLock
        val proposal = if (!com.wangzan101.mika.calls.tasks.CallTaskTexts.isManagementRequest(clean) &&
            com.wangzan101.mika.calls.tasks.CallTaskTexts.looksLike(clean)) {
            withContext(Dispatchers.IO) {
                val model = app.providers.modelFor(ModelRole.Main, ModelSession.of("personal-call-task"))
                val book = com.wangzan101.mika.calls.PhoneContacts(app)
                val parsed = model?.let {
                    com.wangzan101.mika.calls.tasks.CallTaskParser.parse(it, clean, book.names())
                }
                parsed?.let { com.wangzan101.mika.calls.tasks.CallTaskParser.withContacts(it, book.entries()) }
            }
        } else null
        if (proposal != null) withContext(Dispatchers.IO) { recordProposal(clean, proposal) }
        else withContext(Dispatchers.IO) { agent.send(clean) }
    }

    private fun recordProposal(text: String, proposal: com.wangzan101.mika.calls.tasks.ParsedCallTask) {
        val now = System.currentTimeMillis()
        store.update {
            it.copy(messages = it.messages +
                PersonalMessage(UUID.randomUUID().toString(), "user", text, now, handled = true) +
                PersonalMessage(UUID.randomUUID().toString(), "call_proposal",
                    com.wangzan101.mika.calls.tasks.CallTaskParser.encode(proposal), now + 1))
        }
    }

    fun confirmProposal(messageId: String, proposal: com.wangzan101.mika.calls.tasks.ParsedCallTask) {
        scope.launch(Dispatchers.IO) {
            runCatching {
                if (proposal.kind == com.wangzan101.mika.calls.tasks.CallTaskTexts.KIND_DEFAULT) {
                    require(!com.wangzan101.mika.calls.tasks.containsLegacyPickupCode(proposal.say)) {
                        "取件码不能写入永久来电交代，请在聊天中创建单次取件任务"
                    }
                    com.wangzan101.mika.calls.CallDefaultBrief.migrate(app.calls.settings, app.calls.instructions)
                    val current = app.calls.settings.state.value
                    val merged = listOf(current.defaultBrief, proposal.say).filter { it.isNotBlank() }.joinToString("\n")
                        .take(com.wangzan101.mika.calls.CallDefaultBrief.MAX_CHARS)
                    app.calls.settings.save(current.copy(defaultBrief = merged, defaultBriefMigrated = true))
                } else {
                    val task = com.wangzan101.mika.calls.tasks.CallTaskParser.toTask(proposal)
                    if (proposal.kind == com.wangzan101.mika.calls.tasks.CallTaskTexts.KIND_INCOMING) {
                        val now = System.currentTimeMillis()
                        val bounded = if (task.startMs == null && task.endMs == null && task.windowLabel.isBlank())
                            task.copy(startMs = now, endMs = now + 24 * 60 * 60_000L, windowLabel = "创建后 24 小时内") else task
                        require(bounded.startMs != null && bounded.endMs != null) { "请补全来电交代的开始和结束时间" }
                        app.calls.tasks.saveIncomingOnce(bounded)
                    } else {
                        val due = com.wangzan101.mika.calls.tasks.DialScheduleTime.resolve(proposal.windowLabel, java.time.ZonedDateTime.now())
                            ?.toInstant()?.toEpochMilli() ?: error("请先指定明确的未来拨号时间")
                        require(com.wangzan101.mika.calls.CallPolicy.outgoingNumber(task.number) != null) { "请确认要拨打的电话号码" }
                        com.wangzan101.mika.calls.CallTaskBrief(task.say, emptyList(), task.target, task.cannotPromise).validatedSnapshot()
                        val sim = com.wangzan101.mika.calls.CallPolicy.chooseOutgoingSim(app.calls.state.value.simOptions, null,
                            app.calls.settings.state.value.defaultOutgoingSimId) ?: error("请先选择可用的默认拨号卡")
                        check(com.wangzan101.mika.task.TriggerRuntime.canScheduleExactly(app)) { "请先允许精确闹钟" }
                        val saved = app.calls.tasks.save(task.copy(dialAtMs = due, dialSimId = sim.id, dialScheduleState = "scheduled"))
                        try { com.wangzan101.mika.calls.tasks.ScheduledDial.schedule(app, saved) }
                        catch (e: Exception) { app.calls.tasks.save(saved.copy(dialScheduleState = "failed", dialScheduleMessage = "无法设置定时拨号")); throw e }
                    }
                }
                val note = app.getString(com.wangzan101.mika.R.string.calls_task_added)
                store.update { state ->
                    state.copy(messages = state.messages.map { message ->
                        if (message.id == messageId) message.copy(role = "assistant", text = note) else message
                    })
                }
            }.onFailure { _error.value = it.message ?: "没能保存通话任务" }
        }
    }

    fun dismissProposal(messageId: String) {
        store.update { state ->
            state.copy(messages = state.messages.map { message ->
                if (message.id == messageId) message.copy(role = "assistant", text = "未添加这条通话任务。") else message
            })
        }
    }
    fun stop(id: String) {
        scope.launch {
            runCatching {
                val task = state.value.tasks.first { it.id == id }
                actions.cancel(task.conversationId)
            }.onFailure { _error.value = it.message ?: "停止任务失败，请打开任务重试。" }
        }
    }

    private fun refresh() {
        state.value.tasks.filter { !it.terminal || !it.delivered || (it.status == "cancelled" && it.result == "已取消") }.forEach { task ->
            val turns = app.conversations.turns(task.conversationId)
            val turn = turns.lastOrNull()
            if (turn != null) {
                val status = when (turn.status) {
                    "cancelled" -> "cancelled"
                    "failed" -> "failed"
                    else -> if (turn.result == "partial") "partial" else if (turn.result == "not_possible") "failed" else "completed"
                }
                agent.updateTask(task.id, status, result = turn.outcome)
            } else {
                val run = app.taskState.run(task.conversationId)
                val current = run?.state?.value
                val pair = when (current) {
                    is TaskState.Running -> "running" to (current.narration ?: current.reason ?: current.note)
                    is TaskState.WaitingInput -> "needs_you" to current.prompt
                    is TaskState.WaitingConfirmation -> "needs_you" to "需要你确认，点开任务处理"
                    is TaskState.WaitingTakeover -> "needs_you" to current.message
                    is TaskState.Held -> (if (current.reason.queued) "queued" else "paused") to current.reason.why
                    is TaskState.Terminal -> "finishing" to "正在保存结果"
                    else -> "queued" to "等待开始"
                }
                val persisted = app.runStore.all().lastOrNull { it.threadId == task.conversationId }
                if (run == null && persisted?.phase == RunPhase.Interrupted) {
                    agent.updateTask(task.id, "failed", result = "上次运行中断了。已保留聊天与任务记录，你可以重新交代这件事。")
                } else if (run == null && persisted?.phase == RunPhase.Ended && persisted.reply != null) {
                    agent.updateTask(task.id, if (persisted.runSucceeded == true) "completed" else "failed", result = persisted.reply)
                } else agent.updateTask(task.id, pair.first, pair.second)
            }
        }
    }
}
