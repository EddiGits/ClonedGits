package com.usage.claudewidget.widget

/** How close a limit is, which colors its bar; below HIGH a bar keeps its service's own color. */
enum class UsageLevel {
    NORMAL, HIGH, NEARLY_OUT;

    companion object {
        private const val HIGH_FROM = 75
        private const val NEARLY_OUT_FROM = 90

        fun of(usedPct: Int): UsageLevel = when {
            usedPct >= NEARLY_OUT_FROM -> NEARLY_OUT
            usedPct >= HIGH_FROM -> HIGH
            else -> NORMAL
        }
    }
}
