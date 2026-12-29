package com.usage.claudewidget

import com.usage.claudewidget.services.ServiceParsers
import com.usage.claudewidget.services.ServiceSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class ServiceParsersTest {
    private val now = 1_798_530_000_000L // Dec 2026

    @Test fun elevenLabsCountsOnlyThisMonthsCredits() {
        val s = ServiceParsers.elevenLabs(
            """{"tier":"pro","character_count":400000,"character_limit":6000000,
               "next_character_count_reset_unix":1799600000,"status":"active"}""", now,
        )
        val m = s.meters.single()
        assertEquals("ElevenLabs monthly", m.label)
        assertEquals(31 * 86_400_000L, m.periodMs)
        assertEquals("1.6M left", m.figure(preferNumber = true))
        assertEquals("20%", m.figure(preferNumber = false))
        assertEquals(1_799_600_000_000L, m.resetsAtEpochMs)
        assertEquals("400,000 of this month's 2,000,000 used · pro plan", s.detail)
        assertEquals("5,600,000 left of 6,000,000", s.whole!!.value)
        assertEquals(6.67f, s.whole!!.usedPct!!, 0.01f)
        assertEquals(
            listOf("All 6M credits" to "7%", "Left this month" to "1.6M of 2M", "Left in all" to "5.6M of 6M"),
            s.details.map { it.label to it.figure(preferNumber = false) },
        )
        assertEquals("5.6M left", s.details[0].figure(preferNumber = true))
    }

    @Test fun elevenLabsPastTheMonthShowsNothingLeft() {
        val s = ServiceParsers.elevenLabs("""{"character_count":2500000,"character_limit":6000000}""", now)
        assertEquals("0 left", s.meters.single().value)
        assertEquals("100%", s.meters.single().figure(preferNumber = false))
        assertEquals("3,500,000 left of 6,000,000", s.whole!!.value)
    }

    @Test fun elevenLabsSmallerPlanCountsItsOwnLimit() {
        val s = ServiceParsers.elevenLabs(
            """{"character_count":15800,"character_limit":100000,"next_character_count_reset_unix":null,"tier":null}""", now,
        )
        assertEquals("84k left", s.meters.single().value)
        assertEquals(15.8f, s.meters.single().usedPct!!, 0.01f)
        assertEquals(0L, s.meters.single().resetsAtEpochMs)
        assertNull(s.whole)
        assertTrue(s.details.isEmpty())
    }

    @Test fun shortNumbersNeverPromiseTooMuch() {
        assertEquals(
            listOf("0", "950", "1k", "2.8k", "9.9k", "16k", "999k", "1M", "1.6M", "1.9M", "2M"),
            listOf(0.0, 950.0, 1000.0, 2869.0, 9999.0, 16_300.0, 999_999.0, 1e6, 1_685_638.0, 1_999_999.0, 2e6)
                .map(ServiceParsers::short),
        )
    }

    @Test fun elevenLabsRefusalNamesPermission() {
        assertEquals(
            "missing_permissions",
            ServiceParsers.elevenLabsErrorCode("""{"detail":{"status":"missing_permissions","message":"x"}}"""),
        )
        assertEquals("", ServiceParsers.elevenLabsErrorCode("<html>"))
    }

    @Test fun manusUsesTheAuthoritativeTotal() {
        // Documented shape: top-level fields, times as decimal strings.
        val s = ServiceParsers.manus(
            """{"ok":true,"request_id":"r","total_credits":2869,"free_credits":1500,"periodic_credits":1369,
               "addon_credits":0,"pro_monthly_credits":4000,"event_credits":0,"refresh_credits":0,
               "max_refresh_credits":300,"next_refresh_time":"1798560000","refresh_interval":"daily",
               "current_period_end":"1799600000"}""", now,
        )
        val m = s.meters.single()
        assertEquals("Manus monthly", m.label)
        assertEquals("2.8k left", m.figure(preferNumber = true))
        assertEquals("66%", m.figure(preferNumber = false))
        assertEquals(65.775f, m.usedPct!!, 0.01f)
        assertEquals(1_799_600_000_000L, m.resetsAtEpochMs)
        assertEquals("Left: monthly 1,369 of 4,000 · daily 0 of 300 · free 1,500", s.detail)
    }

    @Test fun manusFreePlanHasNoBarAndIgnoresPastPeriod() {
        val m = ServiceParsers.manus(
            """{"data":{"total_credits":300,"pro_monthly_credits":0,"current_period_end":"1700000000",
               "next_refresh_time":1798560000}}""", now,
        ).meters.single()
        assertNull(m.usedPct)
        // No monthly amount to be a share of, so the number shows either way.
        assertEquals("300 left", m.figure(preferNumber = false))
        assertEquals(1_798_560_000_000L, m.resetsAtEpochMs)
    }

    @Test fun manusErrorBodyIsNotZeroCredits() {
        assertThrows(IllegalArgumentException::class.java) {
            ServiceParsers.manus("""{"ok":false,"error":{"code":"permission_denied"}}""", now)
        }
    }

    @Test fun chatGptShowsBothWindows() {
        val s = ServiceParsers.chatGpt(
            """{"plan_type":"pro","rate_limit":{"allowed":true,
               "primary_window":{"used_percent":12,"limit_window_seconds":18000,"reset_at":1798540000},
               "secondary_window":{"used_percent":43,"limit_window_seconds":604800,"reset_at":1798900000}},
               "credits":{"has_credits":true,"unlimited":false,"balance":"14.5"},
               "additional_rate_limits":[{"limit_name":"Spark","rate_limit":{"primary_window":
               {"used_percent":7,"limit_window_seconds":18000,"reset_at":1798540000},"secondary_window":null}}]}""", now,
        )
        assertEquals(listOf("ChatGPT 5-hour", "ChatGPT weekly"), s.meters.map { it.label })
        assertEquals(listOf(12f, 43f), s.meters.map { it.usedPct })
        assertEquals(listOf(5L, 168L), s.meters.map { it.periodMs / 3_600_000 })
        assertEquals("pro plan · Spark 5-hour 7% · extra credits 15", s.detail)
    }

    @Test fun chatGptSingleWeeklyWindowKeepsItsOwnName() {
        val s = ServiceParsers.chatGpt(
            """{"plan_type":"plus","rate_limit":{"primary_window":{"used_percent":3,
               "limit_window_seconds":604800,"reset_at":1798900000},"secondary_window":null},"credits":null}""", now,
        )
        assertEquals("ChatGPT weekly", s.meters.single().label)
    }

    @Test fun chatGptWithoutWindowsSaysSo() {
        val m = ServiceParsers.chatGpt("""{"plan_type":"free","rate_limit":null}""", now).meters.single()
        assertNull(m.usedPct)
        assertEquals("no limit shown", m.value)
    }

    @Test fun chatGptOtherJsonIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            ServiceParsers.chatGpt("""{"detail":"Unauthorized"}""", now)
        }
    }

    @Test fun chatGptSessionSignedInAndOut() {
        val a = ServiceParsers.chatGptSession("""{"user":{"email":"a@b.c"},"account":{"id":"acc"},"accessToken":"tok"}""")!!
        assertEquals("tok", a.accessToken)
        assertEquals("acc", a.accountId)
        assertNull(ServiceParsers.chatGptSession("{}"))
        assertNull(ServiceParsers.chatGptSession("""{"WARNING_BANNER":"!!"}"""))
        assertNull(ServiceParsers.chatGptSession("<html>Just a moment</html>"))
    }

    @Test fun windowNames() {
        assertEquals("5-hour", ServiceParsers.windowLabel(18000.0))
        assertEquals("5-hour", ServiceParsers.windowLabel(17940.0))
        assertEquals("weekly", ServiceParsers.windowLabel(604800.0))
        assertEquals("monthly", ServiceParsers.windowLabel(2592000.0))
        assertEquals("3-day", ServiceParsers.windowLabel(259200.0))
        assertEquals("", ServiceParsers.windowLabel(null))
    }

    @Test fun snapshotSurvivesStorage() {
        val s = ServiceParsers.manus("""{"total_credits":5}""", now)
        assertEquals(s, ServiceSnapshot.fromJson(s.toJson()))
        val whole = ServiceParsers.elevenLabs("""{"character_count":5,"character_limit":6000000}""", now)
        assertEquals(whole, ServiceSnapshot.fromJson(whole.toJson()))
        // Stored by version 1.4, before there was a whole.
        assertNull(ServiceSnapshot.fromJson("""{"detail":"","fetched_at":1,"meters":[]}""")!!.whole)
        assertTrue(ServiceSnapshot.fromJson("""{"detail":"","fetched_at":1,"meters":[]}""")!!.details.isEmpty())
        assertNull(ServiceSnapshot.fromJson("junk"))
    }
}
