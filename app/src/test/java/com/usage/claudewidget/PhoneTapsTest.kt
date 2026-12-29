package com.usage.claudewidget

import android.app.Application
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.usage.claudewidget.widget.Battery
import com.usage.claudewidget.widget.RingVolume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the taps on the battery and the ring volume do to the phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhoneTapsTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test fun aTapRingsAt80Percent() {
        val audio = app.getSystemService(AudioManager::class.java)
        audio.setStreamVolume(AudioManager.STREAM_RING, 1, 0)
        RingVolume.setToTap(app)
        assertTrue(RingVolume.isAsTapped(app))
        assertEquals(RingVolume.tapStep(audio.getStreamMaxVolume(AudioManager.STREAM_RING)), audio.getStreamVolume(AudioManager.STREAM_RING))
    }

    @Test fun withoutABatteryPageAllSettingsOpen() {
        assertEquals(Settings.ACTION_SETTINGS, Battery.settings(app).action)
        assertTrue(Battery.settings(app).flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }
}
