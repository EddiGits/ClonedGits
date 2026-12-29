package com.usage.claudewidget

import android.media.AudioManager
import com.usage.claudewidget.widget.Battery
import com.usage.claudewidget.widget.Gauge
import com.usage.claudewidget.widget.RingVolume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryTest {
    @Test fun readsAndroidsReport() {
        assertEquals(Battery(82, charging = false), Battery.of(82, 100, 0))
        assertEquals(Battery(50, charging = true), Battery.of(100, 200, 2))
        assertNull(Battery.of(-1, 100, 0))
        assertNull(Battery.of(50, 0, 0))
    }

    @Test fun batteryIsLowBelowTheLimitUnlessItCharges() {
        assertTrue(Battery(9, charging = false).isLow(10))
        assertFalse(Battery(10, charging = false).isLow(10))
        assertFalse(Battery(5, charging = true).isLow(10))
        assertTrue(Battery(24, charging = false).isLow(25))
    }

    @Test fun ringVolumeWarnsAsAlertBarsDoes() {
        fun warning(pct: Int, mode: RingVolume.Mode = RingVolume.Mode.RINGS) = RingVolume(pct, mode).warning(20)
        assertEquals(RingVolume.Warning.NONE, warning(20))
        assertEquals(RingVolume.Warning.LOW, warning(19))
        assertEquals(RingVolume.Warning.LOW, warning(10))
        assertEquals(RingVolume.Warning.VERY_LOW, warning(9))
        assertEquals(RingVolume.Warning.VERY_LOW, warning(0, RingVolume.Mode.VIBRATES))
    }

    @Test fun aTapSetsTheStepNearestTo80() {
        assertEquals(12, RingVolume.tapStep(15))
        assertEquals(6, RingVolume.tapStep(7))
        assertEquals(20, RingVolume.tapStep(25))
    }

    @Test fun ringVolumeSaysWhenThePhoneIsMuted() {
        assertEquals("60%", RingVolume.of(9, 15, AudioManager.RINGER_MODE_NORMAL)!!.text)
        assertEquals("100%", RingVolume.of(7, 7, AudioManager.RINGER_MODE_NORMAL)!!.text)
        assertEquals(RingVolume(0, RingVolume.Mode.VIBRATES), RingVolume.of(5, 7, AudioManager.RINGER_MODE_VIBRATE))
        assertEquals("Silent", RingVolume.of(0, 7, AudioManager.RINGER_MODE_SILENT)!!.text)
        assertNull(RingVolume.of(0, 0, AudioManager.RINGER_MODE_NORMAL))
    }

    @Test fun onlyAFullGaugeIsAClosedRound() {
        assertEquals(360f, Gauge.sweep(100), 0f)
        assertTrue(Gauge.sweep(99) < 350f)
        assertEquals(180f, Gauge.sweep(50), 0.01f)
        assertTrue(Gauge.sweep(1) > 0f)
    }
}
