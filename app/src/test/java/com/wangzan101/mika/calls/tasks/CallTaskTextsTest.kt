package com.wangzan101.mika.calls.tasks

import com.wangzan101.mika.calls.PhoneNumbers
import com.wangzan101.mika.core.trigger.PlanDraft
import com.wangzan101.mika.core.trigger.PlanRepeat
import com.wangzan101.mika.plans.PlanUtterance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class CallTaskTextsTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val fridayMorning = ZonedDateTime.of(2026, 11, 13, 9, 0, 0, 0, zone)

    @Test fun incomingWindowUsesExplicitDateInsteadOfToday() {
        val (start, end) = CallTaskTexts.resolveWindow("2026-11-14 08:00-12:00", fridayMorning)
        assertEquals(ZonedDateTime.of(2026, 11, 14, 8, 0, 0, 0, zone).toInstant().toEpochMilli(), start!!)
        assertEquals(ZonedDateTime.of(2026, 11, 14, 12, 0, 0, 0, zone).toInstant().toEpochMilli(), end!!)
        val (crossStart, crossEnd) = CallTaskTexts.resolveWindow("2026-11-14 08:00 至 2026-11-15 12:00", fridayMorning)
        assertEquals(ZonedDateTime.of(2026, 11, 14, 8, 0, 0, 0, zone).toInstant().toEpochMilli(), crossStart!!)
        assertEquals(ZonedDateTime.of(2026, 11, 15, 12, 0, 0, 0, zone).toInstant().toEpochMilli(), crossEnd!!)
        assertEquals(null to null, CallTaskTexts.resolveWindow("明天下午到后天早上", fridayMorning))
        assertEquals(null to null, CallTaskTexts.resolveWindow("2026-11-14 13:55", fridayMorning))
        assertEquals(null to null, CallTaskTexts.resolveWindow("明天下午1点55分", fridayMorning))
    }

    @Test fun convertingAnExistingTaskToPermanentPreservesInstructionAndDoesNotExpire() {
        val existing = CallAssistantTask("one", CallTaskTexts.KIND_INCOMING, "快递", "快递员", "今天下午",
            startMs = 100, endMs = 200, say = "放门口")
        val changed = existing.copy(say = "放西门", startMs = 300, endMs = 400)
        val permanent = CallTaskParser.applyLifetime(changed, existing, true)
        assertEquals("one", permanent.id)
        assertEquals("放西门", permanent.say)
        assertNull(permanent.startMs)
        assertNull(permanent.endMs)
        assertEquals(CallTaskStatus.ACTIVE, permanent.statusAt(Long.MAX_VALUE))
        val unchanged = CallTaskParser.applyLifetime(changed, existing, false)
        assertEquals(200L, unchanged.endMs!!)
    }

    @Test fun courierSentenceLooksLikeACallTaskAndWeatherDoesNot() {
        assertTrue(CallTaskTexts.looksLike("我今天上午有个快递，快递员打电话来，就让他放门口鲜奶箱"))
        assertTrue(CallTaskTexts.looksLike("帮我打给餐厅，预约周六晚上的位子"))
        assertFalse(CallTaskTexts.looksLike("今天天气怎么样"))
        assertFalse(CallTaskTexts.looksLike("记住我喜欢咖啡"))
    }

    @Test fun morningWindowIsEightToNoonOnTheNamedDay() {
        val (start, end) = CallTaskTexts.resolveWindow("今天 08:00-12:00", fridayMorning)
        assertEquals(ZonedDateTime.of(2026, 11, 13, 8, 0, 0, 0, zone).toInstant().toEpochMilli(), start!!)
        assertEquals(ZonedDateTime.of(2026, 11, 13, 12, 0, 0, 0, zone).toInstant().toEpochMilli(), end!!)
        val morning = CallTaskTexts.resolveWindow("今天上午", fridayMorning)
        assertEquals(start, morning.first)
        assertEquals(end, morning.second)
    }

    @Test fun saturdayDinnerLandsOnTheComingSaturdayEvening() {
        val (start, end) = CallTaskTexts.resolveWindow("周六晚上", fridayMorning)
        assertEquals(ZonedDateTime.of(2026, 11, 14, 18, 0, 0, 0, zone).toInstant().toEpochMilli(), start!!)
        assertEquals(ZonedDateTime.of(2026, 11, 14, 22, 0, 0, 0, zone).toInstant().toEpochMilli(), end!!)
    }

    @Test fun incomingTaskIsActiveOnlyInsideItsWindow() {
        val (start, end) = CallTaskTexts.resolveWindow("今天上午", fridayMorning)
        val task = CallAssistantTask("a", CallTaskTexts.KIND_INCOMING, "今天上午的快递", "快递员", "今天上午",
            start, end, "放门口鲜奶箱")
        assertEquals(CallTaskStatus.ACTIVE, task.statusAt(fridayMorning.toInstant().toEpochMilli()))
        assertEquals(CallTaskStatus.LATER, task.statusAt(start!! - 1))
        assertEquals(CallTaskStatus.DONE, task.statusAt(end!!))
        val dial = task.copy(kind = CallTaskTexts.KIND_DIAL, dialed = false)
        assertEquals(CallTaskStatus.PENDING, dial.statusAt(fridayMorning.toInstant().toEpochMilli()))
        assertEquals(CallTaskStatus.DONE, dial.copy(dialed = true).statusAt(0))
    }

    @Test fun activeIncomingTaskIsMergedIntoThePrompt() {
        val task = CallAssistantTask("a", CallTaskTexts.KIND_INCOMING, "快递", "快递员", "今天上午",
            null, null, "放门口鲜奶箱", "不替我签收付款")
        val prompt = CallTaskTexts.renderIncoming(listOf(task), fridayMorning.toInstant().toEpochMilli(), null)
        assertTrue(prompt.contains("放门口鲜奶箱"))
        assertTrue(prompt.contains("不替我签收付款"))
        assertTrue(prompt.contains("快递员"))
        val numbered = task.copy(target = "+8613800138000", number = "13800138000")
        assertEquals("", CallTaskTexts.renderIncoming(listOf(numbered), 0, "13900000000"))
        assertTrue(CallTaskTexts.renderIncoming(listOf(numbered), 0, "+86 138 0013 8000").contains("放门口鲜奶箱"))
    }

    @Test fun modelJsonBecomesATaskAndResolvesASpokenContact() {
        val parsed = CallTaskParser.fromJson("""
            {"is_task":true,"kind":"incoming","title":"今天上午的快递","target":"快递员",
             "window":"今天上午","say":"请把快递放在门口鲜奶箱","cannot_promise":"不替我签收付款","number":""}
        """.trim(), fridayMorning)
        assertEquals(CallTaskTexts.KIND_INCOMING, parsed!!.kind)
        assertEquals("请把快递放在门口鲜奶箱", parsed.say)
        val withName = CallTaskTexts.attachContact(
            parsed.copy(target = "张三"),
            listOf(PhoneNumbers.Entry("张三", "13800138000"), PhoneNumbers.Entry("李四", "13900000000")),
        )
        assertEquals("张三", withName.target)
        assertEquals("13800138000", withName.number)
        assertNull(CallTaskParser.fromJson("""{"is_task":false}"""))
    }

    @Test fun phoneNumbersMatchCountryCodesWithoutMatchingSuffixes() {
        assertTrue(PhoneNumbers.same("+86 138-0013-8000", "13800138000"))
        assertTrue(PhoneNumbers.same("+65 9123 4567", "91234567"))
        assertTrue(PhoneNumbers.same("0065-9123-4567", "+6591234567"))
        assertFalse(PhoneNumbers.same("800138000", "13800138000"))
        assertFalse(PhoneNumbers.same("112", "13800138000"))
        val hit = PhoneNumbers.resolveName(
            listOf(PhoneNumbers.Entry("张三", "13800138000"), PhoneNumbers.Entry("张三丰", "13900000000")),
            "张三丰",
        )
        assertEquals("13900000000", hit!!.number)
        assertNull(PhoneNumbers.resolveName(
            listOf(PhoneNumbers.Entry("张三", "13800138000"), PhoneNumbers.Entry("张三", "13900000000")),
            "张三",
        ))
    }

    @Test fun planSentenceFillsDailyClockAndContent() {
        val base = PlanDraft(content = "", firstAt = "2026-11-13 10:00", zone = "Asia/Shanghai")
        val next = PlanUtterance.apply("""
            {"is_plan":true,"reminder":true,"content":"如果会下雨就提醒我","repeat":"daily","clock":"08:00","weekdays":[],"condition":"","zone":"Asia/Shanghai"}
        """.trim(), base, fridayMorning)
        assertEquals("如果会下雨就提醒我", next!!.content)
        assertEquals(PlanRepeat.Daily, next.repeat)
        assertEquals("08:00", next.clock)
        assertTrue(next.reminder)
        assertNull(PlanUtterance.apply("""{"is_plan":false}""", base))
    }

    @Test fun tasksRoundTripThroughTheStore() {
        val memory = object : com.wangzan101.mika.calls.tasks.CallTaskBackend {
            var raw: String? = null
            override fun read() = raw
            override fun write(value: String) = true.also { raw = value }
        }
        val store = CallTaskStore(memory, now = { 10L }, newId = { "task1" })
        val saved = store.save(CallAssistantTask("", CallTaskTexts.KIND_INCOMING, "快递", "快递员", "今天上午",
            1L, 2L, "放门口"))
        assertEquals("task1", saved.id)
        val reopened = CallTaskStore(memory)
        assertTrue(reopened.load())
        assertEquals("放门口", reopened.items.value.single().say)
        reopened.markDialed("missing")
        reopened.remove("task1")
        assertTrue(reopened.items.value.isEmpty())
    }

    @Test fun retryReusesExactActiveTaskAndStaleEditDoesNotChangeIt() {
        val memory = object : CallTaskBackend {
            var raw: String? = null
            override fun read() = raw
            override fun write(value: String) = true.also { raw = value }
        }
        var nextId = 0
        val store = CallTaskStore(memory, now = { 100L }, newId = { "task${++nextId}" })
        val parcel = CallAssistantTask("", CallTaskTexts.KIND_INCOMING, "快递", "快递员", say = "放门口", endMs = 1000L)
        val first = store.saveIncomingOnce(parcel)
        val retry = store.saveIncomingOnce(parcel.copy(endMs = 2000L))
        assertTrue(first.second)
        assertFalse(retry.second)
        assertEquals(first.first.id, retry.first.id)
        assertEquals(1000L, retry.first.endMs!!)
        val food = store.saveIncomingOnce(parcel.copy(title = "外卖", target = "外卖员", say = "放前台"))
        assertTrue(food.second)
        assertEquals(2, store.snapshot().size)
        assertFalse(store.editIncoming(first.first.id, "过期内容", null))
        assertEquals(2, store.snapshot().size)
        assertTrue(store.editIncoming(first.first.id, "放门口", "放西门"))
        assertEquals("放西门", store.snapshot().first().say)
        assertTrue(store.editIncoming(food.first.id, "放前台", null))
        assertEquals(1, store.snapshot().size)
        assertTrue(CallTaskTexts.isManagementRequest("把外卖电话交代改成放前台"))
        assertFalse(CallTaskTexts.isManagementRequest("外卖员来电时让他放前台"))
    }

    @Test fun pickupIsSeparateStrictlyMatchedAndConsumedWithoutChangingPermanentRule() {
        val backend = object : CallTaskBackend {
            var raw: String? = null
            override fun read() = raw
            override fun write(value: String) = true.also { raw = value }
        }
        var uid = 0
        val clock = 10_000L
        val store = CallTaskStore(backend, now = { clock }, newId = { "test${++uid}" })
        val original = store.save(CallAssistantTask("", CallTaskTexts.KIND_INCOMING, "通用快递", "快递员", say = "请留言"))
        assertFalse(store.editIncoming(original.id, original.say, "取件码 0123"))
        assertFalse(store.editIncoming(original.id, original.say, null))
        val first = store.savePickupOnce("2025550101", "0123", clock + 500L, clock + 2_000L)
        val retry = store.savePickupOnce("2025550101", "0123", clock + 600L, clock + 2_000L)
        assertTrue(first.second)
        assertFalse(retry.second)
        assertEquals(first.first.id, retry.first.id)
        assertEquals(original, store.snapshot().first())
        assertEquals(2, store.snapshot().size)
        assertNull(store.pickupForCaller(clock, "2025550101"))
        assertNull(store.pickupForCaller(clock + 600L, null))
        assertNull(store.pickupForCaller(clock + 600L, "2025550102"))
        assertNull(store.pickupForCaller(clock + 2_000L, "2025550101"))
        assertEquals("0123", store.pickupForCaller(clock + 600L, "2025550101")?.pickupCode)
        assertFalse(store.incomingPrompt(clock + 600L, "2025550101").contains("0123"))
        assertTrue(store.markPickupUsed(first.first.id, clock + 700L))
        assertFalse(store.markPickupUsed(first.first.id, clock + 800L))
        val reopened = CallTaskStore(backend, now = { clock + 800L })
        assertNull(reopened.pickupForCaller(clock + 800L, "2025550101"))
        assertFalse(reopened.savePickupOnce("2025550101", "0123", clock + 500L, clock + 2_000L).second)
    }

    @Test fun pickupWithJustCodeStartsImmediatelyAndExpiresAfter24Hours() {
        val backend = object : CallTaskBackend {
            var raw: String? = null
            override fun read() = raw
            override fun write(value: String) = true.also { raw = value }
        }
        var clock = 1_000_000L
        val store = CallTaskStore(backend, now = { clock })
        val permanent = store.save(CallAssistantTask("", CallTaskTexts.KIND_INCOMING, "通用快递", "快递员", say = "请留言"))
        val (pickup, created) = store.savePickupOnce(null, "0123", null, null)
        val duration = 86_400_000L
        assertTrue(created)
        assertEquals("", pickup.number)
        assertEquals(clock, pickup.startMs)
        assertEquals(clock + duration, pickup.endMs)
        assertEquals(pickup.id, store.pickupForCaller(clock, null)?.id)
        assertEquals(pickup.id, store.pickupForCaller(clock + duration - 1, "2025550199")?.id)
        assertNull(store.pickupForCaller(clock + duration, "2025550199"))
        clock += 100L
        val retried = store.savePickupOnce(null, "0123", null, null)
        assertFalse(retried.second)
        assertEquals(pickup.endMs, retried.first.endMs)
        assertTrue(runCatching { store.savePickupOnce(null, "0456", null, null) }.isFailure)
        val explicit = store.savePickupOnce("2025550101", "0789", null, null).first
        assertEquals(explicit.id, store.pickupForCaller(clock, "2025550101")?.id)
        assertEquals(pickup.id, store.pickupForCaller(clock, "2025550102")?.id)
        assertFalse(store.incomingPrompt(clock, null).contains("0123"))
        assertTrue(store.markPickupUsed(pickup.id, clock))
        assertNull(CallTaskStore(backend, now = { clock }).pickupForCaller(clock, null))
        assertFalse(store.savePickupOnce(null, "0123", null, null).second)
        assertTrue(store.savePickupOnce(null, "0456", null, null).second)
        assertEquals(permanent, store.snapshot().first())
    }

    @Test fun legacyPickupCodeInGenericRuleIsNotSentToIncomingModel() {
        val row = CallAssistantTask("test", CallTaskTexts.KIND_INCOMING, "快递", "快递员", say = "这单的寄件码是 0123")
        assertTrue(CallTaskTexts.renderIncoming(listOf(row), 100L, null).isBlank())
        val digits = pickupCodePattern("0123")
        assertTrue(digits.containsMatchIn("寄件码是零 幺 二 三。"))
        assertFalse(digits.containsMatchIn("01234"))
    }

    @Test fun evictsOldestDoneTaskWhenAtCapacityPreservingActiveOnes() {
        val memory = object : CallTaskBackend {
            var raw: String? = null
            override fun read() = raw
            override fun write(value: String) = true.also { raw = value }
        }
        var nextId = 0
        var clock = 10_000L
        val store = CallTaskStore(memory, now = { clock }, newId = { "t${++nextId}" })
        // 先写入 30 条已过期任务（endMs = 1000 < clock）
        repeat(CallTaskStore.MAX_TASKS) { idx ->
            store.save(CallAssistantTask("", CallTaskTexts.KIND_INCOMING, "旧$idx", "快递员",
                startMs = 100L + idx, endMs = 1000L + idx, say = "旧交代$idx", createdAtMs = 100L + idx))
        }
        assertEquals(CallTaskStore.MAX_TASKS, store.snapshot().size)
        // 新增一条活跃任务应自动淘汰最旧的已过期条目（t1）
        val added = store.save(CallAssistantTask("", CallTaskTexts.KIND_INCOMING, "顺丰取件", "快递员",
            startMs = clock, endMs = clock + 60_000L, say = "取件码1583"))
        assertEquals(CallTaskStore.MAX_TASKS, store.snapshot().size)
        assertTrue(store.snapshot().any { it.id == added.id })
        assertFalse(store.snapshot().any { it.id == "t1" })

        // 若全部为活跃任务，再溢出则应拒绝
        clock = 200L
        val activeOnly = CallTaskStore(object : CallTaskBackend {
            var raw: String? = null
            override fun read() = raw
            override fun write(value: String) = true.also { raw = value }
        }, now = { clock }, newId = { "a${++nextId}" })
        repeat(CallTaskStore.MAX_TASKS) { idx ->
            activeOnly.save(CallAssistantTask("", CallTaskTexts.KIND_INCOMING, "活$idx", "快递员",
                startMs = 100L, endMs = 50_000L + idx, say = "活跃$idx"))
        }
        val err = runCatching {
            activeOnly.save(CallAssistantTask("", CallTaskTexts.KIND_INCOMING, "溢出", "快递员",
                startMs = 100L, endMs = 60_000L, say = "超额"))
        }.exceptionOrNull()
        assertTrue(err is IllegalArgumentException)
    }
}
