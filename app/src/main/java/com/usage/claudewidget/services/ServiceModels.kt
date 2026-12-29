package com.usage.claudewidget.services

import org.json.JSONArray
import org.json.JSONObject

/**
 * One line on the widget. [usedPct] fills the bar (null = no bar). [value] is the headline
 * figure when it isn't the percentage itself, e.g. "84,200 left".
 */
data class Meter(
    val label: String,
    val usedPct: Float?,
    val value: String? = null,
    /** Absolute time of the next reset or refill; 0 = unknown. */
    val resetsAtEpochMs: Long = 0L,
)

/** What a service last reported. Holds no credentials, so it can live in plain prefs. */
data class ServiceSnapshot(
    val meters: List<Meter>,
    /** Extra figures for the app screen; not shown on the widget. */
    val detail: String = "",
    val fetchedAtEpochMs: Long,
) {
    fun toJson(): String = JSONObject()
        .put("detail", detail)
        .put("fetched_at", fetchedAtEpochMs)
        .put("meters", JSONArray().apply {
            meters.forEach { m ->
                put(
                    JSONObject()
                        .put("label", m.label)
                        .put("reset", m.resetsAtEpochMs)
                        .putOpt("used", m.usedPct?.toDouble())
                        .putOpt("value", m.value)
                )
            }
        })
        .toString()

    companion object {
        fun fromJson(raw: String?): ServiceSnapshot? {
            if (raw.isNullOrBlank()) return null
            return try {
                val o = JSONObject(raw)
                val arr = o.getJSONArray("meters")
                ServiceSnapshot(
                    meters = (0 until arr.length()).map { i ->
                        val m = arr.getJSONObject(i)
                        Meter(
                            label = m.getString("label"),
                            usedPct = if (m.has("used")) m.getDouble("used").toFloat() else null,
                            value = if (m.has("value")) m.getString("value") else null,
                            resetsAtEpochMs = m.getLong("reset"),
                        )
                    },
                    detail = o.optString("detail", ""),
                    fetchedAtEpochMs = o.getLong("fetched_at"),
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

sealed interface ServiceResult {
    data class Success(val snapshot: ServiceSnapshot) : ServiceResult
    /** The key or sign-in was refused; the user has to act. [reason] is shown in the app. */
    data class NeedsAuth(val reason: String) : ServiceResult
    /** Temporary trouble (no network, server error). The last snapshot stays on show. */
    data class Soft(val reason: String) : ServiceResult
}
