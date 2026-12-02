package com.wangzan101.mika.core.proactive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticeUrgentAlertTest {
    @Test
    fun detectsTrafficParkingWarningFromRealScreenshotCase() {
        val hit = NoticeUrgentDetector.detect(
            title = "李总2",
            text = "北京交警通知——小型汽车 京P6AK62 于2026年12月2日7时8分在馨悦南街未按规定停放已被记录，要求立即驶离，未及时驶离将依法处罚。",
        )
        assertNotNull(hit)
        assertEquals(AlertUrgency.Urgent, hit?.urgency)
        assertEquals("traffic", hit?.category)
    }

    @Test
    fun detectsTravelFinanceIncidentAndEmergency() {
        val travel = NoticeUrgentDetector.detect("航旅纵横", "您预订的 CA1234 航班取消，请及时改签")
        val finance = NoticeUrgentDetector.detect("招商银行", "检测到您的尾号8899信用卡存在盗刷风险交易")
        val incident = NoticeUrgentDetector.detect("PagerDuty", "SEV1 server down on api-prod")
        val emergency = NoticeUrgentDetector.detect("气象台", "发布暴雨红色预警，请注意安全")
        assertEquals("travel", travel?.category)
        assertEquals("finance", finance?.category)
        assertEquals("incident", incident?.category)
        assertEquals("emergency", emergency?.category)
    }

    @Test
    fun suppressesOtpAndMarketingOrGroupNoise() {
        assertNull(
            NoticeUrgentDetector.detect(
                "银行验证码",
                "您的验证码是 492018，如发现盗刷或异常交易请致电客服",
                RuleMatch(matched = true, highlight = true, matchedKeyword = "银行"),
            ),
        )
        assertNull(
            NoticeUrgentDetector.detect(
                "天津九号电动车玩家群",
                "Q群管家 @闪电宝宝：九号电动车，九在你身边！",
            ),
        )
        assertNull(
            NoticeUrgentDetector.detect(
                "京东促销",
                "限时秒杀优惠券立减50元，回T退订",
            ),
        )
    }

    @Test
    fun priorityRuleHighlightsAsUrgent() {
        val hit = NoticeUrgentDetector.detect(
            title = "张老板",
            text = "下午三点碰一下项目进度",
            ruleMatch = RuleMatch(matched = true, highlight = true, matchedKeyword = "张老板"),
        )
        assertNotNull(hit)
        assertEquals(AlertUrgency.Urgent, hit?.urgency)
        assertEquals("rule", hit?.category)
    }

    @Test
    fun gateEnforcesDedupAppCooldownUrgentBypassAndDailyReset() {
        val gate = NoticeAlertGate(appCooldownMs = 180_000L, contentDedupMs = 600_000L, dailyCap = 3, urgentDailyCap = 3)
        val day1 = 1_700_000_000_000L

        assertTrue(gate.shouldNotify("k1", "com.chat", day1, "A", "hello", AlertUrgency.Important, day1))
        assertFalse(gate.shouldNotify("k1", "com.chat", day1, "A", "hello", AlertUrgency.Important, day1 + 5_000L))
        assertFalse(gate.shouldNotify("k2", "com.chat", day1 + 5_000L, "B", "world", AlertUrgency.Important, day1 + 10_000L))
        assertTrue(gate.shouldNotify("k3", "com.chat", day1 + 11_000L, "C", "立即驶离", AlertUrgency.Urgent, day1 + 11_000L))
        assertTrue(gate.shouldNotify("k4", "com.chat", day1 + 200_000L, "D", "after cooldown", AlertUrgency.Important, day1 + 200_000L))

        gate.clearKey("k1")
        assertTrue(gate.shouldNotify("k1", "com.other", day1 + 700_000L, "A", "hello", AlertUrgency.Important, day1 + 700_000L))
        assertFalse(gate.shouldNotify("k5", "com.other2", day1 + 710_000L, "E", "over cap", AlertUrgency.Important, day1 + 710_000L))

        val day2 = day1 + 86_400_000L
        assertTrue(gate.shouldNotify("k6", "com.other", day2, "F", "next day", AlertUrgency.Important, day2))
    }
}
