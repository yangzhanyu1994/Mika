package com.wangzan101.mika.proactive

import com.wangzan101.mika.core.proactive.NoticeDecision
import com.wangzan101.mika.core.proactive.NoticeFilter
import com.wangzan101.mika.core.proactive.NoticeMessage
import com.wangzan101.mika.core.proactive.NoticeRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class NoticeBriefTimelineTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val day = LocalDate.of(2026, 12, 3)

    private fun ts(hour: Int, minute: Int): Long =
        day.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun labels(pkg: String): String = when (pkg) {
        "com.tencent.mm" -> "微信"
        "com.xingin.xhs" -> "小红书"
        "com.taobao.idlefish" -> "闲鱼"
        "com.jingdong.app.mall" -> "京东"
        "com.netease.mail" -> "网易邮箱"
        "com.ninebot.segway" -> "九号出行"
        else -> pkg
    }

    @Test
    fun buildsTimelineFromMidnightWithPriorityAndAdsLast() {
        val items = listOf(
            BriefItem("1", "com.jingdong.app.mall", ts(8, 10), "京东订单", "京东订单有现金待领取，23:59 过期"),
            BriefItem("2", "com.ninebot.segway", ts(8, 20), "充电完成", "九号出行充电已结束，当前电量100%"),
            BriefItem("3", "com.tencent.mm", ts(8, 30), "李总", "上午10点会议纪要发你了"),
            BriefItem("4", "com.netease.mail", ts(8, 40), "Google", "收到 Google 账户安全提醒，建议查看确认"),
            BriefItem("5", "com.xingin.xhs", ts(12, 15), "私信通知", "小红书收到一条新私信"),
            BriefItem("6", "com.taobao.idlefish", ts(12, 35), "买家消息", "请问这款包邮吗"),
            BriefItem("7", "com.jingdong.app.mall", ts(12, 50), "双十二大促", "限时补贴优惠券马上失效"),
            BriefItem("8", "com.android.mms", ts(13, 10), "银行", "", otp = true),
            // 超过当前时刻 13:52 的记录不得混入
            BriefItem("9", "com.tencent.mm", ts(15, 0), "未来测试", "不应出现"),
        )
        val res = NoticeBrief.buildTimeline(
            items = items,
            selfPackage = "com.wangzan101.mika",
            listenerGranted = true,
            nowMs = ts(13, 52),
            zone = zone,
            labelOf = ::labels,
        )
        assertFalse(res.empty)
        assertEquals("今日简报 · 00:00–13:52", res.title)
        val tl = res.timeline
        assertNotNull(tl)
        tl!!
        assertEquals(8, tl.totalCount)
        assertEquals(2, tl.urgentCount)
        assertEquals(3, tl.messageCount)
        assertEquals(1, tl.normalCount)
        assertEquals(2, tl.adCount)

        assertEquals(2, tl.sections.size)
        val morning = tl.sections[0]
        assertEquals("上午", morning.label)
        assertEquals("06:00–12:00", morning.rangeText)
        assertEquals(
            listOf(BriefPriority.Urgent, BriefPriority.Message, BriefPriority.Normal, BriefPriority.Ad),
            morning.entries.map { it.priority },
        )
        assertEquals("网易邮箱", morning.entries[0].appLabel)
        assertEquals("微信", morning.entries[1].appLabel)
        assertEquals("九号出行", morning.entries[2].appLabel)
        assertEquals("京东", morning.entries[3].appLabel)

        val noon = tl.sections[1]
        assertEquals("中午", noon.label)
        assertEquals("12:00–13:52", noon.rangeText)
        assertEquals(
            listOf(BriefPriority.Urgent, BriefPriority.Message, BriefPriority.Message, BriefPriority.Ad),
            noon.entries.map { it.priority },
        )
        assertTrue(noon.entries[0].summary.contains("脱敏保护"))
        assertFalse(res.body.contains("**"))
    }

    @Test fun briefBudgetReservesTimeForLocalFallback() {
        assertEquals(6_000L, NoticeBrief.aiBudgetMs(0L))
        assertEquals(500L, NoticeBrief.aiBudgetMs(7_500L))
        assertEquals(0L, NoticeBrief.aiBudgetMs(9_000L))
    }

    @Test fun credentialsAreNotInTitleBodyDedupKeyOrModelFallback() {
        val log = NoticeBriefLog()
        for (marker in listOf("验证码", "动态码", "安全码", "口令", "密码", "PIN", "CVV", "Passcode", "Password", "OTP")) {
            val item = NoticeBrief.accept("self", "example.test", "$marker 456789", "secret", ts(9, 0))!!
            assertTrue(item.otp)
            assertTrue(item.title.isEmpty() && item.text.isEmpty())
            assertFalse("456789" in item.id)
            assertTrue(NoticeBrief.forModel(listOf(item)).isEmpty())
        }
        val old = BriefItem("example.test|456789|otp|1", "example.test", ts(9, 0), "456789", "secret", true)
        val unflagged = old.copy(id = "old", text = "动态码", otp = false)
        log.add(old)
        assertFalse("456789" in log.between(0, Long.MAX_VALUE).toString())
        val ad = BriefItem("ad", "example.test", ts(10, 0), "优惠券", "普通商品")
        assertEquals(listOf(ad), NoticeBrief.forModel(listOf(old, unflagged, ad)))
        val local = NoticeBrief.summarize(BriefSlot.AllDay, listOf(old), "self", true, true, false)
        assertFalse("456789" in local.body)
    }

    @Test
    fun messagingStyleFallbackSaidAndFilterKeep() {
        val record = NoticeRecord(
            key = "0|com.tencent.mm|1|null|10",
            packageName = "com.tencent.mm",
            postedAtMs = ts(9, 0),
            title = "",
            text = "",
            messages = listOf(NoticeMessage("张三", "早上文件看到了吗", ts(9, 0))),
            conversation = true,
        )
        assertEquals("张三: 早上文件看到了吗", record.said)
        assertEquals(
            NoticeDecision.Keep,
            NoticeFilter.decide(record, whitelist = setOf("com.tencent.mm"), blocked = emptySet()),
        )
    }

    @Test
    fun presetIncludesWechatXhsAndIdlefish() {
        assertTrue("com.tencent.mm" in ProactiveRuntime.PRESET_COMMON_PACKAGES)
        assertTrue("com.xingin.xhs" in ProactiveRuntime.PRESET_COMMON_PACKAGES)
        assertTrue("com.taobao.idlefish" in ProactiveRuntime.PRESET_COMMON_PACKAGES)
    }
}
