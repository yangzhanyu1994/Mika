package com.wangzan101.mika.core.mcp

import com.wangzan101.mika.core.action.ApprovalSettings
import com.wangzan101.mika.core.action.ConfirmDecision
import com.wangzan101.mika.core.action.Decision
import com.wangzan101.mika.core.action.Origin
import com.wangzan101.mika.core.assembly.toolDispatcher
import com.wangzan101.mika.core.cap.phonedata.PhoneDataPort
import com.wangzan101.mika.core.cap.root.RootPort
import com.wangzan101.mika.core.cap.root.RootRun
import com.wangzan101.mika.core.run.RunProvenance
import kotlinx.serialization.json.jsonPrimitive
import com.wangzan101.mika.core.cap.mcp.McpAnnotations
import com.wangzan101.mika.core.cap.mcp.McpConnection
import com.wangzan101.mika.core.cap.mcp.McpEndpoint
import com.wangzan101.mika.core.cap.mcp.McpResult
import com.wangzan101.mika.core.cap.mcp.McpToolDescriptor
import com.wangzan101.mika.core.cap.mcp.McpTrust
import com.wangzan101.mika.core.record.RunEvent
import com.wangzan101.mika.core.record.RunSink
import com.wangzan101.mika.core.run.Attendance
import com.wangzan101.mika.core.run.MemoryRunStore
import com.wangzan101.mika.core.run.RunEventBus
import com.wangzan101.mika.core.run.RunOrigin
import com.wangzan101.mika.core.run.RunPhase
import com.wangzan101.mika.core.run.RunSpec
import com.wangzan101.mika.core.tool.FakeScreen
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class McpServerTest {
    private class Endpoint : McpEndpoint {
        override val serverId = "fake"
        var calls = 0
        override fun tools() = listOf(
            McpToolDescriptor("read", "Read", buildJsonObject { put("type", "object") }, McpAnnotations(readOnlyHint = true)),
            McpToolDescriptor("send", "Send", buildJsonObject { put("type", "object") }, McpAnnotations(openWorldHint = true)),
        )
        override suspend fun call(name: String, arguments: JsonObject): McpResult { calls++; return McpResult(name) }
    }

    @Test fun lowLevelCallsCannotUseAutonomyToSend() = runBlocking {
        val endpoint = Endpoint()
        val store = MemoryRunStore()
        val server = McpServer({ spec -> toolDispatcher(FakeScreen(), runSpec = spec,
            mcpServers = listOf(McpConnection(endpoint, trust = McpTrust.TrustAnnotations))) }, McpTaskHost { error("not used") }, store,
            approvals = ApprovalSettings { true })
        val session = server.openToolSession("external-thread")
        val events = mutableListOf<RunEvent>()
        session.events.subscribe(object : RunSink { override fun event(e: RunEvent) { events += e } })
        assertEquals(RunOrigin.Mcp, session.spec.provenance.origin)
        assertEquals(Attendance.Unattended, session.spec.provenance.attendance)
        val read = session.call("mcp_fake__read", "{}")
        assertEquals("true", read["ok"].toString())
        val send = session.call("mcp_fake__send", "{}")
        assertEquals("approval_unavailable", send["error"]?.jsonPrimitive?.content)
        assertEquals(1, endpoint.calls)
        assertTrue(events.any { it is RunEvent.Approval && it.tool == "mcp_fake__send" })
        assertTrue(events.any { it is RunEvent.ToolResult })
        session.close()
        assertEquals(RunPhase.Ended, store.get(session.spec.id)?.phase)
        assertFalse(store.get(session.spec.id)?.roundInProgress == true)
    }

    @Test fun restrictedAnnotationsAloneDoNotProveAnExternalCallIsReadOnly() = runBlocking {
        val endpoint = Endpoint()
        val session = McpServer({ spec -> toolDispatcher(FakeScreen(), runSpec = spec,
            mcpServers = listOf(McpConnection(endpoint))) }, McpTaskHost { error("not used") })
            .openToolSession("test")
        val result = session.call("mcp_fake__read", "{}")
        assertEquals("approval_unavailable", result["error"]?.jsonPrimitive?.content)
        assertEquals(0, endpoint.calls)
        session.close()
    }

    @Test fun neitherAttendanceNorAutonomyAuthorizesDeclaredWrites() = runBlocking {
        var calls = 0
        val data = object : PhoneDataPort {
            override suspend fun read(kind: String, args: JsonObject): JsonObject = error("not used")
            override suspend fun write(kind: String, args: JsonObject): JsonObject = error("not used")
            override suspend fun sendSms(to: String, text: String, sim: String?): JsonObject {
                calls++
                return buildJsonObject {}
            }
        }
        val commands = object : RootPort {
            override suspend fun run(command: String, timeoutMs: Long): RootRun {
                calls++
                return RootRun.Denied
            }
        }
        val auto = ApprovalSettings { true }
        val server = McpServer({ spec -> toolDispatcher(FakeScreen(), runSpec = spec, root = commands, phoneData = data) },
            McpTaskHost { error("not used") }, approvals = auto)
        val sms = buildJsonObject { put("to", "test"); put("text", "draft") }
        for (attendance in listOf(Attendance.Present, Attendance.Unattended)) {
            val session = server.openToolSession("fixture", attendance)
            assertEquals("approval_unavailable", session.call("sms_send", sms.toString())["error"]?.jsonPrimitive?.content)
            val result = session.call("root_run_command", """{"command":"synthetic_write_fixture"}""")
            assertEquals("approval_unavailable", result["error"]?.jsonPrimitive?.content)
            session.close()
        }
        val unattended = ConfirmDecision(toolDispatcher(FakeScreen(), phoneData = data), null, approvals = auto,
            provenance = RunProvenance(RunOrigin.Trigger, Attendance.Unattended))
        assertTrue(unattended.judge("sms_send", sms, Origin.Model(1)) is Decision.Denied)
        assertEquals(0, calls)
    }

    @Test fun wholeTaskEntryKeepsMcpOriginAndPushesEvents() {
        var submitted: RunSpec? = null
        val bus = RunEventBus()
        val server = McpServer({ spec -> toolDispatcher(FakeScreen(), runSpec = spec) }, McpTaskHost { spec ->
            submitted = spec
            McpTaskLink(spec.id, bus)
        })
        val link = server.submitTask("查资料", "remote")
        assertEquals(RunOrigin.Mcp, submitted?.provenance?.origin)
        assertEquals(Attendance.Unattended, submitted?.provenance?.attendance)
        val received = mutableListOf<RunEvent>()
        link.events.subscribe(object : RunSink { override fun event(e: RunEvent) { received += e } })
        bus.event(RunEvent.State(1, "progress", "reading"))
        assertEquals(1, received.size)
    }
}
