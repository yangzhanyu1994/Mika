package com.wangzan101.mika.ui

import com.wangzan101.mika.ui.theme.MikaIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {
    private val sampleEntries = listOf(
        SettingsSearchEntry(
            id = "during-work",
            title = "任务运行",
            subtitle = "自主模式、操作节奏、步数上限与声音",
            group = "使用偏好",
            keywords = listOf("lock", "keyguard", "pin", "锁屏", "息屏", "解锁", "凭据"),
            icon = MikaIcons.Sliders,
            onClick = {},
        ),
        SettingsSearchEntry(
            id = "voice-hub",
            title = "语音与播报",
            subtitle = "离线语音包、语音识别、朗读播报、来电与通知",
            group = "账户连接",
            keywords = listOf("voice", "speech", "offline", "sensevoice", "kokoro", "离线", "语音"),
            icon = MikaIcons.Sound,
            onClick = {},
        ),
        SettingsSearchEntry(
            id = "proxy",
            title = "网络代理",
            subtitle = "调模型、下更新、内置浏览器和命令都走它",
            group = "高级与其他",
            keywords = listOf("proxy", "http", "socks", "代理"),
            icon = MikaIcons.Link,
            onClick = {},
        ),
        SettingsSearchEntry(
            id = "computer-mcp",
            title = "连接电脑",
            subtitle = "",
            group = "高级与其他",
            keywords = listOf("mcp", "port", "usb", "端口", "电脑"),
            icon = MikaIcons.Desktop,
            onClick = {},
        ),
    )

    @Test
    fun emptyOrBlankQueryReturnsEmpty() {
        assertTrue(filterSettingsEntries(sampleEntries, "").isEmpty())
        assertTrue(filterSettingsEntries(sampleEntries, "   ").isEmpty())
    }

    @Test
    fun matchesChineseAndEnglishAliases() {
        assertEquals(listOf("during-work"), filterSettingsEntries(sampleEntries, "锁屏").map { it.id })
        assertEquals(listOf("voice-hub"), filterSettingsEntries(sampleEntries, "离线").map { it.id })
        assertEquals(listOf("proxy"), filterSettingsEntries(sampleEntries, "代理").map { it.id })
        assertEquals(listOf("computer-mcp"), filterSettingsEntries(sampleEntries, "端口").map { it.id })
    }

    @Test
    fun matchesCaseInsensitiveAndMultiTermAnd() {
        assertEquals(listOf("voice-hub"), filterSettingsEntries(sampleEntries, "SENSEVOICE").map { it.id })
        assertEquals(listOf("computer-mcp"), filterSettingsEntries(sampleEntries, "mcp 端口").map { it.id })
        assertTrue(filterSettingsEntries(sampleEntries, "mcp 锁屏").isEmpty())
    }

    @Test
    fun prioritizesTitlePrefixOverSubstringAndKeywords() {
        val entries = listOf(
            SettingsSearchEntry("kw", "高级选项", "辅助功能", "其他", listOf("语音"), MikaIcons.Code) {},
            SettingsSearchEntry("sub", "系统能力", "包含语音设置", "其他", emptyList(), MikaIcons.Info) {},
            SettingsSearchEntry("title-contains", "离线语音", "", "其他", emptyList(), MikaIcons.Mic) {},
            SettingsSearchEntry("title-prefix", "语音与播报", "", "其他", emptyList(), MikaIcons.Sound) {},
        )
        assertEquals(
            listOf("title-prefix", "title-contains", "kw", "sub"),
            filterSettingsEntries(entries, "语音").map { it.id },
        )
    }
}
