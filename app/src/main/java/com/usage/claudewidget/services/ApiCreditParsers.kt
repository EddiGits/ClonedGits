package com.usage.claudewidget.services

import org.json.JSONObject
import java.util.Locale

/** Reads the monthly API credit from what the billing pages load. Free of Android classes. */
object ApiCreditParsers {
    /** The credit that Claude's Ultra plan gives each month, in dollars. */
    private const val CLAUDE_MONTH = 200.0
    private const val DAY_MS = 86_400_000L

    /** One answer the page got: the path it asked and the text that came back. */
    class Answer(val path: String, val body: String) {
        /** Path and field names, without ids or values, to see what changed when nothing fits. */
        fun shape(): String {
            val what = path.split('/').filter { it.isNotEmpty() && !it.any(Char::isDigit) }.takeLast(2).joinToString("/")
            val keys = json()?.keys()?.asSequence()?.take(8)?.joinToString(",") ?: "not an object"
            return "$what{$keys}"
        }

        fun json(): JSONObject? = try {
            JSONObject(body)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * The Console's balance: ".../prepaid/credits" answers {"amount": cents left, ...}. Zero is
     * no answer here, as it can't tell a credit that was never claimed from one that is used up.
     */
    fun claude(answers: List<Answer>, now: Long): ServiceSnapshot? {
        val o = answers.lastOrNull { it.path.endsWith("/prepaid/credits") }?.json() ?: return null
        val left = (o.opt("amount") as? Number)?.toDouble()?.div(100)?.takeIf { it > 0 } ?: return null
        return ServiceSnapshot(
            meters = listOf(
                Meter(
                    label = "Claude API monthly",
                    // More than a month's credit means other money is in the balance too.
                    usedPct = if (left > CLAUDE_MONTH) null else percent(CLAUDE_MONTH - left, CLAUDE_MONTH),
                    value = "${dollars(left)} left",
                )
            ),
            detail = "Balance in the Console, against ${dollars(CLAUDE_MONTH)} a month",
            fetchedAtEpochMs = now,
        )
    }

    /**
     * OpenAI's credit grants: {"grants":{"data":[{"grant_amount":100,"used_amount":12.5,
     * "effective_at":…,"expires_at":…}]}}, in dollars and seconds. Only grants that run for about
     * a month count, as bought credits last longer.
     */
    fun openAi(answers: List<Answer>, now: Long): ServiceSnapshot? {
        val data = answers.lastOrNull { "credit_grants" in it.path }?.json()
            ?.optJSONObject("grants")?.optJSONArray("data") ?: return null
        var granted = 0.0
        var used = 0.0
        var expires = Long.MAX_VALUE
        var length = 0L
        for (i in 0 until data.length()) {
            val g = data.optJSONObject(i) ?: continue
            val amount = (g.opt("grant_amount") as? Number)?.toDouble() ?: continue
            val spent = (g.opt("used_amount") as? Number)?.toDouble() ?: continue
            val from = ((g.opt("effective_at") as? Number)?.toDouble() ?: continue).toLong() * 1000
            val to = ((g.opt("expires_at") as? Number)?.toDouble() ?: continue).toLong() * 1000
            if (now !in from until to || to - from > 40 * DAY_MS) continue
            granted += amount
            used += spent
            if (to < expires) {
                expires = to
                length = to - from
            }
        }
        if (granted <= 0) return null
        return ServiceSnapshot(
            meters = listOf(
                Meter(
                    label = "ChatGPT API monthly",
                    usedPct = percent(used, granted),
                    value = "${dollars((granted - used).coerceAtLeast(0.0))} left",
                    resetsAtEpochMs = expires,
                    periodMs = length,
                )
            ),
            detail = "${dollars(used)} of ${dollars(granted)} used",
            fetchedAtEpochMs = now,
        )
    }

    /** "$152" or "$7.25": cents only where they matter. Cut off, never rounded up. */
    fun dollars(v: Double): String {
        val cents = Math.floor(v * 100 + 1e-6).toLong()
        return if (cents >= 10_000 || cents % 100 == 0L) "$${cents / 100}"
        else String.format(Locale.US, "$%d.%02d", cents / 100, cents % 100)
    }

    private fun percent(part: Double, whole: Double): Float =
        (part / whole * 100).coerceIn(0.0, 100.0).toFloat()
}
