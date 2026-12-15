package com.wangzan101.mika.channel

import kotlin.random.Random

/** One per socket loop. A handshake isn't enough evidence that the server can keep us online. */
internal class ChannelReconnect(
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
    private val jitter: (Long) -> Long = { Random.nextLong(it / 4 + 1) },
) {
    private var connectedAt: Long? = null
    private var base = 1_000L

    @Synchronized fun connected() {
        if (connectedAt == null) connectedAt = clock()
    }

    @Synchronized fun stable(): Boolean = connectedAt?.let { clock() - it >= 10_000L } == true

    @Synchronized fun nextDelay(): Long {
        val reset = stable()
        connectedAt = null
        if (reset) base = 1_000L
        val wait = (base + jitter(base)).coerceAtMost(60_000L)
        if (!reset) base = (base * 2).coerceAtMost(60_000L)
        return wait
    }
}
