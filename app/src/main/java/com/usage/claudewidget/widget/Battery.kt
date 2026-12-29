package com.usage.claudewidget.widget

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

/** The phone's battery as Android last reported it. */
data class Battery(val pct: Int, val charging: Boolean) {

    enum class Level { FINE, LOW, NEARLY_EMPTY }

    val level: Level
        get() = when {
            pct <= 15 -> Level.NEARLY_EMPTY
            pct <= 30 -> Level.LOW
            else -> Level.FINE
        }

    companion object {
        /** Android keeps its last report ready, so this is always the figure of right now. */
        fun read(context: Context): Battery? =
            context.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let(::from)

        fun from(report: Intent): Battery? = of(
            report.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
            report.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
            report.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0),
        )

        fun of(level: Int, scale: Int, plugged: Int): Battery? =
            if (level < 0 || scale <= 0) null else Battery((level * 100 / scale).coerceIn(0, 100), plugged != 0)
    }
}
