package com.usage.claudewidget.services

import org.json.JSONObject
import java.util.Locale

/** Pure response parsing, free of Android classes so it can be unit-tested on the JVM. */
object ServiceParsers {

    // ---- ElevenLabs: GET https://api.elevenlabs.io/v1/user/subscription ----

    fun elevenLabs(body: String, now: Long): ServiceSnapshot {
        val o = JSONObject(body)
        val used = o.number("character_count") ?: throw IllegalArgumentException("no character_count")
        val limit = o.number("character_limit") ?: throw IllegalArgumentException("no character_limit")
        val left = (limit - used).coerceAtLeast(0.0)
        return ServiceSnapshot(
            meters = listOf(
                Meter(
                    label = "ElevenLabs credits",
                    usedPct = percent(used, limit),
                    value = "${credits(left)} left",
                    resetsAtEpochMs = seconds(o.number("next_character_count_reset_unix")),
                )
            ),
            detail = "${credits(used)} of ${credits(limit)} credits used" +
                (o.text("tier")?.let { " · ${it.replace('_', ' ')} plan" } ?: ""),
            fetchedAtEpochMs = now,
        )
    }

    // ---- Manus: GET https://api.manus.ai/v2/usage.availableCredits ----

    fun manus(body: String, now: Long): ServiceSnapshot {
        val root = JSONObject(body)
        // The docs put the fields at the top level; accept a "data" wrapper as well.
        val o = root.optJSONObject("data") ?: root
        // total_credits is the balance Manus calls authoritative; never add up the parts.
        val total = o.number("total_credits") ?: throw IllegalArgumentException("no total_credits")
        val monthly = o.number("pro_monthly_credits") ?: 0.0
        val periodic = o.number("periodic_credits") ?: 0.0
        val maxRefresh = o.number("max_refresh_credits") ?: 0.0
        val refresh = o.number("refresh_credits") ?: 0.0
        val periodEnd = seconds(o.number("current_period_end"))
        val nextRefresh = seconds(o.number("next_refresh_time"))

        val parts = buildList {
            if (monthly > 0) add("monthly ${credits(periodic)} of ${credits(monthly)}")
            if (maxRefresh > 0) {
                val every = o.text("refresh_interval") ?: "refresh"
                add("$every ${credits(refresh)} of ${credits(maxRefresh)}")
            }
            o.number("addon_credits")?.takeIf { it > 0 }?.let { add("add-on ${credits(it)}") }
            o.number("free_credits")?.takeIf { it > 0 }?.let { add("free ${credits(it)}") }
            o.number("event_credits")?.takeIf { it > 0 }?.let { add("event ${credits(it)}") }
        }
        return ServiceSnapshot(
            meters = listOf(
                Meter(
                    label = "Manus credits",
                    // Only a monthly quota gives the bar something to be a share of.
                    usedPct = if (monthly > 0) percent(monthly - periodic, monthly) else null,
                    value = "${credits(total)} left",
                    // An ended plan can report a past date, so only future times count.
                    resetsAtEpochMs = listOf(periodEnd, nextRefresh).firstOrNull { it > now } ?: 0L,
                )
            ),
            detail = if (parts.isEmpty()) "" else "Left: " + parts.joinToString(" · "),
            fetchedAtEpochMs = now,
        )
    }

    // ---- ChatGPT: GET https://chatgpt.com/backend-api/wham/usage ----

    /** Percentages of the plan's Work/Codex allowance, as ChatGPT's own Usage page shows them. */
    fun chatGpt(body: String, now: Long): ServiceSnapshot {
        val o = JSONObject(body)
        require(o.has("rate_limit") || o.has("plan_type")) { "not a usage response" }
        val meters = windows(o.optJSONObject("rate_limit"), "ChatGPT").ifEmpty {
            // The plan reports no window right now; say so rather than show a made-up 0%.
            listOf(Meter(label = "ChatGPT", usedPct = null, value = "no limit shown"))
        }
        val extras = o.optJSONArray("additional_rate_limits")?.let { arr ->
            (0 until arr.length()).flatMap { i ->
                val e = arr.optJSONObject(i) ?: return@flatMap emptyList<Meter>()
                val name = e.text("limit_name") ?: e.text("metered_feature") ?: "Other"
                windows(e.optJSONObject("rate_limit"), name)
            }
        }.orEmpty()
        val balance = o.optJSONObject("credits")?.number("balance")?.takeIf { it > 0 }
        val detail = buildList {
            o.text("plan_type")?.let { add("${it.replace('_', ' ')} plan") }
            extras.forEach { add("${it.label} ${it.usedPct?.toInt() ?: 0}%") }
            balance?.let { add("extra credits ${credits(it)}") }
        }.joinToString(" · ")
        return ServiceSnapshot(meters, detail, now)
    }

    private fun windows(rateLimit: JSONObject?, name: String): List<Meter> =
        listOf("primary_window", "secondary_window").mapNotNull { key ->
            val w = rateLimit?.optJSONObject(key) ?: return@mapNotNull null
            val used = w.number("used_percent") ?: return@mapNotNull null
            Meter(
                label = "$name ${windowLabel(w.number("limit_window_seconds"))}".trim(),
                usedPct = used.toFloat().coerceIn(0f, 100f),
                resetsAtEpochMs = seconds(w.number("reset_at")),
            )
        }

    /** 18000 → "5-hour", 604800 → "weekly", 2592000 → "monthly". */
    fun windowLabel(seconds: Double?): String {
        val hours = Math.round((seconds ?: 0.0) / 3600)
        return when {
            hours <= 0 -> ""
            hours == 24L -> "daily"
            hours == 168L -> "weekly"
            hours == 720L -> "monthly"
            hours % 24 == 0L -> "${hours / 24}-day"
            else -> "${hours}-hour"
        }
    }

    /** Signed-in session from https://chatgpt.com/api/auth/session; null when signed out. */
    fun chatGptSession(body: String): ChatGptAuth? = try {
        val o = JSONObject(body)
        o.text("accessToken")?.let { ChatGptAuth(it, o.optJSONObject("account")?.text("id")) }
    } catch (_: Exception) {
        null
    }

    /** Error text of an ElevenLabs refusal: detail.status or detail.code. */
    fun elevenLabsErrorCode(body: String): String = try {
        val d = JSONObject(body).optJSONObject("detail")
        listOfNotNull(d?.text("status"), d?.text("code")).joinToString(" ")
    } catch (_: Exception) {
        ""
    }

    // ---- helpers ----

    fun credits(v: Double): String = String.format(Locale.US, "%,d", Math.round(v))

    private fun percent(part: Double, whole: Double): Float =
        if (whole <= 0) 100f else (part / whole * 100).coerceIn(0.0, 100.0).toFloat()

    private fun seconds(v: Double?): Long = if (v == null || v <= 0) 0L else (v * 1000).toLong()

    /** Numbers arrive as JSON numbers or decimal strings, depending on the field. */
    private fun JSONObject.number(key: String): Double? {
        if (isNull(key)) return null
        return when (val v = opt(key)) {
            is Number -> v.toDouble()
            is String -> v.trim().toDoubleOrNull()
            else -> null
        }?.takeIf { it.isFinite() }
    }

    // Android's optString turns JSON null into the word "null"; this doesn't.
    private fun JSONObject.text(key: String): String? =
        if (isNull(key)) null else (opt(key) as? String)?.trim()?.ifBlank { null }
}

/** ChatGPT web session. Deliberately not a data class, so the token can't leak via toString(). */
class ChatGptAuth(val accessToken: String, val accountId: String?)
