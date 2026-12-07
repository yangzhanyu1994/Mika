package com.wangzan101.mika.task

import com.wangzan101.mika.core.run.ChannelPeer
import com.wangzan101.mika.core.run.RunOrigin
import com.wangzan101.mika.telegram.TelegramChannel
import com.wangzan101.mika.wechat.WechatChannel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskUnlockPolicyTest {
    private val peer = ChannelPeer(WechatChannel.ID, "owner", "thread")

    /** 只有 [unlocking] 里的渠道声明能解锁,判定交给 [check];别的渠道一律 null。 */
    private fun channels(vararg unlocking: String, check: (ChannelPeer) -> Boolean): (String) -> ((ChannelPeer) -> Boolean)? =
        { id -> check.takeIf { id in unlocking } }

    private val noChannel: (String) -> ((ChannelPeer) -> Boolean)? = { error("must not ask any channel") }

    @Test fun scheduledTasksKeepUnlockWithoutResolvingAnyChannel() {
        val authorized = taskUnlockAuthorization(RunOrigin.Trigger, null, channelUnlock = noChannel)
        assertTrue(requireNotNull(authorized).invoke())
    }

    @Test fun otherTaskOriginsCannotUseChannelPermission() {
        for (origin in listOf(RunOrigin.Ui, RunOrigin.Mcp, RunOrigin.Child)) {
            assertNull(taskUnlockAuthorization(origin, peer, channelUnlock = noChannel))
        }
    }

    @Test fun localTaskPermissionIsIndependentAndRechecked() {
        var enabled = true
        val ui = requireNotNull(taskUnlockAuthorization(RunOrigin.Ui, null, localUnlockEnabled = { enabled }, channelUnlock = noChannel))
        assertTrue(ui())
        enabled = false
        assertFalse(ui())
        assertNull(taskUnlockAuthorization(RunOrigin.Ui, null, localUnlockEnabled = { enabled }, channelUnlock = noChannel))
        assertNull(taskUnlockAuthorization(RunOrigin.Mcp, null, localUnlockEnabled = { true }, channelUnlock = noChannel))
    }

    @Test fun channelsThatDoNotDeclareUnlockNeverReadPermission() {
        val canUnlock = channels(WechatChannel.ID) { error("only the declaring channel may be asked") }
        for (candidate in listOf(null, peer.copy(channelId = "local"), peer.copy(channelId = "mcp"), peer.copy(channelId = "other"))) {
            assertNull(taskUnlockAuthorization(RunOrigin.Channel, candidate, channelUnlock = canUnlock))
        }
    }

    /** 能否解锁看渠道自己的声明,不看渠道 id 是不是某几个写死的值:任何声明了的渠道都按自己的授权走。 */
    @Test fun anyDeclaringChannelAuthorizesByItsOwnPermission() {
        for (id in listOf(WechatChannel.ID, TelegramChannel.ID, "future-channel")) {
            val channelPeer = ChannelPeer(id, "owner", "thread")
            val checked = mutableListOf<ChannelPeer>()
            val authorized = taskUnlockAuthorization(RunOrigin.Channel, channelPeer,
                channelUnlock = channels(id) { checked += it; true })
            assertTrue(requireNotNull(authorized).invoke())
            assertEquals(listOf(channelPeer, channelPeer), checked)
        }
    }

    @Test fun grantingPermissionLaterDoesNotChangeAManualWaitIntoAnUnlockAttempt() {
        var allowed = false
        var checks = 0
        val canUnlock = channels(WechatChannel.ID) { checks++; allowed }
        val waitingTask = taskUnlockAuthorization(RunOrigin.Channel, peer, channelUnlock = canUnlock)
        assertNull(waitingTask)
        assertEquals(1, checks)

        allowed = true
        assertNull(waitingTask)
        assertEquals(1, checks)
        val nextTask = taskUnlockAuthorization(RunOrigin.Channel, peer, channelUnlock = canUnlock)
        assertTrue(requireNotNull(nextTask).invoke())
    }

    @Test fun authorizedChannelTaskRechecksItsPeerAfterPermissionIsRevoked() {
        for (channelPeer in listOf(peer, ChannelPeer(TelegramChannel.ID, "12345", "12345"))) {
            var allowed = true
            val checkedPeers = mutableListOf<ChannelPeer?>()
            val authorized = requireNotNull(taskUnlockAuthorization(RunOrigin.Channel, channelPeer,
                channelUnlock = channels(channelPeer.channelId) { checkedPeers += it; allowed }))
            assertEquals(listOf(channelPeer), checkedPeers)
            assertTrue(authorized())

            allowed = false
            assertFalse(authorized())
            assertEquals(listOf(channelPeer, channelPeer, channelPeer), checkedPeers)
        }
    }
}
