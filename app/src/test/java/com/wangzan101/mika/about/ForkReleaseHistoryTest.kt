package com.wangzan101.mika.about

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ForkReleaseHistoryTest {
    @Test fun parsesOnlyVersionEntriesAndStopsAtNextSection() {
        val source = """
            # Project
            ### 近期版本更新说明
            Introductory text.
            #### [v0.1.65](https://example.com/65) · 2026-11-14

            - First update.
            #### [v0.1.64](https://example.com/64) · 2026-11-14

            - Older update.
            ### Other section
            unrelated content
        """.trimIndent()
        val entries = ForkReleaseHistory.parse(source)
        assertEquals(listOf("0.1.65", "0.1.64"), entries.map { it.version })
        assertEquals("- First update.", entries[0].notes)
        assertEquals("- Older update.", entries[1].notes)
        assertTrue(ForkReleaseHistory.parse("no changelog").isEmpty())
    }

    @Test fun staleRemoteCannotHideBundledVersion() {
        val old = ForkReleaseHistory.Entry("0.1.64", "2026-11-14", "remote")
        val newer = ForkReleaseHistory.Entry("0.1.65", "2026-11-14", "bundled")
        val merged = ForkReleaseHistory.merge(listOf(old), listOf(newer, old.copy(notes = "bundled")))
        assertEquals(listOf("0.1.65", "0.1.64"), merged.map { it.version })
        assertEquals("remote", merged.last().notes)
    }

    @Test fun bundledHistoryKeepsTheNewestNotesAndOlderEntries() {
        val source = File("src/main/assets/fork-release-history.md").readText()
        val history = ForkReleaseHistory.parse(source)
        assertTrue(history.size >= 6)
        val versions = history.map { it.version }
        val newestFirst = compareByDescending<String> { it.substringBefore('.').toInt() }
            .thenByDescending { it.split('.')[1].toInt() }
            .thenByDescending { it.substringAfterLast('.').toInt() }
        assertEquals(versions.distinct().sortedWith(newestFirst), versions)
        val currentNotes = history.first { it.version == "0.2.55" }.notes
        listOf("小窗实时接管", "无线调试重新配对", "个人技能回滚", "恢复备份").forEach {
            assertTrue("Missing v0.2.55 note: ${it}", currentNotes.contains(it))
        }
        assertTrue(history.any { it.version == "0.2.54" && it.notes.contains("已锁屏") })
        val channelNotes = history.first { it.version == "0.2.53" }.notes
        assertTrue(channelNotes.contains("Telegram"))
        assertTrue(channelNotes.contains("Discord"))
        assertTrue(channelNotes.contains("Slack"))
        assertTrue(history.any { it.version == "0.2.52" && it.notes.contains("DirectFetch") && it.notes.contains("Ollama") && it.notes.contains("虚拟屏独立唤醒") })
        assertTrue(history.any { it.version == "0.2.51" && it.notes.contains("自动亮屏解锁") && it.notes.contains("使用密码") })
        assertTrue(history.any { it.version == "0.2.50" && it.notes.contains("教 Mika 2.0") && it.notes.contains("草稿可按示范记录找回") })
        assertTrue(history.any { it.version == "0.2.49" && it.notes.contains("今日简报") && it.notes.contains("时间线") })
        assertTrue(history.any { it.version == "0.2.48" && it.notes.contains("Mika Fork-北宇智控") && it.notes.contains("苹果官网风") })
        assertTrue(history.any { it.version == "0.2.47" && it.notes.contains("每日快照") && it.notes.contains("订货助手") })
        assertTrue(history.any { it.version == "0.2.46" && it.notes.contains("知识图谱") })
        assertTrue(history.any { it.version == "0.2.45" && it.notes.contains("小应用") })
        assertTrue(history.any { it.version == "0.2.44" })
        assertTrue(history.any { it.version == "0.2.43" })
        assertTrue(history.any { it.version == "0.2.42" })
        assertTrue(history.any { it.version == "0.2.41" })
        assertTrue(history.any { it.version == "0.2.40" })
        assertTrue(history.any { it.version == "0.2.39" })
        assertTrue(history.any { it.version == "0.2.38" })
        assertTrue(history.any { it.version == "0.2.36" })
        assertTrue(history.any { it.version == "0.2.35" })
        assertTrue(history.any { it.version == "0.2.34" })
        assertTrue(history.any { it.version == "0.2.33" })
        assertTrue(history.any { it.version == "0.2.32" })
        assertTrue(history.any { it.version == "0.2.31" })
        assertTrue(history.any { it.version == "0.2.30" })
        assertTrue(history.any { it.version == "0.2.14" })
        val notes = history.first { it.version == "0.2.37" }.notes
        assertTrue(notes.contains("Kokoro v1.1"))
        assertTrue(notes.contains("流式"))
        assertFalse(notes.contains("do_steps"))
    }
}
