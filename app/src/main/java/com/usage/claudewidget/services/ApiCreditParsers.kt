package com.usage.claudewidget.services

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.time.DateTimeException
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale

/** Reads the monthly API credit from what the billing pages load and show. Free of Android classes. */
object ApiCreditParsers {
    private const val DAY_MS = 86_400_000L

    /** One answer the page got: the path it asked and the text that came back. */
    class Answer(val path: String, val body: String) {
        /** Path, field names and list lengths, without ids or values, to see what changed when nothing fits. */
        fun shape(): String {
            val what = path.split('/').filter { it.isNotEmpty() && !it.any(Char::isDigit) }.takeLast(2).joinToString("/")
            val value = try {
                JSONTokener(body).nextValue()
            } catch (_: Exception) {
                null
            }
            val fields = describe(value, 3).ifEmpty { "{no fields}" }
            return what + if (fields.length > 240) fields.take(240) + "…" else fields
        }

        fun json(): JSONObject? = try {
            JSONObject(body)
        } catch (_: Exception) {
            null
        }

        private fun describe(value: Any?, deeper: Int): String = when (value) {
            is JSONObject -> value.keys().asSequence()
                .filterNot { k -> k.any(Char::isDigit) } // could be an id
                .joinToString(",", "{", "}") { it + if (deeper > 0) describe(value.opt(it), deeper - 1) else "" }
            is JSONArray -> "[${value.length()}]" + if (deeper > 0) describe(value.opt(0), deeper - 1) else ""
            else -> ""
        }
    }

    /** What was read from a billing page so far. */
    class Page(
        val answers: List<Answer>,
        /** Lines of the page's own table of credits, a line break between their cells. */
        val rows: List<String> = emptyList(),
        /** The page's one-line sum, "$12.00 promotional credit available". */
        val sum: String = "",
        /** The page shows its balance, so a credit would be on it by now. */
        val shown: Boolean = false,
    )

    sealed interface Reading {
        /** [sure] is false while a better figure may still turn up on the page. */
        class Found(val snapshot: ServiceSnapshot, val sure: Boolean = true) : Reading
        /** The page has loaded and has no credit of this plan on it. */
        class Missing(val reason: String) : Reading
    }

    private class Row(val left: Double, val total: Double, /** 0 = unknown. */ val expires: Long)

    private val AMOUNTS = Regex("""\$\s*([\d,]+(?:\.\d+)?)\s*of\s*(?:US)?\s*\$\s*([\d,]+(?:\.\d+)?)""")
    private val AMOUNT = Regex("""\$\s*([\d,]+(?:\.\d+)?)""")

    /**
     * The plan's credit under "Promotional credits" on the Console's billing page: a line like
     * "API credit (plan) · $150.00 of $200.00 · … · Jan 5, 2027". The balance above it is only
     * bought credit, so it is never used here. No answer that the page loads is known to hold
     * these figures, so they are read from the page as it shows them.
     */
    fun claude(page: Page, now: Long, zone: ZoneId = ZoneId.systemDefault()): Reading? {
        val rows = page.rows.mapNotNull { row(it, now, zone) }
        // Only one can be running, as the credit doesn't carry over: the one that ends last.
        val credit = rows.filter { it.expires == 0L || it.expires > now }.maxWithOrNull(compareBy({ it.expires }, { it.left }))
        if (credit != null) return Reading.Found(
            ServiceSnapshot(
                meters = listOf(
                    Meter(
                        label = "Claude API monthly",
                        usedPct = percent(credit.total - credit.left, credit.total),
                        value = "${dollars(credit.left)} left",
                        resetsAtEpochMs = credit.expires,
                        periodMs = ServiceParsers.monthBefore(credit.expires),
                    )
                ),
                detail = "${dollars(credit.left)} of ${dollars(credit.total)} left. Bought credit isn't counted.",
                fetchedAtEpochMs = now,
            )
        )
        val sum = AMOUNT.find(page.sum)?.let { number(it.groupValues[1]) } ?: 0.0
        if (sum > 0) return Reading.Found(
            ServiceSnapshot(
                meters = listOf(Meter(label = "Claude API monthly", usedPct = null, value = "${dollars(sum)} left")),
                detail = "All promotional credit in the Console. The page didn't show how much there was at first.",
                fetchedAtEpochMs = now,
            ),
            sure = false,
        )
        return if (page.shown) Reading.Missing(missing("Claude Console")) else null
    }

    private fun row(text: String, now: Long, zone: ZoneId): Row? {
        val (left, total) = AMOUNTS.find(text)?.destructured ?: return null
        val all = number(total).takeIf { it > 0 } ?: return null
        val dates = dates(text, zone)
        val last = dates.maxOrNull() ?: 0L
        // A single day in the past may be when the credit came, so it doesn't say that it's over.
        val expires = if (last <= now && dates.size < 2) 0L else last
        return Row(number(left), all, expires)
    }

