package com.usage.claudewidget.data

import org.json.JSONObject

/** One usage window (5-hour or 7-day). */
data class Window(
    val utilization: Float,      // percent, 0..100
    val resetsAtEpochMs: Long,   // absolute reset time
)

/** A usage window that covers one model, such as the weekly Fable limit. */
data class LabeledWindow(
    val key: String,
    val window: Window,
    val labelOverride: String? = null,
) {
    val label: String get() = labelOverride ?: key
}

/** Parsed snapshot of the /usage endpoint. */
data class UsageSnapshot(
    /** Null on plans without a 5-hour limit; the endpoint then sends "five_hour": null. */
    val fiveHour: Window?,
    val sevenDay: Window,
    val extras: List<LabeledWindow>,
    val fetchedAtEpochMs: Long,
    /** All top-level keys of the response, for the debug screen. Not persisted. */
    val topLevelKeys: List<String> = emptyList(),
    /** Raw response body, for the debug screen. Not persisted. */
    val rawBody: String = "",
) {
    companion object {
        fun parse(body: String, now: Long): UsageSnapshot {
            val root = JSONObject(body)
            val keys = root.keys().asSequence().toList()
            // Besides the weekly limit for all models only Fable's gets a row. The answer carries
            // other windows too, some with internal names; "Test fetch now" shows them all.
            val fable = topLevelFable(root) ?: limitsFable(root)
            return UsageSnapshot(
                fiveHour = fiveHourWindow(root),
                sevenDay = root.getJSONObject("seven_day").toWindow(),
                extras = listOfNotNull(fable).map { LabeledWindow("Fable", it) },
                fetchedAtEpochMs = now,
                topLevelKeys = keys,
                rawBody = body,
            )
        }

        /**
         * Plans without a 5-hour limit send null, or a window with no reset time. An untouched
         * window looks the same (0%, no reset time) and has nothing to show yet either.
         */
        private fun fiveHourWindow(root: JSONObject): Window? {
            val o = root.optJSONObject("five_hour") ?: return null
            if (o.isNull("utilization") || o.isNull("resets_at")) return null
            return o.toWindow().takeIf { it.resetsAtEpochMs > 0L }
        }

        /** A stored 5-hour figure counts only until its reset time; after that it's history. */
        fun fiveHourIsCurrent(utilization: Float, resetsAtEpochMs: Long, now: Long): Boolean =
            utilization >= 0f && resetsAtEpochMs > now

        private fun topLevelFable(root: JSONObject): Window? {
            val o = root.optJSONObject("seven_day_fable") ?: return null
            return if (o.isNull("utilization") || o.isNull("resets_at")) null else o.toWindow()
        }

        /**
         * The Fable limit in the "limits" array, which looks like
         * {"kind":"weekly_scoped","scope":{"model":{"id":null,"display_name":"Fable"}}}.
         * A limit for one model that doesn't say which counts as Fable, unless a named one is there.
         */
        private fun limitsFable(root: JSONObject): Window? {
            val arr = root.optJSONArray("limits") ?: return null
            var unnamed: Window? = null
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.isNull("percent") || o.isNull("resets_at")) continue
                val window = Window(
                    o.optDouble("percent", 0.0).toFloat(),
                    Iso8601.toEpochMs(o.optString("resets_at", "")),
                )
                val kind = o.text("kind").orEmpty()
                val name = modelName(o)
                when {
                    listOfNotNull(name, kind).any { it.contains("fable", ignoreCase = true) } -> return window
                    kind == "weekly_scoped" && name == null && o.optJSONObject("scope")?.text("surface") == null ->
                        unnamed = unnamed ?: window
                }
            }
            return unnamed
        }

        private fun modelName(limit: JSONObject): String? {
            val scope = limit.optJSONObject("scope") ?: return limit.text("scope")
            val model = scope.optJSONObject("model") ?: return scope.text("model")
            return listOf("display_name", "displayName", "name", "id").firstNotNullOfOrNull { model.text(it) }
        }

        private fun JSONObject.text(key: String): String? =
            if (isNull(key)) null else (opt(key) as? String)?.trim()?.ifBlank { null }

        private fun JSONObject.toWindow(): Window {
            val util = optDouble("utilization", 0.0).toFloat()
            val reset = optString("resets_at", "")
            return Window(util, Iso8601.toEpochMs(reset))
        }
    }
}
