package com.wangzan101.mika.chat

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpaceRoutingTest {
    @Test fun explicitCreationGoesToWorkButQuestionsDoNot() {
        listOf("把今天的早报做成空间", "帮我做一个小应用：订货助手", "新建空间：早报",
            "新建空间应用：苹果风个人主页", "帮我做一个网页空间：习惯打卡墙",
            "Create a space for my briefing", "Turn today's briefing into a space").forEach {
            assertTrue(it, isExplicitSpaceRequest(it))
        }
        listOf("如何新建空间", "为什么空间不足", "帮我清理存储空间", "创建空间不足怎么办",
            "How can I create a space?", "my disk is out of space").forEach {
            assertFalse(it, isExplicitSpaceRequest(it))
        }
    }
}
