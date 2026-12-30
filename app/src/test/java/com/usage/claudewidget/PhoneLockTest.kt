package com.usage.claudewidget

import android.app.Application
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.usage.claudewidget.lock.LockAdmin
import com.usage.claudewidget.lock.LockService
import com.usage.claudewidget.lock.PhoneLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** When the widget's lock is on, and who may start it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhoneLockTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun switchedOn(services: String?) =
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, services)

    @Test fun itIsOnOnceAndroidListsIt() {
        val mine = ComponentName(app, LockService::class.java)
        assertFalse(PhoneLock.isAllowed(app))
        switchedOn("com.other.app/.Reader")
        assertFalse(PhoneLock.isAllowed(app))
        switchedOn("com.other.app/.Reader:${mine.flattenToString()}")
        assertTrue(PhoneLock.isAllowed(app))
        switchedOn(mine.flattenToShortString())
        assertTrue(PhoneLock.isAllowed(app))
        switchedOn("")
        assertFalse(PhoneLock.isAllowed(app))
    }

    @Test fun onlyAndroidCanStartTheService() {
        val service = app.packageManager.getServiceInfo(ComponentName(app, LockService::class.java), PackageManager.GET_META_DATA)
        assertEquals("android.permission.BIND_ACCESSIBILITY_SERVICE", service.permission)
        assertTrue(service.metaData.containsKey("android.accessibilityservice"))
    }

    @Test fun withoutTheOldRightNothingHappens() {
        PhoneLock.dropAdmin(app)
        val admin = ComponentName(app, LockAdmin::class.java)
        assertFalse(app.getSystemService(DevicePolicyManager::class.java).isAdminActive(admin))
    }

    @Test fun withoutTheServiceOnlyAndroidsSettingsSwitchItOff() = assertFalse(PhoneLock.switchOff())
}
