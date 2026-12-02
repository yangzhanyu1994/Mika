package com.wangzan101.mika.core.proactive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class NoticeLifeStateTest {
    private val tracker = NoticeLifeTracker { ZoneOffset.UTC }

    @Test fun extractsPickupCodeAndClearsOnPickedUp() {
        val t0 = 1_700_000_000_000L
        val s1 = tracker.observe(
            NoticeRecord(
                key = "k1", packageName = "com.cainiao.wireless", postedAtMs = t0,
                title = "菜鸟驿站", text = "您的包裹已到南门3号菜鸟驿站，取件码 12-3-4567，请及时取件",
            ),
            appLabel = "菜鸟",
            nowMs = t0,
        )
        assertEquals(1, s1.pickups.size)
        assertEquals("12-3-4567", s1.pickups.first().code)

        // 登录验证码不能误当取件码
        val s2 = tracker.observe(
            NoticeRecord(
                key = "k-otp", packageName = "com.android.mms", postedAtMs = t0 + 1_000L,
                title = "短信", text = "您的登录验证码为 482910，请勿泄露给他人",
            ),
            appLabel = "信息",
            nowMs = t0 + 1_000L,
        )
        assertEquals(1, s2.pickups.size)

        // 签收通知自动清除旧取件码
        val s3 = tracker.observe(
            NoticeRecord(
                key = "k2", packageName = "com.cainiao.wireless", postedAtMs = t0 + 2_000L,
                title = "菜鸟驿站", text = "您的包裹已签收，感谢使用菜鸟驿站",
            ),
            appLabel = "菜鸟",
            nowMs = t0 + 2_000L,
        )
        assertTrue(s3.pickups.isEmpty())
    }

    @Test fun tracksPendingRepliesWithPriorityAndSeenRemoval() {
        val t0 = 1_700_000_000_000L
        tracker.observe(
            NoticeRecord(
                key = "r1", packageName = "com.tencent.mm", postedAtMs = t0,
                title = "张三", text = "今晚吃什么？", conversation = true, group = false,
            ),
            appLabel = "微信",
            canQuickReply = true,
            ruleBoost = 0,
            nowMs = t0,
        )
        val s2 = tracker.observe(
            NoticeRecord(
                key = "r2", packageName = "com.tencent.mm", postedAtMs = t0 + 500L,
                title = "老板", text = "方案发我一下", conversation = true, group = false,
            ),
            appLabel = "微信",
            canQuickReply = true,
            ruleBoost = 25,
            graphMatch = GraphMatch("老板", "fact", boost = 30),
            nowMs = t0 + 500L,
        )
        assertEquals(2, s2.pendingReplies.size)
        assertEquals("老板", s2.pendingReplies.first().sender)
        assertEquals("fact", s2.pendingReplies.first().graphTag)

        val s3 = tracker.onSeen("r2", nowMs = t0 + 1_000L)
        assertEquals(1, s3.pendingReplies.size)
        assertEquals("张三", s3.pendingReplies.first().sender)
    }

    @Test fun aggregatesTodaySpendExcludesIncomeAndResetsNextDay() {
        val day1 = 1_700_000_000_000L
        val day2 = day1 + 24 * 3600_000L
        tracker.observe(
            NoticeRecord(
                key = "sp1", packageName = "com.eg.android.AlipayGphone", postedAtMs = day1,
                title = "支付宝支付", text = "你已成功付款 ¥38.50 给星巴克",
            ),
            appLabel = "支付宝",
            nowMs = day1,
        )
        // 入账/退款不计入支出
        tracker.observe(
            NoticeRecord(
                key = "in1", packageName = "com.eg.android.AlipayGphone", postedAtMs = day1 + 100L,
                title = "退款通知", text = "收到商家退款 ¥20.00 已到账",
            ),
            appLabel = "支付宝",
            nowMs = day1 + 100L,
        )
        val s1 = tracker.observe(
            NoticeRecord(
                key = "sp2", packageName = "com.eg.android.AlipayGphone", postedAtMs = day1 + 200L,
                title = "交易通知", text = "消费支出 12.50元",
            ),
            appLabel = "支付宝",
            nowMs = day1 + 200L,
        )
        assertEquals(2, s1.todaySpend.count)
        assertEquals(51.0, s1.todaySpend.totalYuan, 0.01)

        val sNext = tracker.snapshot(nowMs = day2)
        assertEquals(0, sNext.todaySpend.count)
        assertEquals(0.0, sNext.todaySpend.totalYuan, 0.01)
    }

    @Test fun extractsScheduleHintsAndSupportsDismiss() {
        val t0 = 1_700_000_000_000L
        val s1 = tracker.observe(
            NoticeRecord(
                key = "sch1", packageName = "com.ss.android.lark", postedAtMs = t0,
                title = "飞书日程", text = "明天 14:30 有项目评审会议，请提前准备材料",
            ),
            appLabel = "飞书",
            nowMs = t0,
        )
        assertEquals(1, s1.scheduleHints.size)
        assertFalse(s1.isEmpty)
        val s2 = tracker.dismissSchedule("sch1", nowMs = t0 + 100L)
        assertTrue(s2.scheduleHints.isEmpty())
    }
}
