package com.wangzan101.mika.core.proactive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticeRulesTest {
    @Test fun matchesEnabledRuleAndRespectsPackageFilter() {
        val rules = listOf(
            NoticeRule("1", "妈妈", highlight = true, speak = true, enabled = true),
            NoticeRule("2", "发票", appPackage = "com.ss.android.lark", highlight = true, speak = false, enabled = true),
            NoticeRule("3", "停用词", highlight = true, speak = true, enabled = false),
        )
        val m1 = NoticeRuleMatcher.match(rules, "com.tencent.mm", "妈妈", "晚上回来吃饭吗")
        assertTrue(m1.matched)
        assertTrue(m1.speak)
        assertEquals("妈妈", m1.matchedKeyword)

        val m2WrongPkg = NoticeRuleMatcher.match(rules, "com.tencent.mm", "群聊", "记得开发票")
        assertFalse(m2WrongPkg.matched)

        val m2RightPkg = NoticeRuleMatcher.match(rules, "com.ss.android.lark", "财务群", "记得开发票")
        assertTrue(m2RightPkg.matched)
        assertFalse(m2RightPkg.speak)

        val m3Disabled = NoticeRuleMatcher.match(rules, "com.tencent.mm", "停用词", "测试")
        assertFalse(m3Disabled.matched)
    }

    @Test fun scoresGraphEntitiesWithTitlePriorityAndSkipsSelfOrTinyNames() {
        val hints = listOf(
            GraphEntityHint("我", "fact"),
            GraphEntityHint("A", "fact"),
            GraphEntityHint("李明", "fact"),
            GraphEntityHint("Mika项目", "preference"),
        )
        val titleHit = NoticeGraphScorer.score(hints, "李明发来消息", "讨论Mika项目进展")
        assertEquals("李明", titleHit?.entityName)
        assertEquals(30, titleHit?.boost)

        val bodyHit = NoticeGraphScorer.score(hints, "群通知", "明天确认Mika项目节点")
        assertEquals("Mika项目", bodyHit?.entityName)
        assertEquals(15, bodyHit?.boost)

        assertNull(NoticeGraphScorer.score(hints, "系统通知", "我收到一条消息 A"))
    }
}
