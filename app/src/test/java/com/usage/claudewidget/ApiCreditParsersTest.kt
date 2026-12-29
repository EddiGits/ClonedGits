package com.usage.claudewidget

import com.usage.claudewidget.services.ApiCreditParsers
import com.usage.claudewidget.services.ApiCreditParsers.Answer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ApiCreditParsersTest {
    private val now = 1_798_530_000_000L
    private val s = now / 1000
    private val day = 86_400L

    private fun claude(body: String) = ApiCreditParsers.claude(listOf(Answer("/api/organizations/x1/prepaid/credits", body)), now)
    private fun grant(amount: Int, used: Double, from: Long, to: Long) =
        """{"grant_amount":$amount,"used_amount":$used,"effective_at":${s + from * day},"expires_at":${s + to * day}.0}"""
    private fun openAi(vararg grants: String) = ApiCreditParsers.openAi(
        listOf(Answer("/dashboard/billing/credit_grants", """{"total_available":9,"grants":{"data":[${grants.joinToString()}]}}""")), now,
    )

    @Test fun claudeBalanceIsCentsOfTheMonth() {
        val m = claude("""{"amount":15230,"currency":"USD"}""")!!.meters.single()
        assertEquals("$152 left", m.figure(preferNumber = true))
        assertEquals("24%", m.figure(preferNumber = false))
    }

    @Test fun claudeShowsNoMadeUpFigure() {
        // Never claimed, or used up: the answer doesn't tell which.
        assertNull(claude("""{"amount":0,"currency":"USD"}"""))
        assertNull(claude("""{"amount":null}"""))
        assertNull(claude("""{"credits":15230}"""))
        assertNull(claude("<html>"))
        assertNull(ApiCreditParsers.claude(emptyList(), now))
        // More than a month's credit has other money in it, so there's no percent.
        val more = claude("""{"amount":25050}""")!!.meters.single()
        assertNull(more.usedPct)
        assertEquals("$250 left", more.figure(preferNumber = false))
    }

    @Test fun openAiCountsOnlyTheRunningMonthlyGrant() {
        val m = openAi(
            grant(100, 100.0, -40, -10), // last month's
            grant(50, 1.0, -100, 265), // bought, lasts a year
            grant(100, 12.5, -10, 20),
        )!!.meters.single()
        assertEquals("$87.50 left", m.figure(preferNumber = true))
        assertEquals("13%", m.figure(preferNumber = false))
        assertEquals((s + 20 * day) * 1000, m.resetsAtEpochMs)
        assertEquals(30 * day * 1000, m.periodMs)
        assertEquals("ChatGPT API monthly", m.label)
    }

    @Test fun openAiWithoutMonthlyGrantShowsNothing() {
        assertNull(openAi())
        assertNull(openAi(grant(50, 1.0, -100, 265)))
        assertNull(openAi("""{"grant_amount":{"value":100},"used_amount":1,"effective_at":1,"expires_at":9999999999}"""))
        assertNull(ApiCreditParsers.openAi(listOf(Answer("/credit_grants", """{"error":{}}""")), now))
    }

    @Test fun shapeNamesFieldsButNoValues() {
        assertEquals(
            "prepaid/credits{amount}",
            Answer("/api/organizations/12ab-34/prepaid/credits", """{"amount":15230}""").shape(),
        )
        assertEquals("api/credits{not an object}", Answer("/api/9f/credits", "[]").shape())
    }

    @Test fun dollarsAreCutOff() {
        assertEquals(
            listOf("$200", "$152", "$100", "$99.99", "$7.25", "$7", "$0.05", "$0"),
            listOf(200.0, 152.99, 100.0, 99.999, 7.25, 7.0, 0.05, 0.001).map(ApiCreditParsers::dollars),
        )
    }
}
