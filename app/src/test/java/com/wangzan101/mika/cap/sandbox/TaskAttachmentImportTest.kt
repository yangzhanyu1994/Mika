package com.wangzan101.mika.cap.sandbox

import com.wangzan101.mika.core.workspace.SandboxTree
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class TaskAttachmentImportTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun failedChatBatchAndRetryKeepEarlierFilesAndLeaveOneSuccessfulCopy() = runBlocking {
        val ws = temp.newFolder()
        val inbox = File(ws, "inbox").apply { mkdir() }
        val existing = File(inbox, "note.txt").apply { writeText("earlier") }
        val tree = SandboxTree()

        val readable: () -> java.io.InputStream = { "new".byteInputStream() }
        val broken: () -> java.io.InputStream = { throw IOException("unreadable") }
        repeat(2) {
            val failed = Attachments.importBatch(
                ws, JVM_GATE, tree, { Long.MAX_VALUE }, { 0L },
                sources = { listOf("note.txt" to readable, "broken.txt" to broken) },
            )
            assertEquals(listOf("broken.txt"), failed.rejected)
            assertTrue(failed.added.isEmpty())
            assertEquals(setOf("note.txt"), inbox.list()!!.toSet())
        }
        val staged = Attachments.importBatch(
            ws, JVM_GATE, tree, { Long.MAX_VALUE }, { 0L }, sources = { listOf("note.txt" to readable) },
        )
        assertEquals(listOf("/workspace/inbox/note (2).txt" to 3L), staged.added)
        staged.finish(false)
        assertEquals(setOf("note.txt"), inbox.list()!!.toSet())

        val accepted = Attachments.importBatch(
            ws, JVM_GATE, tree, { Long.MAX_VALUE }, { 0L }, sources = { listOf("note.txt" to readable) },
        )
        accepted.finish(true)
        assertEquals("earlier", existing.readText())
        assertEquals("new", File(inbox, "note (2).txt").readText())
        assertEquals(setOf("note.txt", "note (2).txt"), inbox.list()!!.toSet())
    }

    @Test fun cancelledChatBatchDoesNotLeaveEarlyCopies() = runBlocking {
        val ws = temp.newFolder()
        val abort: () -> java.io.InputStream = { throw CancellationException("send cancelled") }
        val cancelled = runCatching {
            Attachments.importBatch(
                ws, JVM_GATE, SandboxTree(), { Long.MAX_VALUE }, { 0L },
                sources = { listOf("first.txt" to { "first".byteInputStream() }, "second.txt" to abort) },
            )
        }
        assertTrue(cancelled.exceptionOrNull() is CancellationException)
        assertEquals(emptyList<String>(), File(ws, "inbox").list()!!.toList())
    }

    @Test fun collisionNamesReferToTheRightBytesAndRefusedTasksRollBackOnlyTheirOwnCopies() = runBlocking {
        val ws = temp.newFolder()
        val inbox = File(ws, "inbox").apply { mkdir() }
        val earlier = File(inbox, "清单.csv").apply { writeText("original") }
        val items = listOf("A", "B").map { "清单.csv" to temp.newFile().apply { writeText(it) } }
        val tree = SandboxTree()
        val result = Attachments.withTaskFiles(items, ws, JVM_GATE, tree, { true }) { records ->
            records.map { (path, size) ->
                assertEquals(1L, size)
                File(ws, path.removePrefix("/workspace/")).readText()
            }
        }
        assertEquals(listOf("A", "B"), result)
        val before = inbox.list()!!.toSet()
        assertEquals(setOf("清单.csv", "清单 (2).csv", "清单 (3).csv"), before)
        val refused = runCatching {
            Attachments.withTaskFiles(items, ws, JVM_GATE, tree, { true }) { throw IOException("refused") }
        }.exceptionOrNull()
        assertTrue(refused is IOException)
        assertEquals(before, inbox.list()!!.toSet())
        assertEquals("original", earlier.readText())
    }
}
