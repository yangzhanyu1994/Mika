package com.wangzan101.mika.task

import com.wangzan101.mika.chat.ConversationStore
import com.wangzan101.mika.core.agent.Turn
import com.wangzan101.mika.core.run.RunId
import com.wangzan101.mika.core.run.RunPhase
import com.wangzan101.mika.core.run.StoredRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * 定时任务运行期间对话被删、随后中断恢复补写「结果不明」:补写带上运行创建时的对话代次,
 * 已删的对话不复活;同代次(没删过)的对话照常写入。
 */
class TriggerRuntimeTest {
    @get:Rule val tmp = TemporaryFolder()

    private val key = "plan:2026-12-05T08:00"
    private val thread = "thread-plan"
    private val message = "这次运行中断了，结果不明。"
    private val runId = "schedule-uncertain:$key"

    private fun storedRun(threadId: String, epoch: Long) = StoredRun(
        RunId("run-$threadId"), threadId, "看天气", RunPhase.Interrupted, triggerWindowKey = key, epoch = epoch,
    )

    @Test fun scriptWindowKeepsApprovalChecksAfterReopen() {
        val file = tmp.root.resolve("triggers.json")
        val store = FileTriggerStore(file)
        store.upsert(com.wangzan101.mika.core.trigger.TriggerDefinition("external", thread, "weather", 1000L,
            source = com.wangzan101.mika.core.trigger.TriggerSource.External))
        val window = store.claimDue(1000L).single()
        val reopened = FileTriggerStore(file)
        assertTrue(externalScheduleWindow(reopened, window.key))
        assertTrue(externalScheduleWindow(reopened, "missing"))
        val legacy = FileTriggerStore(tmp.root.resolve("legacy.json"))
        legacy.upsert(com.wangzan101.mika.core.trigger.TriggerDefinition("external-fixture", thread, "weather", 1000L))
        assertTrue(externalScheduleWindow(legacy, legacy.claimDue(1000L).single().key))
        val source = com.wangzan101.mika.core.run.RunProvenance(
            com.wangzan101.mika.core.run.RunOrigin.Trigger, com.wangzan101.mika.core.run.Attendance.Unattended,
            externalSchedule = externalScheduleWindow(reopened, window.key))
        val control = com.wangzan101.mika.settings.ApprovalControl(
            com.wangzan101.mika.settings.ApprovalStore(tmp.root.resolve("approval.json")))
        control.setAutonomous(true)
        val run = control.start(alwaysAsk = source.requiresApprovalChecks)
        control.setAutonomous(false)
        control.setAutonomous(true)
        assertFalse(run.startedAutonomous)
        assertFalse(run.autonomous())
        assertTrue(run.gate() != null)
    }

    @Test fun uncertainTurnCarriesTheRunEpochSoADeletedConversationStaysDeleted() {
        val dir = tmp.newFolder()
        val beforeRestart = ConversationStore(dir)
        beforeRestart.append(thread, Turn("看天气", "晴", "succeeded"))
        val epoch = beforeRestart.epoch(thread)
        beforeRestart.delete(thread)

        // 进程重启后恢复:新开的一份 ConversationStore,进程内没有 deleted 墓碑,只剩盘上的代次;
        // 运行在删除前创建,账本里记的是删前的代次,这次补写作废
        val restarted = ConversationStore(dir)
        writeUncertainTurn(listOf(storedRun(thread, epoch)), restarted, thread, "看天气", message, key)

        assertFalse(File(dir, "$thread.json").exists())
        assertTrue(restarted.turns(thread).isEmpty())
        assertTrue(restarted.list().isEmpty())
        assertEquals(epoch + 1, restarted.epoch(thread))

        // 对照:没删过、代次一致时照常写入
        val liveThread = "thread-live"
        beforeRestart.append(liveThread, Turn("看天气", "晴", "succeeded"))
        val liveEpoch = beforeRestart.epoch(liveThread)
        writeUncertainTurn(listOf(storedRun(liveThread, liveEpoch)), restarted, liveThread, "看天气", message, key)

        val written = restarted.turns(liveThread).single { it.runId == runId }
        assertEquals("unverified", written.status)
        assertEquals(message, written.outcome)
        assertEquals("看天气", written.userText)
    }

    // 重启恢复时:这个时段派出去的那次任务还排着队、一次都没开始执行 → 重新派发,不当成结果不明
    @Test fun onlyARunStillQueuedBeforeItStartedIsRestarted() {
        val queued = StoredRun(RunId("run-queued"), thread, "看天气", RunPhase.Queued, triggerWindowKey = key)
        assertEquals(queued.id, neverStartedScheduledRun(listOf(queued), key)?.id)

        // 开跑过的、善后已标中断的照旧按结果不明交代;别的计划、账本里没有记录的也一样
        assertNull(neverStartedScheduledRun(listOf(queued.copy(phase = RunPhase.Running)), key))
        assertNull(neverStartedScheduledRun(listOf(queued.copy(phase = RunPhase.Interrupted)), key))
        assertNull(neverStartedScheduledRun(listOf(queued.copy(triggerWindowKey = "plan:other")), key))
        assertNull(neverStartedScheduledRun(emptyList(), key))
        assertNull(neverStartedScheduledRun(listOf(queued, queued.copy(id = RunId("duplicate"))), key))
        assertNull(neverStartedScheduledRun(listOf(queued, queued.copy(id = RunId("prior"), phase = RunPhase.Ended)), key))
    }
}
