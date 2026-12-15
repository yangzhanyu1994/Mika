package com.wangzan101.mika.task

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskServiceStartTest {
    @Test fun foregroundStartsPromoteBeforeCheckingQuitAndStoppingIfIdle() {
        for (action in listOf(TaskService.ACTION_START, TaskService.ACTION_START_TRIGGER,
            "com.wangzan101.mika.task.START_WORKFLOW", TaskService.ACTION_START_MCP, TaskService.ACTION_START_CHANNEL)) {
            val events = mutableListOf<String>()
            val accepted = TaskService.acceptStart(action, { events += "foreground" },
                { events += "quit"; true }, { events += "stopIfIdle" })
            assertFalse(accepted)
            assertEquals(listOf("foreground", "quit", "stopIfIdle"), events)
        }
    }

    @Test fun ordinaryButtonsAndQueueCommandsDoNotPromoteAnIdleService() {
        for (action in listOf(TaskService.ACTION_APPROVE, TaskService.ACTION_CANCEL, TaskService.ACTION_DRAIN_FOLLOWUPS,
            TaskService.ACTION_ENQUEUE_FOLLOWUP, null)) {
            assertTrue(TaskService.acceptStart(action, { error("unexpected promotion") }, { false }, { error("unexpected stop") }))
        }
    }
}
