package com.wangzan101.mika.ui

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.wangzan101.mika.ChineseUi
import com.wangzan101.mika.core.miniapp.AppOrigin
import com.wangzan101.mika.core.miniapp.MiniAppEntry
import com.wangzan101.mika.settings.Prerequisites
import com.wangzan101.mika.ui.theme.MikaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DrawerKnowledgeAndSpacesTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()
    @get:Rule val compose = createComposeRule()

    @Test
    fun groupsStartCollapsedAndDispatchTheirOwnActions() {
        val calls = mutableListOf<String>()
        val spaces = listOf(
            MiniAppEntry("pickup-0001", "取件看板", 1, 1L, 1L, 1L, AppOrigin.Own),
            MiniAppEntry("ledger-0002", "账本", 1, 1L, 1L, 1L, AppOrigin.Own, sidebarPinned = true),
            MiniAppEntry("hidden-0003", "归档空间", 1, 2L, 2L, 2L, AppOrigin.Own, sidebarHidden = true),
        )
        compose.setContent {
            MikaTheme {
                ChatDrawer(
                    Prerequisites.Check(emptyList()), DrawerSections(emptyList(), emptyList()), canSwitch = true,
                    onPlans = {}, onMemory = { calls += "memory" }, onKnowledgeGraph = { calls += "graph" },
                    onOpenMiniApp = { calls += it }, onCreateMiniApp = { calls += "create" }, onSettings = {}, onOpen = {},
                    miniAppEntries = { spaces },
                )
            }
        }

        val list = compose.onNodeWithTag("drawer-list")
        fun toggle(label: String) {
            list.performScrollToNode(hasText(label))
            compose.onNodeWithText(label).performClick()
        }
        fun open(tag: String) {
            list.performScrollToNode(hasTestTag(tag))
            compose.onNodeWithTag(tag).performClick()
        }

        list.performScrollToNode(hasText("空间应用"))
        compose.onNodeWithTag("drawer-view-knowledge-graph").assertDoesNotExist()
        compose.onNodeWithTag("drawer-create-space").assertDoesNotExist()

        toggle("知识图谱")
        open("drawer-view-knowledge-graph")
        open("drawer-memory")
        toggle("知识图谱")
        compose.onNodeWithTag("drawer-view-knowledge-graph").assertDoesNotExist()

        toggle("空间应用")
        compose.onNodeWithTag("drawer-space-hidden-0003").assertDoesNotExist()
        open("drawer-create-space")
        open("drawer-space-pickup-0001")
        open("drawer-space-ledger-0002")
        toggle("空间应用")
        compose.onNodeWithTag("drawer-create-space").assertDoesNotExist()
        compose.onNodeWithTag("drawer-space-ledger-0002").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf("graph", "memory", "create", "pickup-0001", "ledger-0002"), calls) }
    }
}
