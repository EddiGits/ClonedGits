package com.usage.claudewidget.widget

/** A reset time for the widget. [soon] gives it its own color. */
data class ResetTime(val text: String, val soon: Boolean = false)

object TimeFmt {
    private const val HOUR_MS = 3_600_000L

    /** "resets in" value, e.g. "3h 12m", "5d 2h", "<1m", or "-" if unknown. */
    fun resetsIn(resetEpochMs: Long, now: Long = System.currentTimeMillis()): String {
        if (resetEpochMs <= 0L) return "-"
        var s = (resetEpochMs - now) / 1000
        if (s <= 0) return "now"
        val d = s / 86_400; s %= 86_400
        val h = s / 3_600; s %= 3_600
        val m = s / 60
        return when {
            d > 0 -> "${d}d ${h}h"
            h > 0 -> "${h}h ${m}m"
            m > 0 -> "${m}m"
            else -> "<1m"
        }
    }

    /** The largest unit alone, for the widget: "3d", "5h", "12m". Null when unknown. */
    fun shortResetsIn(resetEpochMs: Long, now: Long = System.currentTimeMillis()): String? =
        if (resetEpochMs <= 0L) null else resetsIn(resetEpochMs, now).substringBefore(' ')

    /**
     * The widget's reset time, null when unknown. It is soon in the last day, when it starts to
     * count in hours, or in the last hour for a [shortLimit], which always resets within a day.
     */
    fun resetTime(resetEpochMs: Long, now: Long, shortLimit: Boolean = false): ResetTime? =
        shortResetsIn(resetEpochMs, now)?.let {
            ResetTime(it, soon = resetEpochMs - now < if (shortLimit) HOUR_MS else 24 * HOUR_MS)
        }

    /** Whether a row's name, e.g. "ChatGPT 5-hour", is that of a limit that lasts a day at most. */
    fun isShortLimit(label: String): Boolean = label.endsWith("-hour") || label.endsWith("daily")

    /** Stale once older than ~2 refresh cycles, on top of a slower source's own interval. */
    fun isStale(fetchedAt: Long, now: Long = System.currentTimeMillis(), everyMs: Long = 0L): Boolean {
        if (fetchedAt <= 0L) return true
        return now - fetchedAt > everyMs + 31 * 60 * 1000L // > 31 min
    }
}