    /**
     * OpenAI's credit grants: {"grants":{"data":[{"grant_amount":100,"used_amount":12.5,
     * "effective_at":…,"expires_at":…}]}}, in dollars and seconds. A grant counts by how long it
     * runs, about a month, as bought credits last longer; never by its name or size, since the
     * first one is smaller when the credit is claimed partway through a month. For the same
     * reason the percent is of what was granted.
     */
    fun openAi(page: Page, now: Long): Reading? {
        val answer = page.answers.lastOrNull { "credit_grants" in it.path }?.json() ?: return null
        val data = answer.optJSONArray("grants") ?: answer.optJSONObject("grants")?.optJSONArray("data") ?: return null
        var granted = 0.0
        var used = 0.0
        var expires = Long.MAX_VALUE
        var length = 0L
        for (i in 0 until data.length()) {
            val g = data.optJSONObject(i) ?: continue
            val amount = money(g, "grant_amount", "amount") ?: continue
            val spent = money(g, "used_amount", "used") ?: continue
            val to = time(g, "expires_at") ?: continue
            val from = time(g, "effective_at", "created_at") ?: now
            if (now !in from until to || to - from > 40 * DAY_MS) continue
            granted += amount
            used += spent
            if (to < expires) {
                expires = to
                length = to - from
            }
        }
        if (granted <= 0) {
            // The sums still tell what is left beside bought credit, without a percent or a date.
            val free = (money(answer, "total_available") ?: 0.0) - (money(answer, "total_paid_available") ?: 0.0)
            val paidKnown = money(answer, "total_paid_available") != null
            if (paidKnown && free > 0) return Reading.Found(
                ServiceSnapshot(
                    meters = listOf(Meter(label = "ChatGPT API monthly", usedPct = null, value = "${dollars(free)} left")),
                    detail = "All free API credit in this organization. No grant of a single month was recognised.",
                    fetchedAtEpochMs = now,
                ),
                sure = false,
            )
            return Reading.Missing(missing("OpenAI"))
        }
        return Reading.Found(
            ServiceSnapshot(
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
        )
    }

    /** Shown in place of a figure once the page is known to have no credit. */
    fun nothingYet(rowName: String, reason: String, now: Long) = ServiceSnapshot(
        meters = listOf(Meter(label = "$rowName monthly", usedPct = null, value = "No credit yet")),
        detail = reason,
        fetchedAtEpochMs = now,
    )

    private fun missing(where: String) =
        "This $where organization has no monthly credit yet. If you claimed it, it may still be " +
            "on its way or be in another organization. If not, press Claim credit."

    // ---- dates as a page writes them ----
    private const val MONTHS = "jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec"
    private val MONTH_DAY = Regex("""\b($MONTHS)[a-z]*\.?\s+(\d{1,2})(?:st|nd|rd|th)?,?\s+(\d{4})\b""", RegexOption.IGNORE_CASE)
    private val DAY_MONTH = Regex("""\b(\d{1,2})\s+($MONTHS)[a-z]*\.?,?\s+(\d{4})\b""", RegexOption.IGNORE_CASE)
    private val YEAR_FIRST = Regex("""\b(\d{4})-(\d{2})-(\d{2})""")
    private val SLASHES = Regex("""\b(\d{1,2})/(\d{1,2})/(\d{4})\b""")

    /** The end of each day named in [text]. Days that could be read two ways are left out. */
    private fun dates(text: String, zone: ZoneId): List<Long> {
        fun month(name: String) = MONTHS.split('|').indexOf(name.lowercase(Locale.US)) + 1
        val found = MONTH_DAY.findAll(text).map { it.destructured.let { (m, d, y) -> Triple(y, month(m), d.toInt()) } } +
            DAY_MONTH.findAll(text).map { it.destructured.let { (d, m, y) -> Triple(y, month(m), d.toInt()) } } +
            YEAR_FIRST.findAll(text).map { it.destructured.let { (y, m, d) -> Triple(y, m.toInt(), d.toInt()) } } +
            SLASHES.findAll(text).mapNotNull {
                val (a, b, y) = it.destructured
                when {
                    a.toInt() > 12 || a == b -> Triple(y, b.toInt(), a.toInt())
                    b.toInt() > 12 -> Triple(y, a.toInt(), b.toInt())
                    else -> null
                }
            }
        return found.mapNotNull { (y, m, d) ->
            try {
                LocalDate.of(y.toInt(), m, d).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            } catch (_: DateTimeException) {
                null
            }
        }.distinct().toList()
    }

    /** The first of [names] that holds an amount: 12.5, "12.5" or {"value":12.5}. */
    private fun money(o: JSONObject, vararg names: String): Double? = names.firstNotNullOfOrNull { name ->
        val v = o.opt(name)
        ((v as? JSONObject)?.opt("value") ?: v)?.toString()?.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    /** The first of [names] that holds a time, in seconds or as written out. */
    private fun time(o: JSONObject, vararg names: String): Long? = names.firstNotNullOfOrNull { name ->
        val text = o.opt(name)?.toString().orEmpty()
        text.toDoubleOrNull()?.takeIf { it > 0 }?.let { (it * 1000).toLong() }
            ?: runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
    }

    private fun number(text: String): Double = text.replace(",", "").toDoubleOrNull() ?: 0.0

    /** "$152" or "$7.25": cents only where they matter. Cut off, never rounded up. */
    fun dollars(v: Double): String {
        val cents = Math.floor(v * 100 + 1e-6).toLong()
        return if (cents >= 10_000 || cents % 100 == 0L) "$${cents / 100}"
        else String.format(Locale.US, "$%d.%02d", cents / 100, cents % 100)
    }

    private fun percent(part: Double, whole: Double): Float =
        (part / whole * 100).coerceIn(0.0, 100.0).toFloat()
}
