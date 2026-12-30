package com.usage.claudewidget

import android.app.Application
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.usage.claudewidget.alert.AlertBars
import com.usage.claudewidget.widget.RingVolume
import com.usage.claudewidget.widget.RingVolume.Mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** When Alert Bars is woken, and with what. Its own side of it is in its own repository. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AlertBarsTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test fun onlyALowOrMutedPhoneWantsIt() {
        fun wanted(pct: Int, mode: Mode = Mode.RINGS, low: Int = 20) = AlertBars.isWanted(RingVolume(pct, mode), low)
        assertTrue(wanted(0, Mode.VIBRATES))
        assertTrue(wanted(0, Mode.SILENT))
        assertTrue(wanted(6))
        assertTrue(wanted(19))
        assertFalse(wanted(20))
        assertTrue(wanted(20, low = 30))
        assertFalse(wanted(100))
        assertFalse(AlertBars.isWanted(null, 20))
    }

    /** Keeps what is sent, or turns it down as a phone does with a message that only Android may send. */
    private fun phone(sent: MutableList<Intent>, refused: Set<String> = emptySet()) = object : ContextWrapper(app) {
        override fun sendBroadcast(intent: Intent) {
            if (intent.action in refused) throw SecurityException("not allowed")
            sent += intent
        }
    }

    @Test fun wakingReachesOnlyItsReceiver() {
        val sent = mutableListOf<Intent>()
        assertTrue(AlertBars.wake(phone(sent)))
        val intent = sent.single()
        assertEquals("com.eddigits.lowbattery", intent.component?.packageName)
        assertEquals("com.eddigits.lowbattery.BootReceiver", intent.component?.className)
        assertEquals(HTC, intent.action)
        assertTrue(intent.flags and Intent.FLAG_INCLUDE_STOPPED_PACKAGES != 0)
    }

    @Test fun aRefusedWordIsFollowedByTheOther() {
        val sent = mutableListOf<Intent>()
        assertTrue(AlertBars.wake(phone(sent, setOf(HTC))))
        assertEquals(listOf(OTHER), sent.map { it.action })
        assertFalse(AlertBars.wake(phone(sent, setOf(HTC, OTHER))))
        assertEquals(1, sent.size)
    }

    @Test fun aPhoneWithoutItIsLeftAlone() = assertFalse(AlertBars.isThere(app))

    private companion object {
        const val HTC = "com.htc.intent.action.QUICKBOOT_POWERON"
        const val OTHER = "android.intent.action.QUICKBOOT_POWERON"
    }
}
