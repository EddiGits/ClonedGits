package com.usage.claudewidget.lock

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback

/** What Android calls on when it switches the lock on or off. Its name must stay, or the okay is lost. */
class LockAdmin : DeviceAdminReceiver()

/**
 * Locks the phone, as a device admin that may do only that. An accessibility service could do it
 * too, but banking apps distrust a phone where one is on, and Google's checks can stop an app that
 * was installed from a file from even having one.
 */
object PhoneLock {
    private fun admin(context: Context) = ComponentName(context, LockAdmin::class.java)
    private fun policy(context: Context) = context.getSystemService(DevicePolicyManager::class.java)

    fun isAllowed(context: Context): Boolean = policy(context)?.isAdminActive(admin(context)) == true

    /** False when Android doesn't let it. */
    fun lock(context: Context): Boolean = isAllowed(context) && runCatching { policy(context).lockNow() }.isSuccess

    fun switchOff(context: Context) {
        runCatching { policy(context).removeActiveAdmin(admin(context)) }
    }

    /** Android's own question; it only shows when asked for from an open screen. */
    fun askIntent(context: Context): Intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
        .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin(context))
        .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Lets the lock on the widget lock this phone. It can do nothing else.")
}

/** Tap on the widget's lock: lock the phone, or say first what Android wants for it. */
class LockAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        if (!PhoneLock.lock(context)) runCatching {
            context.startActivity(Intent(context, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
