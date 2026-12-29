package com.usage.claudewidget.data

import org.json.JSONArray
import org.json.JSONObject

data class SessionGroup(val name: String, val sessions: List<ChannelLink>, val closed: Boolean = false)

/**
 * The user's Claude Code sessions, sorted into groups of their own. It is only a list: moving or
 * removing something here never touches the session itself. Every change gives a new book, so the
 * last one can be undone.
 */
data class SessionBook(
    val groups: List<SessionGroup> = emptyList(),
    /** Addresses the user removed, so that a later lookup doesn't bring them back. */
    val removed: Set<String> = emptySet(),
) {
    val all: List<ChannelLink> get() = groups.flatMap { it.sessions }

    /** Sessions whose name or group has every word of [query], with their group. */
    fun search(query: String): List<Pair<SessionGroup, ChannelLink>> = groups.flatMap { g ->
        g.sessions.filter { matches("${it.name} ${g.name}", query) }.map { g to it }
    }

    /** Adds sessions found on claude.ai that aren't in the list and weren't removed from it. */
    fun withFound(found: List<ChannelLink>): SessionBook {
        val known = all.map { it.url }.toSet() + removed
        val new = found.distinctBy { it.url }.filter { it.url !in known }
        return if (new.isEmpty()) this else into(UNSORTED) { new + it }
    }

    /** Adds a pasted list; a session already here moves to its pasted group and name. */
    fun withPasted(pasted: List<SessionGroup>): SessionBook {
        val urls = pasted.flatMap { it.sessions }.map { it.url }.toSet()
        val rest = copy(groups = groups.map { g -> g.copy(sessions = g.sessions.filter { it.url !in urls }) }, removed = removed - urls)
        return pasted.fold(rest) { book, g -> book.into(g.name) { it + g.sessions } }.tidy()
    }

    fun move(url: String, group: String): SessionBook {
        val link = all.firstOrNull { it.url == url } ?: return this
        return without(url).into(group) { it + link }.tidy()
    }

    /** One place up (-1) or down (+1) inside its group. */
    fun shift(url: String, by: Int): SessionBook = copy(groups = groups.map { g ->
        g.copy(sessions = g.sessions.moved(g.sessions.indexOfFirst { it.url == url }, by))
    })

    fun rename(url: String, name: String): SessionBook = copy(groups = groups.map { g ->
        g.copy(sessions = g.sessions.map { if (it.url == url) it.copy(name = name) else it })
    })

    /** Takes a session off the list. It stays in Claude. */
    fun remove(url: String): SessionBook = without(url).copy(removed = removed + url).tidy()

    fun addGroup(name: String): SessionBook =
        if (name.isBlank() || groups.any { it.name == name }) this else copy(groups = groups + SessionGroup(name, emptyList()))

    fun renameGroup(old: String, new: String): SessionBook =
        if (new.isBlank() || groups.any { it.name == new }) this
        else copy(groups = groups.map { if (it.name == old) it.copy(name = new) else it })

    /** Its sessions aren't lost: they go to the unsorted ones. */
    fun removeGroup(name: String): SessionBook {
        val sessions = groups.firstOrNull { it.name == name }?.sessions ?: return this
        val rest = copy(groups = groups.filter { it.name != name })
        return if (sessions.isEmpty() || name == UNSORTED) rest else rest.into(UNSORTED) { it + sessions }
    }

    fun shiftGroup(name: String, by: Int): SessionBook =
        copy(groups = groups.moved(groups.indexOfFirst { it.name == name }, by))

    fun toggle(name: String): SessionBook =
        copy(groups = groups.map { if (it.name == name) it.copy(closed = !it.closed) else it })

    private fun without(url: String) =
        copy(groups = groups.map { g -> g.copy(sessions = g.sessions.filter { it.url != url }) })

    private fun into(group: String, change: (List<ChannelLink>) -> List<ChannelLink>): SessionBook =
        if (groups.any { it.name == group }) {
            copy(groups = groups.map { if (it.name == group) it.copy(sessions = change(it.sessions)) else it })
        } else copy(groups = groups + SessionGroup(group, change(emptyList())))

    /** The unsorted group is only there while something is in it. */
    private fun tidy() = copy(groups = groups.filter { it.name != UNSORTED || it.sessions.isNotEmpty() })

    fun toJson(): String = JSONObject()
        .put("removed", JSONArray(removed.toList()))
        .put("groups", JSONArray().apply {
            groups.forEach { g ->
                put(
                    JSONObject().put("name", g.name).put("closed", g.closed)
                        .put("sessions", JSONArray().apply { g.sessions.forEach { put(JSONArray(listOf(it.name, it.url))) } })
                )
            }
        })
        .toString()

    class Pasted(val groups: List<SessionGroup>, /** 1-based numbers of the lines that didn't fit. */ val badLines: List<Int>)

    companion object {
        const val UNSORTED = "Not in a group"
        private val ADDRESS = Regex("""https://claude\.ai/[A-Za-z0-9/_-]+""")

        /** Whether [text] has every word of [query], in any order and case. */
        fun matches(text: String, query: String): Boolean =
            query.split(Regex("""\s+""")).all { text.contains(it, ignoreCase = true) }

        fun fromJson(raw: String?): SessionBook = try {
            val o = JSONObject(raw!!)
            val groups = o.getJSONArray("groups")
            val removed = o.getJSONArray("removed")
            SessionBook(
                groups = (0 until groups.length()).map { i ->
                    val g = groups.getJSONObject(i)
                    val list = g.getJSONArray("sessions")
                    SessionGroup(
                        g.getString("name"),
                        (0 until list.length()).map { k -> list.getJSONArray(k).let { ChannelLink(it.getString(0), it.getString(1)) } },
                        g.optBoolean("closed"),
                    )
                },
                removed = (0 until removed.length()).map { removed.getString(it) }.toSet(),
            )
        } catch (_: Exception) {
            SessionBook()
        }

        /** Lines "Name | https://claude.ai/…"; a line "# Name" starts a group, which may stay empty. */
        fun parse(text: String): Pasted {
            val groups = linkedMapOf<String, MutableList<ChannelLink>>()
            val bad = mutableListOf<Int>()
            var group = UNSORTED
            text.lines().forEachIndexed { i, line ->
                val address = ADDRESS.find(line)
                val name = ChannelLinks.cleanName(line.substring(0, address?.range?.first ?: line.length).trimStart('#'))
                when {
                    line.isBlank() -> Unit
                    address == null && line.trimStart().startsWith("#") && name.isNotEmpty() -> {
                        group = name
                        groups.getOrPut(name) { mutableListOf() }
                    }
                    address == null || name.isEmpty() -> bad += i + 1
                    else -> groups.getOrPut(group) { mutableListOf() } += ChannelLink(name, address.value)
                }
            }
            return Pasted(groups.map { (n, s) -> SessionGroup(n, s.distinctBy { it.url }) }, bad)
        }

        private fun <T> List<T>.moved(from: Int, by: Int): List<T> {
            val to = from + by
            if (from !in indices || to !in indices) return this
            return toMutableList().apply { add(to, removeAt(from)) }
        }
    }
}
