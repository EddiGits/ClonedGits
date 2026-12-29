package com.usage.claudewidget

import com.usage.claudewidget.data.UsageSnapshot
import org.junit.Assert.assertEquals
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
        assertEquals(31f, s.fiveHour.utilization, 0f)
        assertEquals(58f, s.sevenDay.utilization, 0f)
        assertEquals(listOf("Fable only" to 74f), s.extras.map { it.label to it.window.utilization })
    }
}
