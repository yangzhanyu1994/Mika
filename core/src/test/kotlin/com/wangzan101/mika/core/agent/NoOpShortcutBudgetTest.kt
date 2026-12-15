package com.wangzan101.mika.core.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoOpShortcutBudgetTest {
    @Test fun repeatedNoOpsAreBoundedButProgressResetsTheBudget() {
        val budget = NoOpShortcutBudget()
        repeat(3) { assertFalse(budget.record()) }
        budget.reset()
        repeat(3) { assertFalse(budget.record()) }
        assertTrue(budget.record())
    }
}
