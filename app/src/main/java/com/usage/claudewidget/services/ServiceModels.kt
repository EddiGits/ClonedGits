package com.usage.claudewidget.services

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * One line on the widget. [usedPct] fills the bar (null = no bar). [value] is the headline
 * what's left of a credit, e.g. "84k left", or a word in place of a figure.
 */
data class Meter(
    val label: String,
    val usedPct: Float?,
    val value: String? = null,
    /** Absolute time of the next reset or refill; 0 = unknown. */
    val resetsAtEpochMs: Long = 0L,
    /** Length of the period that ends then; 0 = unknown. */
    val periodMs: Long = 0L,
) {
    /**
     * The headline figure: the percent used, or [value] where the user prefers the number left or
     * no percent can be worked out.
     */
    fun figure(preferNumber: Boolean): String =
        if (value != null && (preferNumber || usedPct == null)) value
        else "${(usedPct ?: 0f).roundToInt()}%"
}

/** What a service last reported. Holds no credentials, so it can live in plain prefs. */
data class ServiceSnapshot(
    val meters: List<Meter>,
    /** Extra figures for the app screen; not shown on the widget. */
    val detail: String = "",
    val fetchedAtEpochMs: Long,
    /** The whole allowance where the widget counts only a part of it; opened by an arrow in the app. */
    val whole: Meter? = null,
    /** More rows for the widget, shown while the service's row is opened with its arrow. */
    val details: List<Meter> = emptyList(),
) {
    fun toJson(): String = JSONObject()
        .put("detail", detail)
        .put("fetched_at", fetchedAtEpochMs)
        .put("meters", JSONArray().apply {
            meters.forEach { put(encode(it)) }
        })
        .putOpt("whole", whole?.let(::encode))
        .put("details", JSONArray().apply {
            details.forEach { put(encode(it)) }
        })
        .toString()

    companion object {
        fun fromJson(raw: String?): ServiceSnapshot? {
            if (raw.isNullOrBlank()) return null
            return try {
                val o = JSONObject(raw)
                fun list(arr: JSONArray?) = (0 until (arr?.length() ?: 0)).map { decode(arr!!.getJSONObject(it)) }
                ServiceSnapshot(
                    meters = list(o.getJSONArray("meters")),
                    detail = o.optString("detail", ""),
                    fetchedAtEpochMs = o.getLong("fetched_at"),
                    whole = o.optJSONObject("whole")?.let(::decode),
                    details = list(o.optJSONArray("details")),
                )
            } catch (_: Exception) {
                null
            }
        }

        private fun encode(m: Meter): JSONObject = JSONObject()
            .put("label", m.label)
            .put("reset", m.resetsAtEpochMs)
            .put("period", m.periodMs)
            .putOpt("used", m.usedPct?.toDouble())
            .putOpt("value", m.value)

        private fun decode(m: JSONObject) = Meter(
            label = m.getString("label"),
            usedPct = if (m.has("used")) m.getDouble("used").toFloat() else null,
            value = if (m.has("value")) m.getString("value") else null,
            resetsAtEpochMs = m.getLong("reset"),
            periodMs = m.optLong("period", 0L),
        )
    }
}

sealed interface ServiceResult {
    data class Success(val snapshot: ServiceSnapshot) : ServiceResult
    /** The key or sign-in was refused; the user has to act. [reason] is shown in the app. */
    data class NeedsAuth(val reason: String) : ServiceResult
    /** Temporary trouble (no network, server error). The last snapshot stays on show. */
    data class Soft(val reason: String) : ServiceResult
}
