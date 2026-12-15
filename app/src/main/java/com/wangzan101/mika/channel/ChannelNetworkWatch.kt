package com.wangzan101.mika.channel

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network

/** 默认网络换了(断网后恢复、Wi-Fi 和流量切换)时通知渠道重连;第一次注册时的回调不算。 */
class ChannelNetworkWatch(context: Context, private val onChanged: () -> Unit) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private var registered: ConnectivityManager.NetworkCallback? = null

    private inner class Watch : ConnectivityManager.NetworkCallback() {
        private var seen = false
        private var lastChange: Long? = null
        override fun onAvailable(network: Network) {
            val notify = synchronized(this@ChannelNetworkWatch) {
                if (registered !== this@Watch) return
                val now = android.os.SystemClock.elapsedRealtime()
                val fire = seen && lastChange?.let { now - it < 2_000L } != true
                seen = true
                if (fire) lastChange = now
                fire
            }
            // Do not call back into the runtime while holding the watch lock (stop takes both).
            if (notify) onChanged()
        }
    }

    @Synchronized fun start() {
        if (registered != null || manager == null) return
        val watch = Watch()
        registered = watch
        runCatching { manager.registerDefaultNetworkCallback(watch) }.onFailure { registered = null }
    }

    @Synchronized fun stop() {
        val watch = registered ?: return
        registered = null
        runCatching { manager?.unregisterNetworkCallback(watch) }
    }
}
