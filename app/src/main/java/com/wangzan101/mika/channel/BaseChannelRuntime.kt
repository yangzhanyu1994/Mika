package com.wangzan101.mika.channel

import android.app.Service
import android.content.Context
import android.content.Intent
import android.util.Log
import com.wangzan101.mika.core.run.Channel
import com.wangzan101.mika.core.run.ChannelPeer
import com.wangzan101.mika.core.run.MemoryOwnerIdentity
import com.wangzan101.mika.core.run.OwnerIdentity
import com.wangzan101.mika.settings.FeatureFlags
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Platform boundary: tests exercise the real lifecycle without a service, a network or a task sink. */
internal interface ChannelHost {
    fun quitting(): Boolean
    fun register(channel: Channel, owners: OwnerIdentity): AutoCloseable
    fun watch(changed: () -> Unit): AutoCloseable
    fun start(service: Class<out Service>, failed: (Throwable) -> Unit)
    fun stop(service: Class<out Service>)
}

internal class AndroidChannelHost(private val context: Context) : ChannelHost {
    override fun quitting() = FeatureFlags.get(context).quitRequested()
    override fun register(channel: Channel, owners: OwnerIdentity) = channelTaskGateway(context, owners).start(channel)
    override fun watch(changed: () -> Unit): AutoCloseable {
        val network = ChannelNetworkWatch(context, changed)
        network.start()
        return AutoCloseable { network.stop() }
    }
    override fun start(service: Class<out Service>, failed: (Throwable) -> Unit) =
        context.startChannelService(service, failed)
    override fun stop(service: Class<out Service>) {
        context.stopService(Intent(context, service))
    }
}

/**
 * One binding per runtime. Authentication, message validation, durable cursors and unlock grants
 * stay in each protocol. Never share an identity between registrations, even for the same user.
 */
abstract class BaseChannelRuntime internal constructor(
    private val host: ChannelHost,
    initiallyBound: Boolean,
    protected val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : ChannelRuntime {
    private val status = MutableStateFlow<ChannelConnectionState>(
        if (initiallyBound) ChannelConnectionState.Off else ChannelConnectionState.NeedsBinding,
    )
    val state = status.asStateFlow()
    private var owners: MemoryOwnerIdentity? = null
    private var registeredPeer: ChannelPeer? = null
    private var registration: AutoCloseable? = null
    private var network: AutoCloseable? = null
    private var monitor: Job? = null
    private var retry: ChannelReconnect? = null
    private var pairing = 0L

    protected abstract fun boundPeer(): ChannelPeer?
    protected abstract fun receiving(): Boolean
    protected abstract fun writeEnabled(enabled: Boolean)
    protected abstract fun clearBinding()
    protected open fun stopExtras() = Unit
    internal abstract suspend fun monitorLoop(backoff: ChannelReconnect)

    @Synchronized final override fun sync(): Boolean {
        val peer = boundPeer()
        if (host.quitting() || peer == null || !receiving()) {
            stop()
            return false
        }
        if (registeredPeer != peer) stop()
        if (registration == null) {
            val identity = MemoryOwnerIdentity().apply { replace(peer) }
            val validated = object : OwnerIdentity {
                override fun isOwner(peer: ChannelPeer) = identity.isOwner(peer) && channel.isAlive(peer)
            }
            try {
                registration = host.register(channel, validated)
            } catch (e: Exception) {
                identity.clear()
                throw e
            }
            owners = identity
            registeredPeer = peer
            network = host.watch(::restartMonitor)
        }
        if (monitor?.isActive != true) startMonitor()
        return true
    }

    @Synchronized final override fun stop() {
        owners?.clear()
        owners = null
        registeredPeer = null
        retry = null
        monitor?.cancel()
        stopExtras()
        network?.close()
        network = null
        registration?.close()
        registration = null
        // A later onDestroy must not hide token rejection.
        status.value = if (boundPeer() == null || status.value == ChannelConnectionState.NeedsBinding)
            ChannelConnectionState.NeedsBinding else ChannelConnectionState.Off
    }

    @Synchronized final override fun ensureRunning() {
        if (host.quitting() || !receiving()) return
        val peer = boundPeer() ?: return
        if (monitor?.isActive == true && registeredPeer == peer) return
        host.start(service) {
            status.value = ChannelConnectionState.Failed(it.message ?: it::class.simpleName.orEmpty())
        }
    }

    @Synchronized final override fun setEnabled(enabled: Boolean) {
        if (enabled) {
            writeEnabled(true)
            ensureRunning()
        } else {
            pairing++
            stop()
            try { writeEnabled(false) } finally { host.stop(service) }
        }
    }

    @Synchronized fun unbind() {
        pairing++
        stop()
        status.value = ChannelConnectionState.NeedsBinding
        try { clearBinding() } finally { host.stop(service) }
    }

    /** Only a completed pairing replaces the live account. Unbind/disable wins over late callbacks. */
    @Synchronized protected fun beginPairing(): Long = ++pairing

    protected suspend fun finishPairing(attempt: Long, save: () -> Unit) {
        val caller = currentCoroutineContext()
        synchronized(this) {
            caller.ensureActive()
            if (attempt != pairing) throw CancellationException("Pairing superseded")
            pairing++
            stop()
            try {
                save()
            } catch (e: Exception) {
                host.stop(service)
                throw e
            }
            status.value = ChannelConnectionState.Off
            ensureRunning()
        }
    }

    @Synchronized private fun restartMonitor() {
        if (status.value != ChannelConnectionState.Connected || retry?.stable() != true ||
            !receiving() || monitor?.isActive != true || host.quitting()) return
        startMonitor()
    }

    private fun startMonitor() {
        val previous = monitor
        previous?.cancel()
        val session = ChannelReconnect()
        retry = session
        status.value = ChannelConnectionState.Connecting
        monitor = scope.launch {
            previous?.join()
            monitorLoop(session)
        }
    }

    /** Late callbacks from a cancelled session may neither publish state nor disable a new token. */
    @Synchronized internal fun publish(session: ChannelReconnect, next: ChannelConnectionState): Boolean {
        if (session !== retry) return false
        if (next == ChannelConnectionState.Connected) session.connected()
        status.value = next
        return true
    }

    @Synchronized internal fun rejected(session: ChannelReconnect) {
        if (session !== retry) return
        status.value = ChannelConnectionState.NeedsBinding
        stop()
        try {
            writeEnabled(false)
        } catch (e: Exception) {
            // Stores disable in memory first. Never fall back to accessing the token here.
            Log.w("MikaChannel", "Failed to persist disabled channel", e)
        } finally {
            host.stop(service)
        }
    }
}
