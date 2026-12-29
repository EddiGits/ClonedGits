package com.usage.claudewidget

import com.usage.claudewidget.alert.EndAlerts
import com.usage.claudewidget.alert.Ending
import org.junit.Assert.assertEquals
import org.junit.Test

class EndAlertsTest {
    private val hour = 3_600_000L
    private val day = 24 * hour
    private val now = 1_798_530_000_000L

    private fun ending(left: Long, used: Float? = 20f, period: Long = 30 * day, number: String? = "1.6M") =
        Ending("x", "ElevenLabs", used, number, now + left, period)

    private fun due(e: Ending, alerted: Map<String, Long> = emptyMap(), red: Int = 10) = EndAlerts.due(listOf(e), alerted, now, red).size

    @Test fun comesInTheLastTenthWhileCreditIsLeft() {
        assertEquals(0, due(ending(3 * day)))
        assertEquals(1, due(ending(3 * day - 1)))
        assertEquals(1, due(ending(hour)))
        assertEquals(0, due(ending(-hour)))
        assertEquals(0, due(ending(day, used = 100f)))
        assertEquals(0, due(ending(day, used = null)))
        assertEquals(1, due(ending(16 * hour, period = 7 * day)))
        assertEquals(0, due(ending(10 * 60_000L, period = 5 * hour)))
        assertEquals(0, due(ending(day, period = 0L)))
        assertEquals(1, due(ending(5 * day), red = 20))
        assertEquals(0, due(ending(2 * day), red = 5))
    }

    @Test fun comesOncePerPeriod() {
        val e = ending(2 * day)
        assertEquals(0, due(e, mapOf("x" to e.resetsAt)))
        assertEquals(0, due(e, mapOf("x" to e.resetsAt - 90_000L)))
        assertEquals(1, due(e, mapOf("x" to e.resetsAt - 30 * day)))
        assertEquals(1, due(e, mapOf("y" to e.resetsAt)))
    }

    @Test fun saysWhatIsLeftAndHowLong() {
        assertEquals("ElevenLabs ends in 2 days, 1.6M left to use", EndAlerts.text(ending(2 * day + 5 * hour), now))
        assertEquals("ElevenLabs ends in 1 day, 80% left to use", EndAlerts.text(ending(day, number = null), now))
        assertEquals("ElevenLabs ends in 9 hours, 1.6M left to use", EndAlerts.text(ending(9 * hour + 1), now))
        assertEquals("ElevenLabs ends in 1 minute, 1.6M left to use", EndAlerts.text(ending(5_000L), now))
    }
}
