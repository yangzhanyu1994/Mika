package com.wangzan101.mika.core.replay

import com.wangzan101.mika.core.action.ActionExecutor
import com.wangzan101.mika.core.action.ActionRecorder
import com.wangzan101.mika.core.assembly.toolDispatcher
import com.wangzan101.mika.core.gate.ConfirmationGate
import com.wangzan101.mika.core.guard.OperationGuards
import com.wangzan101.mika.core.screenmap.ScreenGraph
import com.wangzan101.mika.core.screenmap.ScreenMapStore
import com.wangzan101.mika.core.screenmap.ScreenNode
import com.wangzan101.mika.core.screenmap.Transition
import com.wangzan101.mika.core.screenmap.TransitionEffect
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayerScreenMapTest {
    private class MemoryScreenMapStore(initial: Map<String, ScreenGraph> = emptyMap()) : ScreenMapStore {
        private val map = initial.toMutableMap()
        var throwOnLoad = false
        override fun load(app: String): ScreenGraph? {
            if (throwOnLoad) error("corrupt")
            return map[app]
        }
        override fun save(app: String, graph: ScreenGraph) {
            map[app] = graph
        }
        override fun apps(): List<String> = map.keys.toList()
    }

    private fun notesGraph(): ScreenGraph {
        val homeNode = ScreenNode(
            id = "home_id",
            app = "com.notes",
            anchors = mapOf("备忘录" to 3, "新建" to 3, "全部笔记" to 3),
            transitions = mapOf(
                "tap|新建|NAVIGATED|editor_id" to Transition("phone_tap", "新建", TransitionEffect.NAVIGATED, "editor_id", count = 2),
            ),
            visits = 3,
            status = "confirmed",
        )
        val editorNode = ScreenNode(
            id = "editor_id",
            app = "com.notes",
            anchors = mapOf("新笔记" to 3, "完成" to 3),
            visits = 3,
            status = "confirmed",
        )
        val settingsNode = ScreenNode(
            id = "settings_id",
            app = "com.notes",
            anchors = mapOf("设置" to 3, "隐私" to 3, "账户" to 3),
            visits = 3,
            status = "confirmed",
        )
        return ScreenGraph(
            "com.notes",
            mapOf("home_id" to homeNode, "editor_id" to editorNode, "settings_id" to settingsNode),
        )
    }

    private fun buildReplayer(s: PagedScreen, store: ScreenMapStore): Replayer {
        val d = toolDispatcher(s).also { it.captureTargets = true }
        return Replayer(
            d,
            ActionExecutor(d, OperationGuards(), ConfirmationGate(), {}, ActionRecorder(Events())),
            gate = {},
            sink = Events(),
            screenMaps = store,
        )
    }

    @Test fun passesBeforeStepViaScreenMapWhenOneBannerTextMissing() = runTest {
        val s = Notes.screen()
        // 缺少「全部笔记」，传统锚点计数(2)不足，但骨架「备忘录 + 新建」在屏图中识别为同一 home 屏
        s.pages["home"] = listOf(Notes.home[0], Notes.home[1])
        val store = MemoryScreenMapStore(mapOf("com.notes" to notesGraph()))
        val out = buildReplayer(s, store).run(RouteChoice(Notes.route(), listOf("屏图识别放行")))
        assertEquals(ReplayOutcome.Completed(3), out)
        assertEquals(listOf("屏图识别放行"), s.typed)
    }

    @Test fun divergesWhenActionLandsOnUnexpectedScreenInMap() = runTest {
        val s = Notes.screen()
        s.pages["settings"] = listOf(
            ui("@s1", "text", "设置", listOf(0, 0, 999, 60), clickable = false),
            ui("@s2", "text", "隐私", listOf(0, 80, 999, 140), clickable = false),
            ui("@s3", "text", "账户", listOf(0, 160, 999, 220), clickable = false),
        )
        // 点「新建」意外跳去了 settings 屏而非 editor 屏
        s.links["home" to "新建"] = "settings"
        val store = MemoryScreenMapStore(mapOf("com.notes" to notesGraph()))
        val out = buildReplayer(s, store).run(RouteChoice(Notes.route(), listOf("不应该输入")))
        assertTrue(out is ReplayOutcome.Diverged)
        val div = out as ReplayOutcome.Diverged
        assertEquals(1, div.done)
        assertTrue(div.executed)
        assertTrue(s.typed.isEmpty())
    }

    @Test fun fallsBackGracefullyWhenScreenMapStoreThrows() = runTest {
        val s = Notes.screen()
        val store = MemoryScreenMapStore().apply { throwOnLoad = true }
        val out = buildReplayer(s, store).run(RouteChoice(Notes.route(), listOf("降级成功")))
        assertEquals(ReplayOutcome.Completed(3), out)
        assertEquals(listOf("降级成功"), s.typed)
    }
}
