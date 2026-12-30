package com.usage.claudewidget.widget

import kotlin.math.roundToInt

/**
 * A reset time for the widget. [soon] gives it its own color. [left] is the longer text of the time
 * mode, and [leftPct] the share of the period still to come, null when its length is unknown. The
 * time bar shows [gonePct], so it fills up toward the end.
 */
data class ResetTime(
    val text: String,
    val soon: Boolean = false,
    val left: String = text,
    val leftPct: Int? = null,
    /** Days in the period, or hours in one that ends within a day or so. */
    val parts: Int? = null,
) {
    val gonePct: Int? get() = leftPct?.let { 100 - it }
}

/** What each row of the widget shows; [BOTH] does it with an icon, a time line and a usage ring. */
enum class DisplayMode { USAGE, TIME, BOTH }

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
    fun resetTime(
        resetEpochMs: Long,
        now: Long,
        shortLimit: Boolean = false,
        periodMs: Long = 0L,
    ): ResetTime? = shortResetsIn(resetEpochMs, now)?.let {
        val left = resetEpochMs - now
        ResetTime(
            text = it,
            soon = left < if (shortLimit) HOUR_MS else 24 * HOUR_MS,
            left = resetsIn(resetEpochMs, now),
            leftPct = if (periodMs <= 0L) null else (left * 100 / periodMs).coerceIn(0, 100).toInt(),
            parts = parts(periodMs),
        )
    }

    /** 7 for a week, 28 to 31 for a month, 5 for a 5-hour limit. */
    fun parts(periodMs: Long): Int? = when {
        periodMs <= 0L -> null
        periodMs >= 36 * HOUR_MS -> (periodMs / (24f * HOUR_MS)).roundToInt()
        else -> (periodMs / HOUR_MS.toFloat()).roundToInt()
    }

    /** The last [redPct] percent of a period: its bar is red then, and an alert says so if credit is left. */
    fun isNearEnd(leftPct: Int, redPct: Int): Boolean = leftPct < redPct

    /** Until the user picks another one. */
    const val DEFAULT_RED = 10

    /** Whether a row's name, e.g. "ChatGPT 5-hour", is that of a limit that lasts a day at most. */
    fun isShortLimit(label: String): Boolean = label.endsWith("-hour") || label.endsWith("daily")

    /** Stale once older than ~2 refresh cycles, on top of a slower source's own interval. */
    fun isStale(fetchedAt: Long, now: Long = System.currentTimeMillis(), everyMs: Long = 0L): Boolean {
        if (fetchedAt <= 0L) return true
        return now - fetchedAt > everyMs + 31 * 60 * 1000L // > 31 min
    }
}
