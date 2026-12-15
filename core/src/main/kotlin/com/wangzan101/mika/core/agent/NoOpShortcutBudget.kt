package com.wangzan101.mika.core.agent

/** Bound consecutive shortcuts that didn't execute a tool or change state. */
internal class NoOpShortcutBudget {
    private var count = 0
    fun record(): Boolean = ++count >= 4
    fun reset() { count = 0 }
}
