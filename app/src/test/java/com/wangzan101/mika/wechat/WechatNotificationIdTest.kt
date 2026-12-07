package com.wangzan101.mika.wechat

import com.wangzan101.mika.discord.DiscordService
import com.wangzan101.mika.settings.ChatGptSignInService
import com.wangzan101.mika.slack.SlackService
import com.wangzan101.mika.telegram.TelegramService
import org.junit.Assert.assertEquals
import org.junit.Test

class WechatNotificationIdTest {
    @Test fun foregroundNotificationIdsStayDistinct() {
        val ids = mapOf(
            "WechatService" to WechatService.NOTIFICATION_ID,
            "ChatGptSignInService" to ChatGptSignInService.NOTIFICATION_ID,
            "TelegramService" to TelegramService.NOTIFICATION_ID,
            "DiscordService" to DiscordService.NOTIFICATION_ID,
            "SlackService" to SlackService.NOTIFICATION_ID,
        )
        assertEquals(ids.toString(), ids.size, ids.values.toSet().size)
    }
}
