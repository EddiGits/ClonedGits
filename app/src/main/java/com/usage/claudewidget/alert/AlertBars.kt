package com.usage.claudewidget.alert

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.widget.RingVolume

/**
 * Sees to it that Alert Bars, another app of this one's owner, runs while the ring volume is low or
 * muted, so that its bar over the screen isn't missed.
 *
 * Android tells no app whether a service of another one runs. So this wakes Alert Bars each time: its
 * receiver for a restart of the phone starts its monitoring, and where that runs already it only
 * looks at the volume again. Nothing opens on the screen. Alert Bars does it once it was opened and
 * may display over other apps, which also lets it start in the background.
 */
object AlertBars {
    const val PACKAGE = "com.eddigits.lowbattery"
    private const val RECEIVER = "$PACKAGE.BootReceiver"

    /** What that receiver answers to and any app may send; the usual message of a restart is Android's own. */
    private val ACTIONS = listOf("com.htc.intent.action.QUICKBOOT_POWERON", "android.intent.action.QUICKBOOT_POWERON")

    private fun intent(action: String) = Intent(action).setComponent(ComponentName(PACKAGE, RECEIVER))

    /** Whether it's on the phone, in a version that can be woken. */
    fun isThere(context: Context): Boolean = try {
        context.packageManager.getReceiverInfo(ComponentName(PACKAGE, RECEIVER), 0).exported
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    fun isOn(context: Context): Boolean = Storage.get(context).startsAlertBars && isThere(context)

    /** False when this phone refuses it. */
    fun wake(context: Context): Boolean = ACTIONS.any { action ->
        runCatching {
            context.sendBroadcast(
                // Also when it was stopped by force, and without waiting in line behind other apps.
                intent(action).addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES or Intent.FLAG_RECEIVER_FOREGROUND)
            )
        }.isSuccess
    }

    /** The volumes at which Alert Bars has something to show. */
    fun isWanted(ring: RingVolume?, low: Int): Boolean = ring != null && ring.warning(low) != RingVolume.Warning.NONE

    /** Called for each new ring volume. */
    fun check(context: Context, ring: RingVolume?) {
        if (isWanted(ring, Storage.get(context).ringLow) && isOn(context)) wake(context)
    }
}
