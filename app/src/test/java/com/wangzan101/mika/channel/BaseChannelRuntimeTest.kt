package com.wangzan101.mika.channel

import android.app.Service
import com.wangzan101.mika.core.run.Channel
import com.wangzan101.mika.core.run.ChannelInputSink
import com.wangzan101.mika.core.run.ChannelPeer
import com.wangzan101.mika.core.run.Delivery
import com.wangzan101.mika.core.run.OwnerIdentity
import com.wangzan101.mika.core.run.SendOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BaseChannelRuntimeTest {
    private class Host : ChannelHost {
        val captured = mutableListOf<OwnerIdentity>()
        var active = 0
        var watching = false
        var starts = 0
        var stops = 0
        override fun quitting() = false
        override fun register(channel: Channel, owners: OwnerIdentity): AutoCloseable {
            captured += owners
            active++
            return AutoCloseable { active-- }
        }
        override fun watch(changed: () -> Unit): AutoCloseable {
            watching = true
            return AutoCloseable { watching = false }
        }
        override fun start(service: Class<out Service>, failed: (Throwable) -> Unit) { starts++ }
        override fun stop(service: Class<out Service>) { stops++ }
    }

    private class Runtime(host: Host, scope: CoroutineScope, initial: ChannelPeer) :
        BaseChannelRuntime(host, true, scope) {
        var owner: ChannelPeer? = initial
        var receivingFlag = true
        val sessions = mutableListOf<ChannelReconnect>()
        override val service = Service::class.java
        override val channel = object : Channel {
            override val id = initial.channelId
            override val confirms = false
            // Deliberately leave isAlive=true: a stale identity must fail on its own.
            override fun start(sink: ChannelInputSink): AutoCloseable = error("no real gateway")
            override suspend fun send(peer: ChannelPeer, delivery: Delivery): SendOutcome = error("no sends")
        }
        override fun boundPeer() = owner
        override fun receiving() = receivingFlag
        override fun writeEnabled(enabled: Boolean) { receivingFlag = enabled }
        override fun clearBinding() { owner = null; receivingFlag = false }
        internal override suspend fun monitorLoop(backoff: ChannelReconnect) {
            sessions += backoff
            publish(backoff, ChannelConnectionState.Connected)
            awaitCancellation()
        }

        fun begin() = beginPairing()
        suspend fun awaitPairing(peer: ChannelPeer, attempt: Long = begin()) {
            finishPairing(attempt) { owner = peer; receivingFlag = true }
        }
    }

    @Test fun replacingAndUnbindingRevokesEveryOldGatewayEvenWhenTheSameIdReturns() = runTest {
        for (id in listOf("wechat", "telegram", "discord", "slack")) {
            val host = Host()
            val first = ChannelPeer(id, "one", "dm")
            val second = first.copy(peerId = "two")
            val runtime = Runtime(host, this, first)
            assertTrue(runtime.sync())
            assertTrue(runtime.sync())
            yield()
            val old = host.captured.single()
            val previous = runtime.sessions.single()
            assertTrue(old.isOwner(first))
            assertFalse(old.isOwner(first.copy(channelId = "other")))
            assertFalse(old.isOwner(second))

            runtime.awaitPairing(second)
            assertEquals(1, host.starts)
            assertFalse(old.isOwner(first))
            assertEquals(0, host.active)
            assertTrue(runtime.sync())
            val current = host.captured.last()
            assertFalse(current.isOwner(first))
            assertTrue(current.isOwner(second))
            assertFalse(old.isOwner(second))
            runtime.rejected(previous)
            assertTrue(runtime.receivingFlag)
            assertFalse(runtime.publish(previous, ChannelConnectionState.NeedsBinding))

            runtime.awaitPairing(first)
            assertTrue(runtime.sync())
            assertFalse(old.isOwner(first))
            assertFalse(current.isOwner(second))
            assertTrue(host.captured.last().isOwner(first))
            val attempt = runtime.begin()
            runtime.unbind()
            val late = runCatching { runtime.awaitPairing(second, attempt) }
            assertTrue(late.exceptionOrNull() is CancellationException)
            assertFalse(runtime.sync())
            assertEquals(ChannelConnectionState.NeedsBinding, runtime.state.value)
            assertFalse(host.watching)
            assertEquals(0, host.active)
            assertTrue(host.captured.none { it.isOwner(first) || it.isOwner(second) })
        }
    }

    @Test fun tokenRejectionAndServiceDestructionDoNotRetainOwnerOrLoseBindingWarning() = runTest {
        val host = Host()
        val peer = ChannelPeer("discord", "one", "dm")
        val runtime = Runtime(host, this, peer)
        runtime.sync()
        yield()
        runtime.rejected(runtime.sessions.single())
        runtime.stop()
        assertFalse(runtime.receivingFlag)
        assertEquals(1, host.stops)
        assertFalse(host.captured.single().isOwner(peer))
        assertEquals(ChannelConnectionState.NeedsBinding, runtime.state.value)
        assertFalse(runtime.sync())
        runtime.setEnabled(true)
        assertTrue(runtime.sync())
        runtime.setEnabled(false)
        assertFalse(host.captured.last().isOwner(peer))
        assertFalse(runtime.sync())
        assertEquals(ChannelConnectionState.Off, runtime.state.value)
    }
}
