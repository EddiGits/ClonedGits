package com.usage.claudewidget.data

import org.json.JSONArray
import java.text.BreakIterator

/** A Claude Duet channel the widget opens with one tap. */
data class ChannelLink(val name: String, val url: String)

/**
 * Reads the list the user pastes: one channel to a line, "Name | https://claude.ai/messages/...".
 * The list stays on the phone; none of it belongs in the code.
 */
object ChannelLinks {
    const val MAX = 50
    private val ADDRESS = Regex("""https://claude\.ai/messages/[A-Za-z0-9_-]+""")
    private val ID = Regex("[a-z]+_[A-Za-z0-9]+")
    private val LIST_MARK = Regex("""^\s*(?:[-*•]|\d+[.)])\s+""")

    class Parsed(val links: List<ChannelLink>, /** 1-based numbers of the lines that didn't fit. */ val badLines: List<Int>)

    fun parse(text: String, max: Int = MAX): Parsed {
        val links = mutableListOf<ChannelLink>()
        val bad = mutableListOf<Int>()
        text.lines().forEachIndexed { i, line ->
            if (line.isBlank()) return@forEachIndexed
            val address = ADDRESS.find(line)
            val name = address?.let {
                line.substring(0, it.range.first).replace(LIST_MARK, "").trim(*EDGES)
            }.orEmpty()
            if (address == null || name.isEmpty() || links.size == max) bad += i + 1
            else links += ChannelLink(cleanName(name), address.value)
        }
        return Parsed(links, bad)
    }

    /** Turns the page reader's [[id, name], ...] into links; anything odd is left out. */
    fun fromPage(pairs: JSONArray, folder: String = "messages", idStart: String = "chan_"): List<ChannelLink> = (0 until pairs.length()).mapNotNull { i ->
        val pair = pairs.optJSONArray(i) ?: return@mapNotNull null
        val id = pair.optString(0)
        val name = cleanName(pair.optString(1))
        if (!id.startsWith(idStart) || !ID.matches(id) || name.isEmpty()) null
        else ChannelLink(name, "https://claude.ai/$folder/$id")
    }.distinctBy { it.url }

    /**
     * Everything to offer: what's on the widget now, then what else is known. The first name wins,
     * so one the user gave stays.
     */
    fun offer(vararg lists: List<ChannelLink>): List<ChannelLink> =
        lists.asList().flatten().distinctBy { it.url }

    /** [links] in the user's own [order] of addresses; ones that aren't in it yet go last. */
    fun arrange(links: List<ChannelLink>, order: List<String>): List<ChannelLink> {
        val place = order.withIndex().associate { (i, url) -> url to i }
        return links.sortedBy { place[it.url] ?: Int.MAX_VALUE }
    }

    /** Takes the channel at [url] to place [to], or the nearest one there is. */
    fun move(links: List<ChannelLink>, url: String, to: Int): List<ChannelLink> {
        val from = links.indexOfFirst { it.url == url }
        if (from < 0) return links
        return links.toMutableList().apply { add(to.coerceIn(0, lastIndex), removeAt(from)) }
    }

    /** Where a row lands that was dragged [offset] down (or up, below 0): past each row it covers by half. */
    fun dropPlace(heights: List<Int>, from: Int, offset: Float): Int {
        var place = from
        var left = Math.abs(offset)
        val step = if (offset < 0) -1 else 1
        while (place + step in heights.indices && left > heights[place + step] / 2f) {
            place += step
            left -= heights[place]
        }
        return place
    }

    /** A name as it is kept: one line without the separator of the "Name | address" form; empty when nothing is left of it. */
    fun cleanName(name: String): String =
        name.replace(Regex("""[|\s]+"""), " ").trim(*EDGES).let { clean -> letters(clean).take(40).joinToString("") }

    fun format(links: List<ChannelLink>): String = links.joinToString("\n") { "${it.name} | ${it.url}" }

    /** What the eye sees as single characters: an emoji can be several in a String. */
    fun letters(text: String): List<String> {
        val it = BreakIterator.getCharacterInstance().apply { setText(text) }
        val out = mutableListOf<String>()
        var from = it.first()
        var to = it.next()
        while (to != BreakIterator.DONE) {
            out += text.substring(from, to)
            from = to
            to = it.next()
        }
        return out
    }

    private val EDGES = charArrayOf(' ', '\t', '|', ',', ';', ':', '=', '-', '[', ']', '(', ')', '<', '>', '"', '\u00A0')
}
