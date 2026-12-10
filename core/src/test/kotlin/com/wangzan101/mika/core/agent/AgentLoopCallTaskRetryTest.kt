package com.wangzan101.mika.core.agent

import com.wangzan101.mika.core.assembly.toolDispatcher
import com.wangzan101.mika.core.calls.PhoneCallPort
import com.wangzan101.mika.core.calls.PhoneCallTask
import com.wangzan101.mika.core.model.ModelReply
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.model.StopReason
import com.wangzan101.mika.core.record.RunEvent
import com.wangzan101.mika.core.replay.Events
import com.wangzan101.mika.core.testing.answerReply
import com.wangzan101.mika.core.tool.FakeScreen
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentLoopCallTaskRetryTest {
    private class Calls : PhoneCallPort {
        var saved = 0
        var managed = 0
        override suspend fun state() = buildJsonObject { put("ok", true) }
        override suspend fun dial(number: String, simId: String?, task: PhoneCallTask?) = state()
        override suspend fun answer(callId: String) = state()
        override suspend fun hangup(callId: String) = state()
        override suspend fun takeover() = state()
        override suspend fun saveIncomingTask(target: String, say: String, minutes: Int) =
            buildJsonObject { saved++; put("ok", true); put("id", "fictional-instruction") }
        override suspend fun manageIncomingTask(operation: String, id: String?, expectedSay: String?, say: String?) =
            buildJsonObject { managed++; put("ok", true) }
    }

    private fun call(id: String, tool: String, args: String) =
        ModelReply(listOf(Part.ToolCall(id, tool, args)), StopReason.ToolUse, null)

    @Test fun correctOnceWithTheOriginalFieldError() = runTest {
        val port = Calls()
        val model = FakeModel(
            call("first", "phone_call_incoming_task", """{"target":"courier","say":"Leave it at the desk","minutes":1441}"""),
            call("second", "phone_call_incoming_task", """{"target":"courier","say":"Leave it at the desk","minutes":60}"""),
            answerReply("Saved for one hour."),
        )
        val loop = AgentLoop(model, toolDispatcher(FakeScreen(), phoneCalls = port), "BASE", reviewFinalAnswer = false)
        assertTrue(loop.run("Save an incoming call task for a courier.") is TaskState.Succeeded)
        assertEquals(1, port.saved)
        val invalid = model.requests[1].flatMap { it.parts }.filterIsInstance<Part.ToolResult>().single { it.callId == "first" }
        val error = Json.parseToJsonElement(invalid.content).jsonObject
        assertEquals(JsonPrimitive("invalid_arguments"), error["error"])
        assertEquals(JsonPrimitive("minutes"), error["field"])
        assertTrue(invalid.content.contains("between 1 and 1440"))
    }

    @Test fun alternatingToolNamesCannotExtendTheCorrectionBudgetAndModelCanExplain() = runTest {
        val port = Calls()
        val events = Events()
        val model = FakeModel(
            call("first", "phone_call_incoming_task", """{"target":"courier"}"""),
            call("second", "phone_call_manage_tasks", """{"operation":"edit","say":"Leave it at the desk"}"""),
            answerReply("I still need the exact task ID."),
        )
        val loop = AgentLoop(model, toolDispatcher(FakeScreen(), phoneCalls = port), "BASE", sink = events, reviewFinalAnswer = false)
        val result = loop.run("Set up a courier incoming call task.") as TaskState.Failed
        assertTrue(result.reason.contains("I still need the exact task ID."))
        assertEquals(3, model.requests.size)
        assertTrue(model.offeredTools.last().isEmpty())
        assertEquals(0, port.saved)
        assertEquals(0, port.managed)
        assertEquals(1, events.all.filterIsInstance<RunEvent.State>().count { it.name == "incoming_task_retry_limit" })
    }

    @Test fun finalTurnCannotRunAnUnofferedMutation() = runTest {
        val port = Calls()
        val model = FakeModel(
            call("first", "phone_call_incoming_task", "{}"),
            call("second", "phone_call_incoming_task", """{"target":"courier"}"""),
            call("third", "phone_call_incoming_task", """{"target":"courier","say":"Leave it at the desk"}"""),
        )
        val loop = AgentLoop(model, toolDispatcher(FakeScreen(), phoneCalls = port), "BASE", reviewFinalAnswer = false)
        assertTrue(loop.run("Save an incoming call task for a courier.") is TaskState.Failed)
        assertEquals(0, port.saved)
        assertFalse(model.offeredTools.last().contains("phone_call_incoming_task"))
        assertEquals(3, model.requests.size)
    }
}
