package com.wangzan101.mika.cap.phonedata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

/** 时间解析与日历全天/本地时区格式化边界测试。 */
class PhoneDataSupportTest {
    private fun inZone(id: String, block: () -> Unit) {
        val prev = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(id))
        try { block() } finally { TimeZone.setDefault(prev) }
    }

    private fun ms(isoLocal: String, zone: ZoneId): Long =
        LocalDateTime.parse(isoLocal).atZone(zone).toInstant().toEpochMilli()

    @Test fun parseTimeHandlesEpochIsoDateAndDstBoundary() {
        assertNull(parseTime(null))
        assertNull(parseTime("   "))
        assertEquals(1_700_000_000_000L, parseTime("1700000000"))
        assertEquals(1_700_000_000_123L, parseTime("1700000000123"))

        inZone("America/New_York") {
            val zone = ZoneId.of("America/New_York")
            // 2026-03-08 是美东夏令时切换日（当天只有 23 小时）
            val spring = parseTimeEnd("2026-03-08")!!
            assertEquals("end of the 23-hour day", ms("2026-03-09T00:00:00", zone) - 1, spring)
            assertEquals(23 * 3_600_000L - 1, spring - parseTime("2026-03-08")!!)
        }
    }

    /** 全天日程存的是 UTC 零点:按 UTC 的日期读回,负时区也不会差一天。 */
    @Test fun allDayCalendarTimeUsesTheStoredUtcDate() {
        val ms = Instant.parse("2026-06-01T00:00:00Z").toEpochMilli()
        inZone("America/New_York") {
            assertEquals("2026-06-01", calendarTime(ms, allDay = true))
            assertEquals("2026-05-31 20:00:00", calendarTime(ms, allDay = false))
        }
        inZone("Asia/Shanghai") {
            assertEquals("2026-06-01", calendarTime(ms, allDay = true))
        }
    }
}
