package com.usage.claudewidget.widget

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

/** The phone's battery as Android last reported it. */
data class Battery(val pct: Int, val charging: Boolean) {

    /** As in Alert Bars: below the user's own limit, and not while it charges. */
    fun isLow(below: Int): Boolean = pct < below && !charging

    companion object {
        const val DEFAULT_LOW = 10

        /** Android keeps its last report ready, so this is always the figure of right now. */
        fun read(context: Context): Battery? {
            val report = context.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?: return null
            return of(
                report.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
                report.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
                report.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0),
            )
        }

        fun of(level: Int, scale: Int, plugged: Int): Battery? =
            if (level < 0 || scale <= 0) null else Battery((level * 100 / scale).coerceIn(0, 100), plugged != 0)
    }
}
