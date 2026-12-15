package com.wangzan101.mika.core.agent

import com.wangzan101.mika.core.assembly.toolDispatcher
import com.wangzan101.mika.core.model.Author
import com.wangzan101.mika.core.model.Capabilities
import com.wangzan101.mika.core.model.ChatModel
import com.wangzan101.mika.core.model.Message
import com.wangzan101.mika.core.model.ModelError
import com.wangzan101.mika.core.model.ModelReply
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.model.Role
import com.wangzan101.mika.core.model.ToolSpec
import com.wangzan101.mika.core.net.RateLimitGovernor
import com.wangzan101.mika.core.testing.answerReply
import com.wangzan101.mika.core.tool.FakeScreen
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test

class ModelCallerRateLimitFailoverTest {
    private class ScriptedModel(
        override val name: String,
        private val behavior: (Int) -> ModelReply,
    ) : ChatModel {
        override val capabilities = Capabilities(toolCalls = true, vision = false, contextTokens = 32_000, reasoning = false)
        var calls = 0
        override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
            calls++
            return behavior(calls)
        }
    }

    private val history = listOf(Message(Role.User, listOf(Part.Text("hi")), Author.User))

    @Before fun resetGovernor() { RateLimitGovernor.reset() }
    @After fun cleanupGovernor() { RateLimitGovernor.reset() }

    @Test fun newTaskReusesPrimaryAfterRealDeadlineWithoutExtendingItOnFallback() = runTest {
        RateLimitGovernor.reset { testScheduler.currentTime }
        val main = ScriptedModel("recover-primary") { n ->
            if (n == 1) throw ModelError.RateLimited(12_000L)
            answerReply("main")
        }
        val backup = ScriptedModel("recover-backup") { answerReply("backup") }
        suspend fun askOnce(): String {
            val caller = ModelCaller(
                main, toolDispatcher(FakeScreen()), null, SpeedFlags.OFF,
                RetryPolicy(maxRetries = 3, jitter = { 0.0 }), {}, { testScheduler.currentTime },
                fallbacks = listOf(backup),
            ).also { it.reset("") }
            return (caller.ask(history, emptyList(), step = 1).parts.single() as Part.Text).text
        }
        assertEquals("backup", askOnce())
        advanceTimeBy(1_000L)
        assertEquals("backup", askOnce())
        assertEquals(11_000L, RateLimitGovernor.remainingMs(main.name))
        advanceTimeBy(11_001L)
        assertEquals("main", askOnce())
        assertEquals(2, main.calls)
        assertEquals(2, backup.calls)
    }

    @Test fun switchesImmediatelyWhenRateLimitWaitExceeds5SecondsAndFallbackExists() = runTest {
        val main = ScriptedModel("m-rate-long") { throw ModelError.RateLimited(12_000L) }
        val backup = ScriptedModel("m-backup-ok") { answerReply("from-backup") }
        val caller = ModelCaller(
            main, toolDispatcher(FakeScreen()), null, SpeedFlags.OFF,
            RetryPolicy(maxRetries = 3, jitter = { 0.0 }), {}, { 0 },
            fallbacks = listOf(backup),
        ).also { it.reset("") }

        val reply = caller.ask(history, emptyList(), step = 1)
        assertEquals("from-backup", (reply.parts.single() as Part.Text).text)
        assertEquals(1, main.calls)
        assertEquals(1, backup.calls)
        assertSame(backup, caller.lastMainUsed)
    }

    @Test fun retriesLocallyWhenRateLimitWaitIsWithin5Seconds() = runTest {
        val main = ScriptedModel("m-rate-short") { n ->
            if (n == 1) throw ModelError.RateLimited(1_000L)
            answerReply("recovered-main")
        }
        val backup = ScriptedModel("m-backup-unused") { answerReply("backup") }
        val caller = ModelCaller(
            main, toolDispatcher(FakeScreen()), null, SpeedFlags.OFF,
            RetryPolicy(maxRetries = 3, jitter = { 0.0 }), {}, { 0 },
            fallbacks = listOf(backup),
        ).also { it.reset("") }

        val reply = caller.ask(history, emptyList(), step = 1)
        assertEquals("recovered-main", (reply.parts.single() as Part.Text).text)
        assertEquals(2, main.calls)
        assertEquals(0, backup.calls)
        assertSame(main, caller.lastMainUsed)
    }

    @Test fun retriesLocallyWhenNoFallbackExistsEvenIfWaitExceeds5Seconds() = runTest {
        val main = ScriptedModel("m-rate-solo") { n ->
            if (n == 1) throw ModelError.RateLimited(8_000L)
            answerReply("recovered-solo")
        }
        val caller = ModelCaller(
            main, toolDispatcher(FakeScreen()), null, SpeedFlags.OFF,
            RetryPolicy(maxRetries = 3, jitter = { 0.0 }), {}, { 0 },
            fallbacks = emptyList(),
        ).also { it.reset("") }

        val reply = caller.ask(history, emptyList(), step = 1)
        assertEquals("recovered-solo", (reply.parts.single() as Part.Text).text)
        assertEquals(2, main.calls)
    }
}
