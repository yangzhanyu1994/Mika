package com.wangzan101.mika.core.agent

import com.wangzan101.mika.core.assembly.toolDispatcher
import com.wangzan101.mika.core.cap.sandbox.CommandResult
import com.wangzan101.mika.core.cap.sandbox.FakeSandbox
import com.wangzan101.mika.core.model.Author
import com.wangzan101.mika.core.model.ModelReply
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.model.Role
import com.wangzan101.mika.core.model.StopReason
import com.wangzan101.mika.core.run.RunId
import com.wangzan101.mika.core.run.RunInbox
import com.wangzan101.mika.core.run.RunSpec
import com.wangzan101.mika.core.testing.answerReply
import com.wangzan101.mika.core.tool.FakeScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 用户消息和插话带着工作区图片附件时,主模型直接收到 Part.Image(开启看图时),不会只见路径字面而无法识图。 */
class AgentLoopAttachmentImageTest {
    private val jpegHeader = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10)
    private val pngHeader = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A)

    private fun prepareWorkspace(sb: FakeSandbox, threadId: String = "c"): File =
        sb.workspaceDir(threadId).also { ws ->
            File(ws, "inbox").mkdirs()
            File(ws, "inbox/photo.jpg").writeBytes(jpegHeader)
            File(ws, "inbox/steer.png").writeBytes(pngHeader)
            File(ws, "inbox/notes.txt").writeText("plain text notes")
        }

    private fun runLoop(model: FakeModel, sb: FakeSandbox, goal: String, vision: Boolean, inbox: RunInbox = RunInbox()): TaskState {
        val spec = RunSpec(RunId("r-attach"), goal, "c")
        val tools = toolDispatcher(FakeScreen(), visionEnabled = vision, sandbox = sb, workspace = { "c" }, runSpec = spec)
        return runBlocking { AgentLoop(model, tools, "BASE").run(spec, inbox) }
    }

    @Test fun openingImageAttachmentIsSentToVisionModelAsPartImage() {
        val sb = FakeSandbox()
        prepareWorkspace(sb)
        val model = FakeModel(answerReply("这是一个白色路由器"))
        val goal = AttachmentLines.compose("图中是什么", listOf("/workspace/inbox/photo.jpg" to "1 KB"))

        val result = runLoop(model, sb, goal, vision = true)

        assertTrue(result.toString(), result is TaskState.Succeeded)
        assertEquals("无需先调沙箱读图命令,开局第一轮主模型就能收到图", 0, sb.runs.size)
        val userMsg = model.requests.first().withoutRuntime().first { it.author == Author.User }
        val images = userMsg.parts.filterIsInstance<Part.Image>()
        assertEquals(1, images.size)
        assertEquals("image/jpeg", images.single().mime)
    }

    @Test fun openingImageAttachmentIsSkippedWhenVisionIsDisabled() {
        val sb = FakeSandbox()
        prepareWorkspace(sb)
        val model = FakeModel(answerReply("我看不了图"))
        val goal = AttachmentLines.compose("图中是什么", listOf("/workspace/inbox/photo.jpg" to "1 KB"))

        val result = runLoop(model, sb, goal, vision = false)

        assertTrue(result is TaskState.Succeeded)
        val userMsg = model.requests.first().withoutRuntime().first { it.author == Author.User }
        assertEquals(0, userMsg.parts.count { it is Part.Image })
    }

    @Test fun steerImageAttachmentIsSentToVisionModelAsPartImage() {
        val sb = FakeSandbox()
        prepareWorkspace(sb)
        val inbox = RunInbox()
        sb.next = {
            inbox.steer("m-steer", AttachmentLines.compose("补充看这张", listOf("/workspace/inbox/steer.png" to "1 KB")))
            CommandResult(0, false, false, 10, "ok", 0, false)
        }
        val toolStep = ModelReply(listOf(Part.ToolCall("c1", "run_command", """{"command":"echo ok"}""")), StopReason.ToolUse, null)
        val model = FakeModel(toolStep, answerReply("两条图都看清了"))
        val goal = AttachmentLines.compose("图中是什么", listOf("/workspace/inbox/photo.jpg" to "1 KB"))

        val result = runLoop(model, sb, goal, vision = true, inbox = inbox)

        assertTrue(result is TaskState.Succeeded)
        assertEquals(2, model.requests.size)
        val steerMsg = model.requests[1].last { it.role == Role.User && it.author == Author.User }
        val text = (steerMsg.parts.first() as Part.Text).text
        assertTrue(text.contains("补充看这张"))
        val images = steerMsg.parts.filterIsInstance<Part.Image>()
        assertEquals(1, images.size)
        assertEquals("image/png", images.single().mime)
    }

    @Test fun invalidOrTraversalOrNonImageAttachmentsAreIgnoredSafely() {
        val sb = FakeSandbox()
        val ws = prepareWorkspace(sb)
        File(ws.parentFile, "secret.png").writeBytes(pngHeader)
        val model = FakeModel(answerReply("只收到了合法文字附件说明"))
        val goal = AttachmentLines.compose("帮我看下", listOf(
            "/workspace/../secret.png" to "1 KB",
            "/workspace/inbox/notes.txt" to "1 KB",
            "/workspace/inbox/missing.jpg" to "1 KB",
        ))

        val result = runLoop(model, sb, goal, vision = true)

        assertTrue(result is TaskState.Succeeded)
        val userMsg = model.requests.first().withoutRuntime().first { it.author == Author.User }
        assertEquals(0, userMsg.parts.count { it is Part.Image })
    }
}
