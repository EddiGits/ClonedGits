package com.usage.claudewidget.data

import org.json.JSONArray
import org.json.JSONObject

data class SessionGroup(
    val name: String,
    val sessions: List<ChannelLink>,
    val closed: Boolean = false,
    /** Which of the app's group colors it has; null picks one by its place. */
    val color: Int? = null,
    val pinned: Boolean = false,
    val hidden: Boolean = false,
)

/**
 * The user's Claude Code sessions, sorted into groups of their own. It is only a list: moving or
 * removing something here never touches the session itself. Every change gives a new book, so the
 * last one can be undone.
 *
 * A session can wait for its link: it then has the address "wait:<name>", and gets its real one as
 * soon as a session of that name is found.
 */
data class SessionBook(
    val groups: List<SessionGroup> = emptyList(),
    /** Addresses the user removed, so that a later lookup doesn't bring them back. */
    val removed: Set<String> = emptySet(),
    val pinned: Set<String> = emptySet(),
    val hidden: Set<String> = emptySet(),
    /** Address to the name in Claude, for sessions that the user calls something else. */
    val realNames: Map<String, String> = emptyMap(),
    /** Addresses that have had their place, given by the user or taken from Claude's own groups. */
    val sorted: Set<String> = emptySet(),
) {
    val all: List<ChannelLink> get() = groups.flatMap { it.sessions }

    /** Whether there is any group that the app didn't make by itself. */
    val hasGroups: Boolean get() = groups.any { it.name !in OWN_GROUPS }

    val waitingCount: Int get() = all.count { isWaiting(it.url) }

    val hiddenCount: Int get() = groups.sumOf { g -> if (g.hidden) g.sessions.size else g.sessions.count { it.url in hidden } }

    /** The list as it shows: pinned ones first, the unsorted and the archived groups last. */
    fun shown(withHidden: Boolean = false): List<SessionGroup> = groups
        .filter { withHidden || !it.hidden }
        .sortedBy { g -> if (g.name == ARCHIVED) 3 else if (g.name == UNSORTED) 2 else if (g.pinned) 0 else 1 }
        .map { g ->
            g.copy(sessions = g.sessions.filter { withHidden || it.url !in hidden }.sortedBy { if (it.url in pinned) 0 else 1 })
        }

    /** Sessions whose own name, real name or group has every word of [query], with their group. */
    fun search(query: String): List<Pair<SessionGroup, ChannelLink>> = groups.flatMap { g ->
        g.sessions.filter { matches("${it.name} ${realNames[it.url].orEmpty()} ${g.name}", query) }.map { g to it }
    }

    /**
     * Adds sessions found on claude.ai that aren't in the list and weren't removed from it. One that
     * waits here under its name gets its link, and a new name in Claude is taken over, unless the
     * user gave the session a name of their own.
     */
    fun withFound(found: List<ChannelLink>): SessionBook {
        var book = this
        found.distinctBy { it.url }.forEach { link ->
            val here = book.all.firstOrNull { it.url == link.url }
            val waiting = book.all.firstOrNull { isWaiting(it.url) && key(it.name) == key(link.name) }
            book = when {
                here != null && here.name != link.name ->
                    if (book.realNames[link.url] == here.name) book.rename(link.url, link.name).withRealName(link.url, link.name)
                    else book.withRealName(link.url, link.name)
                here != null -> book.withRealName(link.url, link.name)
                link.url in removed -> book
                waiting != null -> book.edit(waiting.url, waiting.name, link.url).withRealName(link.url, link.name)
                else -> book.into(UNSORTED) { it + link }.withRealName(link.url, link.name)
            }
        }
        return book
    }

    /**
     * Sorts what isn't in a group yet by [found], the groups in Claude and their addresses. Each
     * session is sorted once, so what the user moves stays where it is; and a new one follows the
     * others of its group in Claude, wherever the user has them now.
     */
    fun withClaudeGroups(found: List<Pair<String, List<String>>>): SessionBook = found.fold(this) { book, (name, urls) ->
        val now = urls.filter { it in sorted }.mapNotNull { url -> groupOf(url)?.takeIf { it != ARCHIVED } }
            .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        urls.fold(book) { b, url -> if (url in b.sorted || b.groupOf(url) != UNSORTED) b else b.place(url, now ?: name) }
    }

    private fun groupOf(url: String): String? = groups.firstOrNull { g -> g.sessions.any { it.url == url } }?.name

    private fun withRealName(url: String, name: String) = copy(realNames = realNames + (url to name))

    /** The name in Claude, when the user calls the session something else. */
    fun otherName(link: ChannelLink): String? = realNames[link.url]?.takeIf { it != link.name }

    /**
     * Adds a pasted list; a session already here moves to its pasted group and name. A line without a
     * link sorts the session of that name, or waits for it. A list with groups also sets their order.
     */
    fun withPasted(pasted: List<SessionGroup>): SessionBook {
        val byName = all.filterNot { isWaiting(it.url) }.associateBy { key(it.name) }
        val real = realNames.entries.associate { (url, name) -> key(name) to url }
        val lists = pasted.map { g ->
            g.copy(sessions = g.sessions.map { link ->
                if (!isWaiting(link.url)) link
                else byName[key(link.name)] ?: real[key(link.name)]?.let { ChannelLink(link.name, it) } ?: link
            }.distinctBy { it.url })
        }
        val urls = lists.flatMap { it.sessions }.map { it.url }.toSet()
        // A link that comes now ends the wait of its name.
        val names = lists.flatMap { it.sessions }.filterNot { isWaiting(it.url) }.map { waitingFor(it.name) }.toSet()
        val rest = copy(
            groups = groups.map { g -> g.copy(sessions = g.sessions.filter { it.url !in urls && it.url !in names }) },
            removed = removed - urls,
            sorted = sorted + urls.filterNot(::isWaiting),
        )
        val all = lists.fold(rest) { book, g ->
            book.into(g.name) { it + g.sessions }.let { b -> if (g.color == null) b else b.color(g.name, g.color) }
        }
        val order = lists.map { it.name }
        val sorted = if (order.size < 2) all.groups
        else order.distinct().mapNotNull { n -> all.groups.firstOrNull { it.name == n } } + all.groups.filter { it.name !in order }
        return all.copy(groups = sorted).tidy()
    }

    /** Puts a session into [group], before [before] or else at its end. */
    fun place(url: String, group: String, before: String? = null): SessionBook {
        if (url == before) return this
        val link = all.firstOrNull { it.url == url } ?: return this
        return without(url).into(group) { list ->
            val at = list.indexOfFirst { it.url == before }
            if (at < 0) list + link else list.toMutableList().apply { add(at, link) }
        }.tidy().let { if (isWaiting(url)) it else it.copy(sorted = it.sorted + url) }
    }

    fun move(url: String, group: String): SessionBook = place(url, group)

    fun move(urls: Collection<String>, group: String): SessionBook = urls.fold(this) { book, url -> book.place(url, group) }

    fun toTop(url: String): SessionBook {
        val group = groups.firstOrNull { g -> g.sessions.any { it.url == url } } ?: return this
        return place(url, group.name, group.sessions.first().url)
    }

    /** One place up (-1) or down (+1) inside its group. */
    fun shift(url: String, by: Int): SessionBook = copy(groups = groups.map { g ->
        g.copy(sessions = g.sessions.moved(g.sessions.indexOfFirst { it.url == url }, by))
    })

    fun rename(url: String, name: String): SessionBook = edit(url, name, url)

    /** Another name, another address or both. An address that is here already changes nothing. */
    fun edit(url: String, name: String, newUrl: String): SessionBook {
        if (newUrl != url && all.any { it.url == newUrl }) return this
        fun Set<String>.follow() = if (url in this) this - url + newUrl else this
        return copy(
            groups = groups.map { g -> g.copy(sessions = g.sessions.map { if (it.url == url) ChannelLink(name, newUrl) else it }) },
            pinned = pinned.follow(), hidden = hidden.follow(), removed = removed - newUrl,
        )
    }

    /** A session typed by hand; one that is here already moves to [group]. */
    fun add(link: ChannelLink, group: String): SessionBook =
        copy(removed = removed - link.url).without(link.url).into(group) { listOf(link) + it }.tidy()

    fun pin(url: String): SessionBook = copy(pinned = pinned.flip(url))

    fun hide(url: String): SessionBook = copy(hidden = hidden.flip(url))

    fun pinGroup(name: String): SessionBook = group(name) { it.copy(pinned = !it.pinned) }

    fun hideGroup(name: String): SessionBook = group(name) { it.copy(hidden = !it.hidden) }

    fun color(name: String, color: Int): SessionBook = group(name) { it.copy(color = color) }

    fun sort(name: String): SessionBook = group(name) { g -> g.copy(sessions = g.sessions.sortedBy { key(it.name) }) }

    fun closeAll(closed: Boolean): SessionBook = copy(groups = groups.map { it.copy(closed = closed) })

    /** Takes a session off the list. It stays in Claude. */
    fun remove(url: String): SessionBook =
        without(url).copy(removed = if (isWaiting(url)) removed else removed + url, pinned = pinned - url, hidden = hidden - url).tidy()

    fun addGroup(name: String): SessionBook =
        if (name.isBlank() || groups.any { it.name == name }) this else copy(groups = groups + SessionGroup(name, emptyList()))

    fun renameGroup(old: String, new: String): SessionBook =
        if (new.isBlank() || groups.any { it.name == new }) this
        else group(old) { it.copy(name = new) }

    /** Its sessions aren't lost: they go to the unsorted ones. */
    fun removeGroup(name: String): SessionBook {
        val sessions = groups.firstOrNull { it.name == name }?.sessions ?: return this
        val rest = copy(groups = groups.filter { it.name != name })
        return if (sessions.isEmpty()) rest else if (name == UNSORTED) this else rest.into(UNSORTED) { it + sessions }
    }

    fun shiftGroup(name: String, by: Int): SessionBook =
        copy(groups = groups.moved(groups.indexOfFirst { it.name == name }, by))

    /** Puts a group in the place of another one, which makes room for it. */
    fun placeGroup(name: String, at: String): SessionBook {
        val from = groups.indexOfFirst { it.name == name }
        val to = groups.indexOfFirst { it.name == at }
        return if (from < 0 || to < 0) this else copy(groups = groups.moved(from, to - from))
    }

    fun toggle(name: String): SessionBook = group(name) { it.copy(closed = !it.closed) }

    private fun group(name: String, change: (SessionGroup) -> SessionGroup) =
        copy(groups = groups.map { if (it.name == name) change(it) else it })

    private fun Set<String>.flip(url: String) = if (url in this) this - url else this + url

    private fun without(url: String) =
        copy(groups = groups.map { g -> g.copy(sessions = g.sessions.filter { it.url != url }) })

    private fun into(group: String, change: (List<ChannelLink>) -> List<ChannelLink>): SessionBook =
        if (groups.any { it.name == group }) {
            copy(groups = groups.map { if (it.name == group) it.copy(sessions = change(it.sessions)) else it })
        } else copy(groups = groups + SessionGroup(group, change(emptyList()), closed = group == ARCHIVED))

    /** The unsorted group is only there while something is in it. */
    private fun tidy() = copy(groups = groups.filter { it.name !in OWN_GROUPS || it.sessions.isNotEmpty() })

    /** The whole list as text that [parse] reads back. */
    fun toText(): String = groups.joinToString("\n") { g ->
        (listOf("# ${g.name}") + g.sessions.map { if (isWaiting(it.url)) it.name else "${it.name} | ${it.url}" }).joinToString("\n")
    }

    fun toJson(): String = JSONObject()
        .put("removed", JSONArray(removed.toList()))
        .put("pinned", JSONArray(pinned.toList()))
        .put("hidden", JSONArray(hidden.toList()))
        .put("realNames", JSONObject(realNames))
        .put("sorted", JSONArray(sorted.toList()))
        .put("groups", JSONArray().apply {
            groups.forEach { g ->
                put(
                    JSONObject().put("name", g.name).put("closed", g.closed).put("color", g.color ?: -1)
                        .put("pinned", g.pinned).put("hidden", g.hidden)
                        .put("sessions", JSONArray().apply { g.sessions.forEach { put(JSONArray(listOf(it.name, it.url))) } })
                )
            }
        })
        .toString()

    class Pasted(val groups: List<SessionGroup>, /** 1-based numbers of the lines that didn't fit. */ val badLines: List<Int>)

    companion object {
        const val UNSORTED = "Not in a group"
        const val ARCHIVED = "Archived"

        /** The app makes and drops these by itself. */
        private val OWN_GROUPS = setOf(UNSORTED, ARCHIVED)
        const val COLORS = 8
        private const val WAIT = "wait:"

        fun isWaiting(url: String): Boolean = url.startsWith(WAIT)

        fun waitingFor(name: String): String = WAIT + key(name)

        /** A name without case, signs and emoji, to tell whether two are the same. */
        internal fun key(name: String): String =
            name.lowercase().replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim().ifEmpty { name }

        fun addressIn(text: String): String? = ADDRESS.find(text)?.value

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
                        g.optInt("color", -1).takeIf { it in 0 until COLORS },
                        g.optBoolean("pinned"),
                        g.optBoolean("hidden"),
                    )
                },
                removed = removed.strings(),
                pinned = o.optJSONArray("pinned").strings(),
                hidden = o.optJSONArray("hidden").strings(),
                realNames = o.optJSONObject("realNames")?.let { m -> m.keys().asSequence().associateWith { m.getString(it) } }.orEmpty(),
                sorted = o.optJSONArray("sorted").strings(),
            )
        } catch (_: Exception) {
            SessionBook()
        }

        private fun JSONArray?.strings(): Set<String> =
            if (this == null) emptySet() else (0 until length()).map { getString(it) }.toSet()

        /** A pasted list, or a backup file of the My Sessions app. */
        fun read(text: String): Pasted = fromMySessions(text)?.let { Pasted(it, emptyList()) } ?: parse(text)

        /** The groups, colors and sessions of a My Sessions backup; null when [text] is something else. */
        internal fun fromMySessions(text: String): List<SessionGroup>? = try {
            val o = JSONObject(text)
            val groups = o.getJSONArray("groups")
            val sessions = o.getJSONArray("sessions").let { list -> (0 until list.length()).map { list.getJSONObject(it) } }
            (0 until groups.length()).map { groups.getJSONObject(it) }.map { g ->
                SessionGroup(
                    ChannelLinks.cleanName(g.getString("name")),
                    sessions.filter { it.optString("group") == g.getString("id") }.mapNotNull { s ->
                        val name = ChannelLinks.cleanName(s.getString("name"))
                        if (name.isEmpty()) null else ChannelLink(name, addressIn(s.optString("url")) ?: waitingFor(name))
                    }.distinctBy { it.url },
                    color = Math.floorMod(g.optInt("color"), COLORS),
                )
            }.filter { it.name.isNotEmpty() }
        } catch (_: org.json.JSONException) {
            null
        }

        /**
         * Lines "Name | https://claude.ai/…", or a name alone for a session whose link comes later. A
         * line "# Name" starts a group, which may stay empty.
         */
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
                    name.isEmpty() || address == null && (group == UNSORTED || "://" in line || '|' in line) -> bad += i + 1
                    address == null -> groups.getOrPut(group) { mutableListOf() } += ChannelLink(name, waitingFor(name))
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
