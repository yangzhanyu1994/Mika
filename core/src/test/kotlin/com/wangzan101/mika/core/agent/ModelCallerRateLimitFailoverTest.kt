package com.wangzan101.mika.core.agent

import com.wangzan101.mika.core.assembly.toolDispatcher
import com.wangzan101.mika.core.model.AnthropicModel
import com.wangzan101.mika.core.model.Author
import com.wangzan101.mika.core.model.Capabilities
import com.wangzan101.mika.core.model.ChatModel
import com.wangzan101.mika.core.model.Message
import com.wangzan101.mika.core.model.ModelError
import com.wangzan101.mika.core.model.ModelReply
import com.wangzan101.mika.core.model.OpenAiCompatModel
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.model.Role
import com.wangzan101.mika.core.model.StreamingChatModel
import com.wangzan101.mika.core.model.ToolSpec
import com.wangzan101.mika.core.net.RateLimitGovernor
import com.wangzan101.mika.core.testing.answerReply
import com.wangzan101.mika.core.tool.FakeScreen
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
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

    @Test fun http200StreamErrorsDriveRetryAndFallbackForBothAdapters() = runTest {
        MockWebServer().use { server ->
            server.start()
            val root = server.url("/").toString().trimEnd('/')
            val caps = Capabilities(true, false, 32000, false)
            val client = OkHttpClient()
            val models = listOf<StreamingChatModel>(
                AnthropicModel(root, "mock", "test-anthropic-stream", caps, client),
                OpenAiCompatModel("$root/v1", "mock", "test-openai-stream", caps, client),
            )

            for (model in models) for (kind in listOf("overloaded_error", "rate_limit_error")) {
                val label = "${model.name} / $kind"
                fun enqueue() {
                    server.enqueue(MockResponse().setResponseCode(200)
                        .setHeader("Content-Type", "text/event-stream")
                        .setBody("data: {\"type\":\"error\",\"error\":{\"type\":\"$kind\",\"message\":\"test\"}}\n\n"))
                }

                enqueue()
                val failure = runCatching { model.completeStreaming("sys", history, emptyList()) {} }.exceptionOrNull()
                val overload = kind == "overloaded_error"
                if (overload) assertEquals(label, 529, (failure as? ModelError.Server)?.status)
                else assertTrue(label, failure is ModelError.RateLimited)

                val before = server.requestCount
                val attempts = if (overload) 2 else 1
                repeat(attempts) { enqueue() }
                val backup = ScriptedModel("test-backup") { answerReply("recovered") }
                val policy = if (overload) RetryPolicy(maxRetries = 1, jitter = { 0.0 }) else RetryPolicy.NONE
                val caller = ModelCaller(
                    model, toolDispatcher(FakeScreen()), null, SpeedFlags.OFF,
                    policy, {}, { testScheduler.currentTime }, fallbacks = listOf(backup),
                ).also { it.reset("sys") }
                val reply = caller.ask(history, emptyList(), step = 1, onText = {})
                assertEquals(label, "recovered", (reply.parts.single() as Part.Text).text)
                assertSame(backup, caller.lastMainUsed)
                assertEquals(label, 1, backup.calls)
                assertEquals(label, attempts, server.requestCount - before)
            }
        }
    }
}
