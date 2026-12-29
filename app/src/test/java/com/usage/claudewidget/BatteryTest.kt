package com.usage.claudewidget

import android.media.AudioManager
import com.usage.claudewidget.widget.Battery
import com.usage.claudewidget.widget.RingVolume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BatteryTest {
    @Test fun readsAndroidsReport() {
        assertEquals(Battery(82, charging = false), Battery.of(82, 100, 0))
        assertEquals(Battery(50, charging = true), Battery.of(100, 200, 2))
        assertNull(Battery.of(-1, 100, 0))
        assertNull(Battery.of(50, 0, 0))
    }

    @Test fun lowIsYellowThenRed() {
        fun level(pct: Int) = Battery(pct, charging = false).level
        assertEquals(Battery.Level.FINE, level(31))
        assertEquals(Battery.Level.LOW, level(30))
        assertEquals(Battery.Level.LOW, level(16))
        assertEquals(Battery.Level.NEARLY_EMPTY, level(15))
    }

    @Test fun ringVolumeSaysWhenThePhoneIsMuted() {
        assertEquals("60%", RingVolume.of(9, 15, AudioManager.RINGER_MODE_NORMAL)!!.text)
        assertEquals("100%", RingVolume.of(7, 7, AudioManager.RINGER_MODE_NORMAL)!!.text)
        assertEquals(RingVolume(0, RingVolume.Mode.VIBRATES), RingVolume.of(5, 7, AudioManager.RINGER_MODE_VIBRATE))
        assertEquals("Silent", RingVolume.of(0, 7, AudioManager.RINGER_MODE_SILENT)!!.text)
        assertNull(RingVolume.of(0, 0, AudioManager.RINGER_MODE_NORMAL))
    }
}
