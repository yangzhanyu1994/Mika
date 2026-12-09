package com.wangzan101.mika.task

import com.wangzan101.mika.core.child.ChildPhase
import com.wangzan101.mika.core.child.ChildRecord
import java.io.IOException
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FileChildRunStoreTest {
    @Test fun failedSaveLeavesTheLastCommittedChildStateIntact() {
        val dir = Files.createTempDirectory("child-write-failure").toFile()
        try {
            val file = dir.resolve("children.json")
            val store = FileChildRunStore(file)
            val old = ChildRecord("child", "parent", ChildPhase.Completed, atMs = 10)
            store.save(old)
            val originalBytes = file.readText()
            assertTrue(dir.resolve("children.json.tmp").mkdir())
            try {
                store.save(ChildRecord("other", "parent", ChildPhase.Completed, atMs = 11))
                fail("Expected a failed write")
            } catch (_: IOException) {
                assertEquals(listOf(old), store.all())
                assertEquals(listOf(old), FileChildRunStore(file).all())
                assertEquals(originalBytes, file.readText())
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun runningChildBecomesUnknownAfterRestart() {
        val file = Files.createTempDirectory("child-test").resolve("children.json").toFile()
        FileChildRunStore(file).save(ChildRecord("child", "parent", ChildPhase.Running, atMs = 10))
        val restored = FileChildRunStore(file)
        assertEquals(ChildPhase.Unknown, restored.get("child")?.phase)
        assertEquals(ChildPhase.Unknown, FileChildRunStore(file).get("child")?.phase)
    }
}
