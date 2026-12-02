package com.wangzan101.mika.core.proactive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceReplyIntentTest {
    @Test fun parsesReplyDraftCancelAndConfirm() {
        assertEquals(ReplyIntent.Draft("好的，我十分钟后到"), VoiceReplyIntent.parseReplyCommand("回复他：好的，我十分钟后到"))
        assertEquals(ReplyIntent.Draft("没问题"), VoiceReplyIntent.parseReplyCommand("告诉她没问题"))
        assertEquals(ReplyIntent.Cancel, VoiceReplyIntent.parseReplyCommand("不用了"))
        assertEquals(ReplyIntent.Cancel, VoiceReplyIntent.parseReplyCommand("cancel"))
        assertEquals(ReplyIntent.Confirm, VoiceReplyIntent.parseReplyCommand("确认发送"))
        assertEquals(ReplyIntent.Unknown, VoiceReplyIntent.parseReplyCommand("   "))
    }

    @Test fun confirmationCheckRejectsArbitraryUtterances() {
        assertTrue(VoiceReplyIntent.isConfirmation("确认"))
        assertTrue(VoiceReplyIntent.isConfirmation("发吧"))
        assertTrue(VoiceReplyIntent.isConfirmation("Yes"))
        assertFalse(VoiceReplyIntent.isConfirmation("等一下再说"))
        assertFalse(VoiceReplyIntent.isConfirmation("取消"))
    }
}
