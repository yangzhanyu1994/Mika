package com.wangzan101.mika.task

import com.wangzan101.mika.core.run.RunId
import com.wangzan101.mika.core.run.ChannelPeer
import com.wangzan101.mika.core.run.RunPhase
import com.wangzan101.mika.core.run.StoredRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class FileRunStateStoreTest {
    @Test fun compactionEvictsOnlyDisposableCompletionsAndNeverReplacesDamage() {
        val dir = Files.createTempDirectory("mika-run-retention").toFile()
        try {
            val file = dir.resolve("runs.json")
            val store = FileRunStateStore(file, java.util.concurrent.Executor { it.run() })
            val live = StoredRun(RunId("live"), "thread", "input", RunPhase.Interrupted)
            val pinned = live.copy(id = RunId("pin"), phase = RunPhase.Ended, triggerWindowKey = "key")
            store.save(live)
            store.save(pinned)
            repeat(233) { store.save(live.copy(id = RunId("done-$it"), phase = RunPhase.Ended)) }
            val loaded = FileRunStateStore(file)
            assertEquals(store.all(), loaded.all())
            assertEquals(202, loaded.all().size)
            assertEquals(live, loaded.get(live.id))
            assertEquals(pinned, loaded.get(pinned.id))
            assertEquals(null, loaded.get(RunId("done-0")))
            file.writeText("bad")
            val damaged = FileRunStateStore(file)
            assertTrue(runCatching { damaged.save(live) }.isFailure)
            assertEquals("bad", file.readText())
            assertEquals("bad", dir.resolve("runs.json.corrupt").readText())
        } finally { dir.deleteRecursively() }
    }

    @Test fun incrementalSaveAndRecoveryIgnoreOnlyTheUnterminatedTail() {
        val dir = Files.createTempDirectory("mika-run-incremental").toFile()
        try {
            val file = dir.resolve("runs.json")
            val store = FileRunStateStore(file)
            val large = StoredRun(RunId("large"), "t", "汉".repeat(100_000), RunPhase.Ended)
            val small = StoredRun(RunId("small"), "t", "目标\n下一行", RunPhase.Queued)
            store.save(large)
            val base = file.length()
            store.save(small)
            assertTrue(file.length() - base in 1L..2_000L)
            file.appendText("{\"id\":\"broken")
            val reopened = FileRunStateStore(file)
            assertEquals(listOf(large, small), reopened.all())
            val ended = small.copy(phase = RunPhase.Ended)
            reopened.save(ended)
            assertEquals(listOf(large, ended), FileRunStateStore(file).all())
            assertFalse(file.readText().contains("broken"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun deferredCompactionKeepsNewestRecordAndDeliveryIdentity() {
        val dir = Files.createTempDirectory("mika-run-compaction").toFile()
        try {
            val file = dir.resolve("runs.json")
            val pending = mutableListOf<Runnable>()
            val store = FileRunStateStore(file, java.util.concurrent.Executor { pending.add(it) }, 1)
            val run = StoredRun(RunId("a"), "t", "目标", RunPhase.Queued, triggerWindowKey = "window")
            store.save(run)
            store.save(run.copy(phase = RunPhase.Running))
            val ended = run.copy(phase = RunPhase.Ended, deliveryId = "delivery", runSucceeded = false)
            store.save(ended)
            val before = file.length()
            pending.single().run()
            assertTrue(file.length() < before)
            assertEquals(listOf(ended), FileRunStateStore(file).all())
            val next = run.copy(id = RunId("b"))
            store.save(next)
            assertEquals(listOf(ended, next), FileRunStateStore(file).all())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun foreignReplacementDoesNotGetOverwrittenOrPublishUnsavedEdits() {
        val dir = Files.createTempDirectory("mika-run-replacement").toFile()
        try {
            val file = dir.resolve("runs.json")
            val store = FileRunStateStore(file)
            val run = StoredRun(RunId("a"), "t", "目标", RunPhase.Queued)
            store.save(run)
            file.appendText("external")
            val before = file.readText()
            assertTrue(runCatching { store.save(run.copy(phase = RunPhase.Ended)) }.isFailure)
            assertEquals(run, store.get(run.id))
            assertEquals(before, file.readText())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun savedReplyAndUnfinishedMarkerSurviveReopen() {
        val dir = Files.createTempDirectory("mika-run-store").toFile()
        try {
            val file = dir.resolve("runs.json")
            val first = FileRunStateStore(file)
            first.save(StoredRun(RunId("run-1"), "thread-1", "任务原话", RunPhase.Aftercare,
                reply = "回答原文", deliveryId = "delivery-1", roundInProgress = true,
                triggerWindowKey = "plan:1000", runSucceeded = false,
                channelPeer = ChannelPeer("wechat", "owner", "thread-1"), channelMessageId = "message-1",
                userText = "明天会下雨吗", followUpId = "followup-1", recordId = "20261107-010203-abc123"))
            val reopened = FileRunStateStore(file)
            assertEquals("回答原文", reopened.get(RunId("run-1"))?.reply)
            assertEquals("delivery-1", reopened.get(RunId("run-1"))?.deliveryId)
            assertEquals("plan:1000", reopened.get(RunId("run-1"))?.triggerWindowKey)
            assertEquals(false, reopened.get(RunId("run-1"))?.runSucceeded)
            assertEquals(ChannelPeer("wechat", "owner", "thread-1"), reopened.get(RunId("run-1"))?.channelPeer)
            assertEquals("message-1", reopened.get(RunId("run-1"))?.channelMessageId)
            assertEquals("明天会下雨吗", reopened.get(RunId("run-1"))?.userText)
            assertEquals("followup-1", reopened.get(RunId("run-1"))?.followUpId)
            assertEquals("20261107-010203-abc123", reopened.get(RunId("run-1"))?.recordId)
            assertEquals(1, reopened.interruptUnfinished().size)
            assertEquals(RunPhase.Interrupted, FileRunStateStore(file).get(RunId("run-1"))?.phase)
            // 账本只记阶段与交付:不存发给模型的上下文(图片、原始参数、密钥都不落盘)
            assertFalse(file.readText().contains("\"context\""))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun oldFileWithContextSnapshotStillLoadsAndDropsIt() {
        val dir = Files.createTempDirectory("mika-run-store").toFile()
        try {
            val file = dir.resolve("runs.json")
            file.writeText("""[{"id":"run-1","threadId":"t","goal":"g","phase":"running","roundInProgress":true,""" +
                """"context":{"messages":[],"summary":null,"userOriginals":[],"atMs":1}}]""")
            val store = FileRunStateStore(file)
            assertEquals(true, store.get(RunId("run-1"))?.roundInProgress)
            assertEquals(null, store.get(RunId("run-1"))?.userText)
            store.save(store.get(RunId("run-1"))!!.copy(phase = RunPhase.Ended))
            assertFalse(file.readText().contains("\"context\""))
        } finally {
            dir.deleteRecursively()
        }
    }

    /** 运行创建时记下的对话代次随账本落盘,重启后还在;这一项之前写下的旧记录按 0 读。 */
    @Test fun conversationEpochSurvivesReopenAndOldRecordsReadAsZero() {
        val dir = Files.createTempDirectory("mika-run-store").toFile()
        try {
            val file = dir.resolve("runs.json")
            FileRunStateStore(file).save(StoredRun(RunId("run-new"), "thread-1", "任务原话", RunPhase.Running, epoch = 2))
            assertEquals(2L, FileRunStateStore(file).get(RunId("run-new"))?.epoch)
            assertTrue(file.readText().contains("\"epoch\":2"))

            file.writeText("""[{"id":"run-old","threadId":"t","goal":"g","phase":"running"}]""")
            assertEquals(0L, FileRunStateStore(file).get(RunId("run-old"))?.epoch)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun legacyUpgradeLeavesCompletedAndNextScheduledIdentitiesDistinct() {
        val dir = kotlin.io.path.createTempDirectory("mika-old-ledger-").toFile()
        try {
            val ledger = dir.resolve("runs.json")
            val preUpgrade = dir.resolve("runs-before-upgrade.json")
            val old = """
                [{"id":"completed","threadId":"chat","goal":"first","phase":"ended","triggerWindowKey":"plan:1000"},
                 {"id":"next","threadId":"chat","goal":"second","phase":"queued","triggerWindowKey":"plan:2000"}]
            """.trimIndent()
            ledger.writeText(old)
            ledger.copyTo(preUpgrade)
            val store = FileRunStateStore(ledger)
            val next = requireNotNull(store.get(RunId("next")))
            store.save(next.copy(userText = "next request"))
            val reopened = FileRunStateStore(ledger)
            assertEquals(RunPhase.Ended, reopened.get(RunId("completed"))?.phase)
            assertEquals("plan:1000", reopened.get(RunId("completed"))?.triggerWindowKey)
            assertEquals(RunPhase.Queued, reopened.get(RunId("next"))?.phase)
            assertEquals("plan:2000", reopened.get(RunId("next"))?.triggerWindowKey)
            assertEquals(old, preUpgrade.readText())
        } finally {
            dir.deleteRecursively()
        }
    }
}
