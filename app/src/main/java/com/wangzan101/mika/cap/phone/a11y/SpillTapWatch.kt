package com.wangzan101.mika.cap.phone.a11y

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * One short-lived main-display subscription per screen. Arm and expiry share a lock:
 * an extension either keeps this collector alive or starts a new one, never a dying one.
 * Only the current window can append. A late event after close cannot repopulate history.
 */
internal class SpillTapWatch<T : Any>(
    private val events: Flow<T>,
    private val limit: Int,
    private val now: () -> Long,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : AutoCloseable {
    private class Window(var until: Long)

    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val taps = ArrayDeque<T>()
    private var current: Window? = null
    private var closed = false

    fun arm(until: Long) {
        synchronized(lock) {
            if (closed || until <= now()) return
            current?.let {
                it.until = maxOf(it.until, until)
                return
            }
            val window = Window(until)
            current = window
            // Subscribe before the caller triggers the action, not on a later dispatcher turn.
            scope.launch(start = CoroutineStart.UNDISPATCHED) { observe(window) }
        }
    }

    private suspend fun CoroutineScope.observe(window: Window) {
        val collecting = launch(start = CoroutineStart.UNDISPATCHED) {
            events.collect { tap ->
                synchronized(lock) {
                    if (current === window && now() < window.until) {
                        taps.addLast(tap)
                        if (taps.size > limit) taps.removeFirst()
                    }
                }
            }
        }
        try {
            while (true) {
                val remaining = synchronized(lock) {
                    val left = window.until - now()
                    if (left <= 0 && current === window) current = null
                    left
                }
                if (remaining <= 0) break
                delay(remaining)
            }
        } finally {
            synchronized(lock) { if (current === window) current = null }
            collecting.cancel()
        }
    }

    fun snapshot(): List<T> = synchronized(lock) { taps.toList() }

    override fun close() {
        synchronized(lock) {
            closed = true
            current = null
            taps.clear()
        }
        scope.cancel()
    }
}
