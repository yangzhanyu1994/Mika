package com.wangzan101.mika.chat

import com.wangzan101.mika.core.model.Part
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResearchHandoffTest {
    @Test fun aCapabilityLimitHandsOffOnceWorthOfWording() {
        assertTrue(replyNeedsWork("帮我看看日历", "聊天模式无法操作你的手机，请切换到工作模式"))
        assertTrue(requestsWorkHandoff(listOf(Part.ToolCall("1", "request_work", "{}")), allowed = true))
        assertFalse(requestsWorkHandoff(listOf(Part.ToolCall("1", "request_work", "{}")), allowed = false))
    }

    @Test fun permissionCancelAndSafetyAreNotAReasonToTryAgain() {
        assertFalse(replyNeedsWork("帮我看看日历", "没有日历权限，无法读取"))
        assertFalse(replyNeedsWork("帮我发消息", "用户取消了这次操作"))
        assertFalse(replyNeedsWork("帮我付款", "这个请求被安全策略拒绝"))
        assertFalse(replyNeedsWork("怎么看日历", "聊天模式无法操作你的手机，请切换到工作模式"))
        assertTrue(replyNeedsWork("帮我给张三发微信", "抱歉，我无法直接打开微信帮您发送消息。"))
        assertTrue(replyNeedsWork("看看我的日程", "我不能访问你的本地日历数据。"))
        assertTrue(replyNeedsWork(
            "今天上午有个上门取件，是顺丰快递，取件码1583，如果接到电话，你来处理一下",
            "这件事我做不到：我接不了电话，也没办法替你和快递员对话。",
        ))
    }
}
