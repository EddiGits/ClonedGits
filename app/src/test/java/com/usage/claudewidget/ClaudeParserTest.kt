package com.usage.claudewidget

import com.usage.claudewidget.data.UsageSnapshot
import com.usage.claudewidget.widget.ResetTime
import com.usage.claudewidget.widget.TimeFmt
import com.usage.claudewidget.widget.UsageLevel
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
                  "scope":{"model":{"id":null,"display_name":"Fable"},"surface":null}}]}""", 0L,
        )
        assertEquals(31f, s.fiveHour!!.utilization, 0f)
        assertEquals(58f, s.sevenDay.utilization, 0f)
        assertEquals(listOf("Fable" to 74f), s.extras.map { it.label to it.window.utilization })
    }

    private fun extras(limits: String, topLevel: String = "") = UsageSnapshot.parse(
        """{"seven_day":{"utilization":58.0,"resets_at":"2027-01-02T12:00:00+00:00"}$topLevel,"limits":[$limits]}""", 0L,
    ).extras.map { it.label to it.window.utilization }

    private fun limit(kind: String, scope: String, percent: Int = 7) =
        """{"kind":"$kind","percent":$percent,"resets_at":"2027-01-02T12:00:00+00:00","scope":$scope}"""

    @Test fun fableIsFoundHoweverItIsSpelled() {
        listOf(
            """{"model":{"id":null,"display_name":"Fable"}}""", """{"model":{"displayName":"Fable"}}""",
            """{"model":{"name":"Fable"}}""", """{"model":{"id":"claude-fable-5","display_name":null}}""",
            """{"model":"Fable"}""", "\"Fable\"",
            // A model limit that doesn't say which model is Fable's.
            """{"model":{"id":null}}""", """{"tier":"x"}""", "null", "{}",
        ).forEach { assertEquals(it, listOf("Fable" to 7f), extras(limit("weekly_scoped", it))) }
        assertEquals(listOf("Fable" to 7f), extras(limit("weekly_fable", "null")))
    }

    @Test fun namedFableWinsOverAnUnnamedLimit() {
        val both = limit("weekly_scoped", "null", 3) + "," + limit("weekly_scoped", """{"model":{"display_name":"Fable"}}""", 75)
        assertEquals(listOf("Fable" to 75f), extras(both))
    }

    @Test fun nothingElseGetsARow() {
        val window = """{"utilization":60.0,"resets_at":"2027-01-02T12:00:00+00:00"}"""
        assertEquals(
            emptyList<Any>(),
            extras(
                listOf(
                    limit("paper_lantern", "null"), limit("session", "null"), limit("weekly_all", "null"),
                    limit("weekly_scoped", """{"model":null,"surface":"lantern"}"""),
                    limit("weekly_scoped", """{"model":{"display_name":"Opus"}}"""),
                ).joinToString(","),
                ""","paper_lantern":$window,"seven_day_paper_lantern":$window,"seven_day_fable":null""",
            ),
        )
    }

    @Test fun fableInBothPlacesIsOneRow() {
        val window = """{"utilization":21.0,"resets_at":"2027-01-02T12:00:00+00:00"}"""
        assertEquals(
            listOf("Fable" to 21f),
            extras(limit("weekly_scoped", """{"model":{"display_name":"Fable"}}""", 21), ""","seven_day_fable":$window"""),
        )
    }

    @Test fun aPeriodHasItsDaysOrHours() {
        val h = 3_600_000L
        assertEquals(listOf(5, 24, 7, 28, 30, 31, null), listOf(5 * h, 24 * h, 168 * h, 28 * 24 * h, 30 * 24 * h, 31 * 24 * h - h, 0L).map(TimeFmt::parts))
        assertEquals(7, TimeFmt.resetTime(3 * 24 * h, 0L, periodMs = 168 * h)!!.parts)
    }

    @Test fun resetTimeIsSoonInItsLastDay() {
        val h = 3_600_000L
        assertEquals(ResetTime("1d", soon = false, left = "1d 0h"), TimeFmt.resetTime(24 * h, 0L))
        assertEquals(ResetTime("23h", soon = true, left = "23h 59m"), TimeFmt.resetTime(24 * h - 1, 0L))
        assertEquals(ResetTime("now", soon = true), TimeFmt.resetTime(5 * h, 6 * h))
        assertNull(TimeFmt.resetTime(0L, 5 * h))
    }

    @Test fun theTimeBarFillsTowardTheEnd() {
        val day = 86_400_000L
        fun reset(left: Long) = TimeFmt.resetTime(1 + left, 1L, periodMs = 10 * day)!!
        assertEquals(listOf(0, 40, 95, 100), listOf(10 * day, 6 * day, day / 2, 5L).map { reset(it).gonePct })
        assertEquals(listOf(false, true), listOf(day, day - 1).map { TimeFmt.isNearEnd(reset(it).leftPct!!, 10) })
        assertEquals(listOf(false, true), listOf(3 * day, 2 * day).map { TimeFmt.isNearEnd(reset(it).leftPct!!, 25) })
        assertNull(TimeFmt.resetTime(day, 1L)!!.gonePct)
    }

    @Test fun timeLeftIsAShareOfThePeriod() {
        val day = 86_400_000L
        assertEquals(
            listOf(100, 50, 14, 0, null),
            listOf(7 * day to 7 * day, 7 * day / 2 to 7 * day, day to 7 * day, 5L to 7 * day, day to 0L)
                .map { (left, period) -> TimeFmt.resetTime(1 + left, 1L, periodMs = period)!!.leftPct },
        )
    }

    @Test fun shortLimitIsSoonOnlyInItsLastHour() {
        val h = 3_600_000L
        assertEquals(ResetTime("4h", soon = false, left = "4h 0m"), TimeFmt.resetTime(4 * h, 0L, shortLimit = true))
        assertEquals(ResetTime("59m", soon = true), TimeFmt.resetTime(h - 1, 0L, shortLimit = true))
        assertEquals(
            listOf(true, true, false, false, false),
            listOf("ChatGPT 5-hour", "ChatGPT daily", "ChatGPT weekly", "Manus credits", "ChatGPT").map(TimeFmt::isShortLimit),
        )
    }

    @Test fun barColorFollowsTheShareUsed() {
        assertEquals(
            listOf(UsageLevel.NORMAL, UsageLevel.NORMAL, UsageLevel.HIGH, UsageLevel.HIGH, UsageLevel.NEARLY_OUT, UsageLevel.NEARLY_OUT),
            listOf(0, 74, 75, 89, 90, 100).map { UsageLevel.of(it) },
        )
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
