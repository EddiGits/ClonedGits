package com.usage.claudewidget

import com.usage.claudewidget.data.UsageSnapshot
import com.usage.claudewidget.widget.TimeFmt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Guards the Claude and Fable rows while other services are added beside them. */
class ClaudeParserTest {
    @Test fun fiveHourWeekAndFable() {
        val s = UsageSnapshot.parse(
            """{"five_hour":{"utilization":31.0,"resets_at":"2026-12-29T12:00:00+00:00"},
               "seven_day":{"utilization":58.0,"resets_at":"2027-01-02T12:00:00+00:00"},
               "seven_day_fable":null,
               "limits":[{"kind":"session","percent":31,"resets_at":"2026-12-29T12:00:00+00:00"},
                 {"kind":"weekly_all","percent":58,"resets_at":"2027-01-02T12:00:00+00:00"},
                 {"kind":"weekly_scoped","percent":74,"resets_at":"2027-01-02T12:00:00+00:00",
                  "scope":{"model":{"id":null,"displayName":"Fable"},"surface":null}}]}""", 0L,
        )
        assertEquals(31f, s.fiveHour!!.utilization, 0f)
        assertEquals(58f, s.sevenDay.utilization, 0f)
        assertEquals(listOf("Fable only" to 74f), s.extras.map { it.label to it.window.utilization })
    }

    @Test fun planWithoutFiveHourLimit() {
        val week = """"seven_day":{"utilization":58.0,"resets_at":"2027-01-02T12:00:00+00:00"}"""
        listOf(
            """{"five_hour":null,$week}""",
            "{$week}",
            """{"five_hour":{"utilization":0.0,"resets_at":null},$week}""",
            """{"five_hour":{"utilization":null,"resets_at":null},$week}""",
        ).forEach {
            val s = UsageSnapshot.parse(it, 0L)
            assertNull(s.fiveHour)
            assertEquals(58f, s.sevenDay.utilization, 0f)
        }
    }

    @Test fun oldFiveHourFigureNeverComesBack() {
        val now = 1_798_530_000_000L
        assertTrue(UsageSnapshot.fiveHourIsCurrent(31f, now + 1, now))
        assertFalse(UsageSnapshot.fiveHourIsCurrent(31f, now - 1, now)) // stored before the plan changed
        assertFalse(UsageSnapshot.fiveHourIsCurrent(0f, 0L, now))
        assertFalse(UsageSnapshot.fiveHourIsCurrent(-1f, now + 1, now))
    }

    @Test fun widgetShowsTheLargestTimeUnit() {
        val h = 3_600_000L
        assertEquals("3d", TimeFmt.shortResetsIn(80 * h, 0L))
        assertEquals("5h", TimeFmt.shortResetsIn(5 * h + 60_000, 0L))
        assertEquals("12m", TimeFmt.shortResetsIn(12 * 60_000, 0L))
        assertNull(TimeFmt.shortResetsIn(0L, 0L))
    }
}
