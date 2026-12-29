package com.usage.claudewidget.data

/** A Claude Duet channel the widget opens with one tap. */
data class ChannelLink(val name: String, val url: String)

/**
 * Reads the list the user pastes: one channel to a line, "Name | https://claude.ai/messages/...".
 * The list stays on the phone; none of it belongs in the code.
 */
object ChannelLinks {
    const val MAX = 12
    private val ADDRESS = Regex("""https://claude\.ai/messages/[A-Za-z0-9_-]+""")
    private val LIST_MARK = Regex("""^\s*(?:[-*•]|\d+[.)])\s+""")

    class Parsed(val links: List<ChannelLink>, /** 1-based numbers of the lines that didn't fit. */ val badLines: List<Int>)

    fun parse(text: String): Parsed {
        val links = mutableListOf<ChannelLink>()
        val bad = mutableListOf<Int>()
        text.lines().forEachIndexed { i, line ->
            if (line.isBlank()) return@forEachIndexed
            val address = ADDRESS.find(line)
            val name = address?.let {
                line.substring(0, it.range.first).replace(LIST_MARK, "").trim(*EDGES)
            }.orEmpty()
            if (address == null || name.isEmpty() || links.size == MAX) bad += i + 1
            else links += ChannelLink(name.take(40), address.value)
        }
        return Parsed(links, bad)
    }

    fun format(links: List<ChannelLink>): String = links.joinToString("\n") { "${it.name} | ${it.url}" }

    /** Fills rows of [width] with chips in order; widths are estimates, as a widget can't measure text. */
    fun rows(links: List<ChannelLink>, width: Float): List<List<ChannelLink>> {
        val rows = mutableListOf<MutableList<ChannelLink>>()
        var used = 0f
        links.forEach { link ->
            val w = link.name.length * CHAR_DP + CHIP_PADDING_DP * 2
            if (rows.isEmpty() || used + CHIP_GAP_DP + w > width) {
                rows += mutableListOf(link)
                used = w
            } else {
                rows.last() += link
                used += CHIP_GAP_DP + w
            }
        }
        return rows
    }

    const val CHIP_PADDING_DP = 9f
    const val CHIP_GAP_DP = 6f
    private const val CHAR_DP = 6.4f // average at 12sp
    private val EDGES = charArrayOf(' ', '\t', '|', ',', ';', ':', '=', '-', '[', ']', '(', ')', '<', '>', '"', '\u00A0')
}
