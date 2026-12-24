package com.waaagh.battery.alarm

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class AlarmTest {
    private fun at(s: String) = LocalDateTime.parse(s).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun typed(keys: String, start: Int = 7 * 60) = TimeDigits(start).apply { keys.forEach { type(it - '0') } }.minutes

    @Test fun keypadKeepsEveryDigit() {
        for (m in 0 until 1440) assertEquals(m, typed("%02d%02d".format(m / 60, m % 60)))
    }

    @Test fun keypadShortcutsAndLimits() {
        assertEquals(7 * 60 + 45, typed("745", 0))            // 7 -> 07
        assertEquals(20 * 60, typed("2", 19 * 60))            // 19 -> 29 is impossible -> 20
        assertEquals(10 * 60 + 5, typed("10705", 0))          // minute tens above 5 are ignored
    }

    @Test fun nextRing() {
        val thursday = at("2026-12-24T08:00:00")
        assertEquals(at("2026-12-24T11:00:00"), Alarm.next(11, 0, 0, thursday))
        assertEquals(at("2026-12-25T08:00:00"), Alarm.next(8, 0, 127, thursday))   // strictly later
        assertEquals(at("2026-12-28T07:00:00"), Alarm.next(7, 0, 1, thursday))     // Mondays
        assertEquals(at("2026-12-31T07:00:00"), Alarm.next(7, 0, 8, thursday))     // this Thursday has passed
    }
}
