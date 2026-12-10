package com.wangzan101.mika.core.tool

import com.wangzan101.mika.core.assembly.toolDispatcher
import com.wangzan101.mika.core.calls.PhoneCallPort
import com.wangzan101.mika.core.calls.PhoneCallTask
import com.wangzan101.mika.core.model.Part
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class IncomingCallTaskToolTest {
    @Test fun taskEditsRequireAReadBackAndRejectUnknownOperations() = runTest {
        var mutations = 0
        val port = object : PhoneCallPort {
            override suspend fun state() = buildJsonObject { }
            override suspend fun dial(number: String, simId: String?, task: PhoneCallTask?) = state()
            override suspend fun answer(callId: String) = state()
            override suspend fun hangup(callId: String) = state()
            override suspend fun takeover() = state()
            override suspend fun manageIncomingTask(operation: String, id: String?, expectedSay: String?, say: String?): JsonObject {
                mutations++
                return buildJsonObject { put("ok", true) }
            }
        }
        val d = toolDispatcher(FakeScreen(), phoneCalls = port)
        d.execute(Part.ToolCall("1", "phone_call_manage_tasks", """{"operation":"delete","id":"one"}"""))
        d.execute(Part.ToolCall("2", "phone_call_manage_tasks", """{"operation":"clear"}"""))
        assertEquals(0, mutations)
        d.execute(Part.ToolCall("3", "phone_call_manage_tasks", """{"operation":"edit","id":"one","expected_say":"放门口","say":"放西门"}"""))
        assertEquals(1, mutations)
    }
    @Test fun pickupAcceptsCodeAloneAndValidatesExplicitRestrictions() = runTest {
        var saves = 0
        var received: List<Any?>? = null
        val port = object : PhoneCallPort {
            override suspend fun state() = buildJsonObject { }
            override suspend fun dial(number: String, simId: String?, task: PhoneCallTask?) = state()
            override suspend fun answer(callId: String) = state()
            override suspend fun hangup(callId: String) = state()
            override suspend fun takeover() = state()
            override suspend fun savePickupTask(number: String?, code: String, startMs: Long?, endMs: Long?): JsonObject {
                received = listOf(number, code, if (startMs != null && endMs != null) endMs - startMs else null)
                saves++
                return buildJsonObject { put("ok", true); put("id", "test-task") }
            }
        }
        val d = toolDispatcher(FakeScreen(), phoneCalls = port)
        val args = """{"number":"2025550101","pickupCode":"0123","startAt":"2030-01-02T15:00:00+08:00","endAt":"2030-01-02T17:00:00+08:00"}"""
        val failed = d.execute(Part.ToolCall("1", "phone_call_pickup_task", args.replace("15:00:00+08:00", "15:00:00")))
        assertEquals(JsonPrimitive("invalid_arguments"), failed.content["error"])
        assertEquals(JsonPrimitive("startAt"), failed.content["field"])
        assertEquals(0, saves)
        val receipt = d.execute(Part.ToolCall("2", "phone_call_pickup_task", args))
        assertEquals(JsonPrimitive("test-task"), receipt.content["id"])
        assertEquals(1, saves)
        assertEquals(listOf("2025550101", "0123", 7_200_000L), received)
        val defaulted = d.execute(Part.ToolCall("3", "phone_call_pickup_task", """{"pickupCode":"0123"}"""))
        assertEquals(JsonPrimitive("test-task"), defaulted.content["id"])
        assertEquals(listOf(null, "0123", null), received)
        val incomplete = d.execute(Part.ToolCall("4", "phone_call_pickup_task",
            """{"pickupCode":"0123","startAt":"2030-01-02T15:00:00+08:00"}"""))
        assertEquals(JsonPrimitive("endAt"), incomplete.content["field"])
        assertEquals(2, saves)
        val redacted = com.wangzan101.mika.core.record.Redactor.args(Verb.CallIncomingTask, args, false)
        assertFalse(redacted.contains("0123"))
        assertFalse(redacted.contains("2025550101"))
    }

    @Test fun savesExplicitInstructionsAndRejectsInvalidDuration() = runTest {
        var saved: Triple<String, String, Int>? = null
        val port = object : PhoneCallPort {
            override suspend fun state() = buildJsonObject { }
            override suspend fun dial(number: String, simId: String?, task: PhoneCallTask?) = state()
            override suspend fun answer(callId: String) = state()
            override suspend fun hangup(callId: String) = state()
            override suspend fun takeover() = state()
            override suspend fun saveIncomingTask(target: String, say: String, minutes: Int): JsonObject {
                saved = Triple(target, say, minutes)
                return buildJsonObject { put("ok", true) }
            }
        }
        val dispatcher = toolDispatcher(FakeScreen(), phoneCalls = port)
        val result = dispatcher.execute(Part.ToolCall("1", "phone_call_incoming_task",
            """{"target":"快递员","say":"请放西门快递柜","minutes":1440}"""))
        assertEquals(JsonPrimitive(true), result.content["ok"])
        assertEquals(Triple("快递员", "请放西门快递柜", 1440), saved)
        saved = null
        dispatcher.execute(Part.ToolCall("2", "phone_call_incoming_task",
            """{"target":"快递员","say":"请放西门快递柜","minutes":1441}"""))
        assertNull(saved)
        val defaulted = dispatcher.execute(Part.ToolCall("3", "phone_call_incoming_task",
            """{"target":"顺丰快递员","say":"上门取件码1583"}"""))
        assertEquals(JsonPrimitive(true), defaulted.content["ok"])
        assertEquals(Triple("顺丰快递员", "上门取件码1583", 1440), saved)
    }
}
