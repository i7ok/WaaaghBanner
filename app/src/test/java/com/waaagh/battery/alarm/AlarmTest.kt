package com.waaagh.battery.alarm

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class AlarmTest {
    private fun at(s: String) = LocalDateTime.parse(s).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test fun wheelStopsOnWholeRowsAndNeverRunsOut() {
        for (m in 0 until 1440) {                                            // every time, many turns away in both directions
            for (turn in -3..3) assertEquals(m / 60, WheelMath.wrap(m / 60 + 24 * turn, 24))
            for (turn in -3..3) assertEquals(m % 60, WheelMath.wrap(m % 60 + 60 * turn, 60))
        }
        assertEquals(59, WheelMath.wrap(-1, 60))
        assertEquals(7, WheelMath.rest(7.4f, 0f))
        assertEquals(8, WheelMath.rest(7.6f, 0f))
        assertEquals(12, WheelMath.rest(7f, 23f))                            // a flick goes on turning
        assertEquals(-33, WheelMath.rest(7f, -9999f))                        // but not for ever
    }

    @Test fun nextRing() {
        val thursday = at("2026-12-24T08:00:00")
        assertEquals(at("2026-12-24T11:00:00"), Alarm.next(11, 0, 0, thursday))
        assertEquals(at("2026-12-25T08:00:00"), Alarm.next(8, 0, 127, thursday))   // strictly later
        assertEquals(at("2026-12-28T07:00:00"), Alarm.next(7, 0, 1, thursday))     // Mondays
        assertEquals(at("2026-12-31T07:00:00"), Alarm.next(7, 0, 8, thursday))     // this Thursday has passed
    }

    @Test fun countdownText() {
        assertEquals("5:00", Timer.text(300_000))
        assertEquals("5:00", Timer.text(299_001))
        assertEquals("4:59", Timer.text(299_000))
        assertEquals("0:01", Timer.text(1))
        assertEquals("0:00", Timer.text(0))
        assertEquals("0:00", Timer.text(-999))
        assertEquals("-0:01", Timer.text(-1_000))
        assertEquals("-0:05", Timer.text(-5_999))
        assertEquals("-1:00:00", Timer.text(-3_600_000))
        for (left in -5_000L..5_000L) {              // the text changes exactly when tick() says, not earlier
            val t = Timer.tick(left)
            assertEquals(Timer.text(left), Timer.text(left - t + 1))
            assert(Timer.text(left) != Timer.text(left - t))
        }
        assertEquals("59:59", Timer.text(3_599_000))
        assertEquals("1:00:00", Timer.text(3_600_000))
        assertEquals("23:59:59", Timer.text(86_399_000))
    }

    @Test fun sleepAlarmRingsOnTheDayTheNightEnds() {
        val h = 60
        assertEquals(127, Alarm.wakeDays(127, 23 * h, 10 * h))
        assertEquals(0b0000010, Alarm.wakeDays(0b0000001, 23 * h, 7 * h))   // Monday night -> Tuesday morning
        assertEquals(0b0000001, Alarm.wakeDays(0b1000000, 23 * h, 7 * h))   // Sunday night -> Monday morning
        assertEquals(0b0111110, Alarm.wakeDays(31, 23 * h, 7 * h))          // Mon-Fri nights -> Tue-Sat mornings
        assertEquals(31, Alarm.wakeDays(31, 1 * h, 9 * h))                  // after midnight: the same day
        // every night, start and end: the alarm is exactly the end of the night that began on that day
        for (day in 0..6) for (start in 0 until 1440 step 45) for (end in 0 until 1440 step 45) {
            if (start == end) continue
            val monday = at("2026-12-28T00:00:00")
            val begin = Alarm.next(start / h, start % h, 1 shl day, monday - 1)
            val finish = Alarm.next(end / h, end % h, 0, begin)
            assertEquals(finish, Alarm.next(end / h, end % h, Alarm.wakeDays(1 shl day, start, end), begin))
        }
    }
}
