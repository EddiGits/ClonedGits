package com.usage.claudewidget

import com.usage.claudewidget.services.ApiCreditParsers
import com.usage.claudewidget.services.ApiCreditParsers.Answer
import com.usage.claudewidget.services.ApiCreditParsers.Page
import com.usage.claudewidget.services.ApiCreditParsers.Reading
import com.usage.claudewidget.services.Meter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class ApiCreditParsersTest {
    private val now = Instant.parse("2026-12-29T12:00:00Z").toEpochMilli()
    private val s = now / 1000
    private val day = 86_400L

    private fun claude(vararg rows: String, sum: String = "", shown: Boolean = true) =
        ApiCreditParsers.claude(Page(emptyList(), rows.asList(), sum, shown), now, ZoneOffset.UTC)
    private fun Reading?.meter(): Meter = (this as Reading.Found).snapshot.meters.single()
    private fun grant(amount: Int, used: Double, from: Long, to: Long) =
        """{"grant_amount":$amount,"used_amount":$used,"effective_at":${s + from * day},"expires_at":${s + to * day}.0}"""
    private fun openAi(vararg grants: String) = ApiCreditParsers.openAi(
        Page(listOf(Answer("/dashboard/billing/credit_grants", """{"total_available":9,"grants":{"data":[${grants.joinToString()}]}}"""))), now,
    )

    @Test fun claudeReadsThePlansLine() {
        val m = claude("API credit (Plan)\n$152.30\nof\n$200.00\nAgent SDK, API\nDec 5, 2026\nJan 5, 2027").meter()
        assertEquals("$152 left", m.figure(preferNumber = true))
        assertEquals("24%", m.figure(preferNumber = false))
        assertEquals(Instant.parse("2027-01-06T00:00:00Z").toEpochMilli(), m.resetsAtEpochMs)
        assertEquals(31 * day * 1000, m.periodMs)
        assertEquals("Claude API monthly", m.label)
    }

    @Test fun claudeUntouchedAndUsedUp() {
        assertEquals("0%", claude("API credit (Plan) $200.00 of $200.00").meter().figure(false))
        val gone = claude("API credit (Plan) $0.00 of US$1,000.00").meter()
        assertEquals("100%", gone.figure(false))
        assertEquals("$0 left", gone.figure(true))
    }

    @Test fun claudeTakesTheMonthThatIsRunning() {
        val m = claude(
            "API credit (Plan)\n$40.00 of $200.00\nNov 5, 2026\nDec 5, 2026",
            "API credit (Plan)\n$150.00 of $200.00\nDec 5, 2026\nJan 5, 2027",
        ).meter()
        assertEquals("$150 left", m.figure(true))
        // One past day may be when it came: still shown, without a reset.
        assertEquals(0L, claude("API credit $5.00 of $200.00 Dec 5, 2026").meter().resetsAtEpochMs)
        assertTrue(claude("API credit $5.00 of $200.00\nNov 5, 2026\nDec 5, 2026") is Reading.Missing)
    }

    @Test fun claudeDatesInOtherForms() {
        fun ends(date: String) = claude("API credit $5.00 of $200.00\n$date").meter().resetsAtEpochMs
        val day20 = Instant.parse("2027-01-21T00:00:00Z").toEpochMilli()
        listOf("20 Jan 2027", "January 20th, 2027", "2027-01-20", "1/20/2027", "20/1/2027", "Jan 20, 2027, 5:30 AM")
            .forEach { assertEquals(it, day20, ends(it)) }
        listOf("1/2/2027", "soon", "Feb 30, 2027").forEach { assertEquals(it, 0L, ends(it)) }
    }

    @Test fun claudeSumIsOnlyAStopgap() {
        val r = claude(sum = "$200.00 promotional credit available") as Reading.Found
        assertFalse(r.sure)
        assertNull(r.meter().usedPct)
        assertEquals("$200 left", r.meter().figure(preferNumber = false))
    }

    @Test fun claudeNeverShowsTheBoughtBalance() {
        assertTrue(claude() is Reading.Missing)
        assertTrue(claude(sum = "$0.00 promotional credit available") is Reading.Missing)
        assertNull(claude(shown = false)) // the page isn't there yet
        val bought = Answer("/api/organizations/x1/prepaid/credits", """{"amount":15230}""")
        assertNull(ApiCreditParsers.claude(Page(listOf(bought)), now))
    }

    @Test fun openAiCountsOnlyTheRunningMonthlyGrant() {
        val m = openAi(
            grant(100, 100.0, -40, -10), // last month's
            grant(50, 1.0, -100, 265), // bought, lasts a year
            grant(100, 12.5, -10, 20),
        ).meter()
        assertEquals("$87.50 left", m.figure(preferNumber = true))
        assertEquals("13%", m.figure(preferNumber = false))
        assertEquals((s + 20 * day) * 1000, m.resetsAtEpochMs)
        assertEquals(30 * day * 1000, m.periodMs)
        assertEquals("ChatGPT API monthly", m.label)
    }

    @Test fun openAiFirstMonthCountsFromWhatWasGranted() {
        val m = openAi(grant(60, 15.0, -1, 17)).meter()
        assertEquals("25%", m.figure(preferNumber = false))
        assertEquals("$45 left", m.figure(preferNumber = true))
    }

    @Test fun openAiReadsTheGrantInOtherForms() {
        fun read(entry: String) = openAi(entry).meter().figure(preferNumber = false)
        assertEquals("25%", read("""{"name":"anything","grant_amount":{"value":"60.00"},"used_amount":"15","expires_at":${s + 17 * day}}"""))
        assertEquals("25%", read("""{"grant_amount":60,"used_amount":15,"effective_at":"2026-12-29T10:00:00Z","expires_at":"2027-01-16T00:00:00Z"}"""))
    }

    @Test fun openAiSumsAreOnlyAStopgap() {
        fun sums(body: String) = ApiCreditParsers.openAi(Page(listOf(Answer("/billing/credit_grants", body))), now)
        val r = sums("""{"total_available":75.5,"total_paid_available":25,"grants":{"data":[{"odd":1}]}}""") as Reading.Found
        assertFalse(r.sure)
        assertNull(r.meter().usedPct)
        assertEquals("$50.50 left", r.meter().figure(preferNumber = false))
        assertTrue(sums("""{"total_available":25,"total_paid_available":25,"grants":{"data":[]}}""") is Reading.Missing)
    }

    @Test fun openAiSaysWhenThereIsNoGrantYet() {
        assertTrue((openAi() as Reading.Missing).reason.contains("still be on its way"))
        assertTrue(openAi(grant(50, 1.0, -100, 265)) is Reading.Missing)
        assertNull(ApiCreditParsers.openAi(Page(listOf(Answer("/credit_grants", """{"error":{}}"""))), now))
        val row = ApiCreditParsers.nothingYet("ChatGPT API", "why", now).meters.single()
        assertEquals("No credit yet", row.figure(preferNumber = false))
        assertEquals("ChatGPT API monthly", row.label)
    }

    @Test fun shapeNamesFieldsButNoValues() {
        assertEquals(
            "prepaid/credit_expiry[2]{amount,ends{at}}",
            Answer("/api/organizations/12ab-34/prepaid/credit_expiry", """[{"amount":15230,"ends":{"at":"x"}},{}]""").shape(),
        )
        assertEquals("api/credits{by{}}", Answer("/api/9f/credits", """{"by":{"org_12":5}}""").shape())
        assertEquals("api/credits{no fields}", Answer("/api/credits", "12").shape())
    }

    @Test fun dollarsAreCutOff() {
        assertEquals(
            listOf("$200", "$152", "$100", "$99.99", "$7.25", "$7", "$0.05", "$0"),
            listOf(200.0, 152.99, 100.0, 99.999, 7.25, 7.0, 0.05, 0.001).map(ApiCreditParsers::dollars),
        )
    }
}
