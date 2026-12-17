package com.wangzan101.mika.core.trigger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class PlanEditorTest {
    private val now = Instant.parse("2026-11-06T00:00:00Z").toEpochMilli()
    private val zone = "Asia/Shanghai"

    private fun draft() = newPlanDraft(now, java.time.ZoneId.of(zone)).copy(content = "check the weather")

    @Test fun createsOneShotWithIndependentIdentityAndMatchingPreview() {
        val input = draft().copy(firstAt = "2026-11-07 08:30")
        val plan = editedTrigger(input, null, "new-plan", "new-thread", now)

        assertEquals("new-plan", plan.id)
        assertEquals("new-thread", plan.threadId)
        assertEquals("check the weather", plan.goal)
        assertEquals(Instant.parse("2026-11-07T00:30:00Z").toEpochMilli(), plan.nextAtMs)
        assertNull(plan.intervalMs)
        assertNull(plan.calendarTime)
        assertTrue(plan.enabled)
        assertEquals(listOf(plan.nextAtMs), upcoming(plan, now, 3))
    }

    @Test fun createsIntervalAndCalendarRulesInTheirOwnZone() {
        val interval = editedTrigger(draft().copy(
            repeat = PlanRepeat.Interval,
            firstAt = "2026-11-07 08:30",
            intervalMinutes = "90",
        ), null, "interval", "thread", now)
        assertEquals(90 * 60_000L, interval.intervalMs)
        assertEquals(
            listOf(interval.nextAtMs, interval.nextAtMs + 90 * 60_000L, interval.nextAtMs + 180 * 60_000L),
            upcoming(interval, now, 3),
        )

        val weekly = editedTrigger(draft().copy(
            repeat = PlanRepeat.Weekly,
            clock = "09:15",
            weekdays = setOf(1, 5),
            zone = "America/New_York",
        ), null, "weekly", "thread", now)
        assertEquals("09:15", weekly.calendarTime)
        assertEquals("America/New_York", weekly.calendarZone)
        assertEquals(listOf(1, 5), weekly.calendarDays)
        assertEquals(3, upcoming(weekly, now, 3).size)
        assertNull(weekly.intervalMs)
    }

    @Test fun calendarEditsRecalculateChangedSchedulesAndElapsedStarts() {
        val first = Instant.parse("2026-11-20T01:00:00Z").toEpochMilli()
        val original = TriggerDefinition(
            "plan", "thread", "goal", first,
            calendarTime = "09:00", calendarZone = zone, calendarDays = listOf(5),
        )
        val draft = original.toPlanDraft()
        val changes = listOf(
            draft.copy(clock = "10:00") to "2026-11-06T02:00:00Z",
            draft.copy(zone = "UTC") to "2026-11-06T09:00:00Z",
            draft.copy(weekdays = setOf(1)) to "2026-11-09T01:00:00Z",
            draft.copy(repeat = PlanRepeat.Daily) to "2026-11-06T01:00:00Z",
        )
        for ((changed, expected) in changes) {
            val edited = editedTrigger(changed, original, "unused", "unused", now)
            assertEquals(Instant.parse(expected).toEpochMilli(), edited.nextAtMs)
        }

        val edited = editedTrigger(draft.copy(content = "new goal"), original, "unused", "unused", first)
        assertEquals(Instant.parse("2026-11-27T01:00:00Z").toEpochMilli(), edited.nextAtMs)
    }

    @Test fun textEditsRetainAWaitingIdleOccurrenceAndDispatchItOnlyOnce() {
        val due = Instant.parse("2026-11-20T00:00:00Z").toEpochMilli()
        val savedAt = due + 30 * 60_000L
        val idleAt = savedAt + 5 * 60_000L
        val original = TriggerDefinition(
            "plan", "thread", "old goal", due, idleOnly = true,
            calendarTime = "08:00", calendarZone = zone,
        )
        val store = MemoryTriggerStore()
        store.upsert(original)
        var idle = false
        val dispatched = mutableListOf<Pair<Long, String>>()
        val engine = TriggerEngine(store, {}, isIdle = { idle }) { trigger, window ->
            dispatched += window.dueAtMs to trigger.goal
        }

        engine.fire(due)
        assertTrue(store.windows().isEmpty())
        val draft = original.toPlanDraft().copy(content = "new goal")
        val edited = editedTrigger(draft, original, "unused", "unused", savedAt)
        assertTrue(store.edit(edited, original))
        assertEquals(due, store.get("plan")!!.nextAtMs)
        engine.fire(savedAt)
        assertTrue(dispatched.isEmpty())

        idle = true
        engine.fire(idleAt)
        engine.fire(idleAt + 1)
        assertEquals(listOf(due to "new goal"), dispatched)
        assertEquals(Instant.parse("2026-11-21T00:00:00Z").toEpochMilli(), store.get("plan")!!.nextAtMs)
    }

    @Test fun changedRulesDoNotReviveAnElapsedIdleOccurrence() {
        val due = Instant.parse("2026-11-20T00:00:00Z").toEpochMilli()
        val now = due + 30 * 60_000L
        val original = TriggerDefinition(
            "plan", "thread", "goal", due, idleOnly = true,
            calendarTime = "08:00", calendarZone = zone,
        )
        val draft = original.toPlanDraft().copy(content = "new goal")
        for (changed in listOf(draft.copy(whenIdle = false), draft.copy(enabled = false), draft.copy(condition = "new condition"))) {
            assertTrue(editedTrigger(changed, original, "unused", "unused", now).nextAtMs > now)
        }
        assertTrue(editedTrigger(draft, original.copy(enabled = false), "unused", "unused", now).nextAtMs > now)
        assertTrue(editedTrigger(draft, original, "unused", "unused", now, preserveFutureCalendarStart = false).nextAtMs > now)
    }

    @Test fun editsWithoutChangingOwnershipOrUnrelatedConditionHistory() {
        val original = TriggerDefinition(
            "plan", "thread", "old", now + 60_000,
            conditionGoal = "price is below 10",
            enabled = false,
            idleOnly = true,
            lastConditionMet = false,
            lastValue = "12",
            baselineValue = "11",
            baselineAtMs = 123,
            lastFiredAtMs = 100,
            cooldownMs = 300_000,
        )
        val edited = editedTrigger(original.toPlanDraft().copy(
            content = "new goal",
            firstAt = "2026-11-08 10:00",
        ), original, "ignored", "ignored", now)

        assertEquals("plan", edited.id)
        assertEquals("thread", edited.threadId)
        assertEquals("new goal", edited.goal)
        assertFalse(edited.enabled)
        assertTrue(edited.idleOnly)
        assertEquals(false, edited.lastConditionMet)
        assertEquals("12", edited.lastValue)
        assertEquals("11", edited.baselineValue)
        assertEquals(123L, edited.baselineAtMs)
        assertEquals(100L, edited.lastFiredAtMs)
    }

    @Test fun changedConditionStartsWithFreshComparisonState() {
        val original = TriggerDefinition(
            "plan", "thread", "goal", now + 60_000,
            conditionGoal = "old condition",
            lastConditionMet = true,
            lastValue = "old",
            baselineValue = "base",
            baselineAtMs = 123,
            lastFiredAtMs = 100,
        )
        val edited = editedTrigger(original.toPlanDraft().copy(condition = "new condition"), original, "x", "y", now)

        assertEquals("new condition", edited.conditionGoal)
        assertNull(edited.lastConditionMet)
        assertNull(edited.lastValue)
        assertNull(edited.baselineValue)
        assertNull(edited.baselineAtMs)
        assertNull(edited.lastFiredAtMs)
    }

    @Test fun fixedReminderUsesOneTextAndRejectsCondition() {
        val reminder = editedTrigger(draft().copy(
            content = "take a break",
            reminder = true,
            firstAt = "2026-11-07 08:30",
        ), null, "reminder", "thread", now)
        assertEquals("take a break", reminder.goal)
        assertEquals("take a break", reminder.reminderText)
        assertNull(reminder.conditionGoal)

        assertInvalid(draft().copy(reminder = true, condition = "something changed"), PlanValidation.ReminderWithCondition)
    }

    @Test fun rejectsInvalidTimesRangesAndWeekdays() {
        assertInvalid(draft().copy(content = " "), PlanValidation.MissingContent)
        assertInvalid(draft().copy(firstAt = "2026-02-30 08:30"), PlanValidation.InvalidFirstTime)
        assertInvalid(draft().copy(firstAt = "2026-11-05 08:30"), PlanValidation.TimeNotFuture)
        assertInvalid(draft().copy(zone = "not/a zone"), PlanValidation.InvalidZone)
        assertInvalid(draft().copy(repeat = PlanRepeat.Interval, intervalMinutes = "0"), PlanValidation.InvalidInterval)
        assertInvalid(draft().copy(repeat = PlanRepeat.Daily, clock = "25:00"), PlanValidation.InvalidClock)
        assertInvalid(draft().copy(repeat = PlanRepeat.Weekly, weekdays = emptySet()), PlanValidation.InvalidWeekdays)
        assertInvalid(draft().copy(condition = "ready", cooldownMinutes = "-1"), PlanValidation.InvalidCooldown)
    }

    @Test fun conditionOptionsAreClearedWithCondition() {
        val original = TriggerDefinition(
            "plan", "thread", "goal", now + 60_000,
            conditionGoal = "ready",
            notifyWhen = ConditionNotify.EachTimeMet,
            cooldownMs = 600_000,
            lastValue = "yes",
        )
        val edited = editedTrigger(original.toPlanDraft().copy(condition = ""), original, "x", "y", now)

        assertNull(edited.conditionGoal)
        assertNull(edited.cooldownMs)
        assertNull(edited.lastValue)
    }

    private fun assertInvalid(input: PlanDraft, expected: PlanValidation) {
        val error = runCatching { editedTrigger(input, null, "id", "thread", now) }.exceptionOrNull()
        assertTrue("expected $expected but got $error", error is PlanValidationException)
        assertEquals(expected, (error as PlanValidationException).reason)
    }
}
