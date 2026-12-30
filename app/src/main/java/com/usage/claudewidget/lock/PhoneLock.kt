package com.usage.claudewidget.lock

import android.accessibilityservice.AccessibilityService
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The accessibility service behind the lock. It asks for no events and can't read the screen; all it
 * does is press the lock. Its name must stay, or the user's okay is lost.
 */
class LockService : AccessibilityService() {
    override fun onServiceConnected() {
        running.value = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        running.value = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    companion object {
        /** Null while it's off, and for a moment after the app was started anew. */
        val running = MutableStateFlow<LockService?>(null)
    }
}

/** What version 1.16 locked with. It stays only so that an update can give that right back. */
class LockAdmin : DeviceAdminReceiver()

/**
 * Locks the phone the way its power button does, so that a fingerprint opens it again. The lock of a
 * device admin, which 1.16 used, makes Android ask for the PIN each time.
 */
object PhoneLock {
    /** Android has this lock since version 9. */
    val isPossible: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

    /** Whether it's switched on in Android's settings. */
    fun isAllowed(context: Context): Boolean {
        val mine = ComponentName(context, LockService::class.java)
        val on = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        return isPossible && on.orEmpty().split(':').any { ComponentName.unflattenFromString(it) == mine }
    }

    /** False when Android didn't let it. Waits a little for a service that Android is still starting. */
    suspend fun lock(): Boolean = isPossible && withTimeoutOrNull(3_000) {
        val service = LockService.running.filterNotNull().first()
        withContext(Dispatchers.Main) { service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) }
    } == true

    /** False when only Android's settings can do it now. */
    fun switchOff(): Boolean = LockService.running.value?.disableSelf() != null

    /** The list of accessibility apps; Android has no public way to open one app's own page. */
    fun settings(): Intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)

    /** Where a phone keeps "Allow restricted settings" for an app that was installed from a file. */
    fun appInfo(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

    /** Gives back 1.16's device admin right, which would also stand in the way of uninstalling. */
    fun dropAdmin(context: Context) {
        val admin = ComponentName(context, LockAdmin::class.java)
        val policy = context.getSystemService(DevicePolicyManager::class.java) ?: return
        runCatching { if (policy.isAdminActive(admin)) policy.removeActiveAdmin(admin) }
    }
}

/** Tap on the widget's lock: lock the phone, or say first what to switch on for it. */
class LockAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        if (!PhoneLock.isAllowed(context)) runCatching {
            context.startActivity(Intent(context, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else if (!PhoneLock.lock()) withContext(Dispatchers.Main) {
            Toast.makeText(context, "Android didn't lock. Switch Eddi Station off and on under Accessibility.", Toast.LENGTH_LONG).show()
        }
    }
}
