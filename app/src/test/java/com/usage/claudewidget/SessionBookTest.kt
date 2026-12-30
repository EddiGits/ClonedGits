package com.usage.claudewidget

import com.usage.claudewidget.data.ChannelLink
import com.usage.claudewidget.data.SessionBook
import com.usage.claudewidget.data.SessionBook.Companion.UNSORTED
import com.usage.claudewidget.data.SessionGroup
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionBookTest {
    private fun s(name: String) = ChannelLink(name, "https://claude.ai/code/session_Example$name")
    private val book = SessionBook(listOf(SessionGroup("Work", listOf(s("A"), s("B"))), SessionGroup("Home", listOf(s("C")))))
    private fun SessionBook.shape() = groups.map { g -> g.name to g.sessions.joinToString("") { it.name } }

    @Test fun foundSessionsComeInUnsortedOnce() {
        val found = book.withFound(listOf(s("B"), s("D"), s("D")))
        assertEquals(listOf("Work" to "AB", "Home" to "C", UNSORTED to "D"), found.shape())
        assertEquals(found.groups, found.withFound(listOf(s("D"), s("A"))).groups)
    }

    @Test fun deletedSessionsStayAway() {
        val less = book.remove(s("A").url)
        assertEquals(listOf("Work" to "B", "Home" to "C"), less.shape())
        assertEquals(less, less.withFound(listOf(s("A"))))
        // Pasting one again is a clear wish to have it back.
        assertEquals("CA", less.withPasted(listOf(SessionGroup("Home", listOf(s("A"))))).groups[1].sessions.joinToString("") { it.name })
    }

    @Test fun movesAndOrders() {
        assertEquals(listOf("Work" to "B", "Home" to "CA"), book.move(s("A").url, "Home").shape())
        assertEquals(listOf("Work" to "BA", "Home" to "C"), book.shift(s("A").url, 1).shape())
        assertEquals(book, book.shift(s("A").url, -1))
        assertEquals(listOf("Home" to "C", "Work" to "AB"), book.shiftGroup("Home", -1).shape())
        val sorted = SessionBook().withFound(listOf(s("X"))).addGroup("New").move(s("X").url, "New")
        assertEquals(listOf("New" to "X"), sorted.shape())
    }

    @Test fun deletingAGroupKeepsItsSessions() {
        assertEquals(listOf("Home" to "C", UNSORTED to "AB"), book.removeGroup("Work").shape())
        assertEquals(book, book.renameGroup("Work", "Home"))
        assertEquals("Job", book.renameGroup("Work", "Job").groups[0].name)
        assertEquals(book, book.addGroup("Work").addGroup(" "))
    }

    @Test fun searchLooksInNamesAndGroups() {
        val b = SessionBook(listOf(SessionGroup("Android", listOf(ChannelLink("Bible app", "u1"), ChannelLink("Battery App", "u2"))), SessionGroup("Work", listOf(ChannelLink("App server", "u3")))))
        fun found(q: String) = b.search(q).map { it.second.url }
        assertEquals(listOf("u1", "u2", "u3"), found("APP"))
        assertEquals(listOf("u2"), found("android  batt"))
        assertEquals(emptyList<String>(), found("nothing"))
    }

    @Test fun survivesStorage() {
        val b = book.remove(s("A").url).toggle("Home").rename(s("B").url, "\uD83D\uDE80 \"B\"")
        assertEquals(b, SessionBook.fromJson(b.toJson()))
        assertEquals(SessionBook(), SessionBook.fromJson(null))
        assertEquals(SessionBook(), SessionBook.fromJson("junk"))
    }

    @Test fun readsAPastedList() {
        val p = SessionBook.parse("One | ${s("A").url}\n\n# Work\n- Two: ${s("B").url}\nThree ${s("C").url}\nno link | here\n${s("D").url}")
        assertEquals(listOf(UNSORTED, "Work"), p.groups.map { it.name })
        assertEquals(listOf("One", "Two", "Three"), p.groups.flatMap { g -> g.sessions.map { it.name } })
        assertEquals(listOf(6, 7), p.badLines)
        // A group can wait for its sessions, and other claude.ai pages can be bookmarked too.
        val more = SessionBook().withPasted(SessionBook.parse("# Later\n# Notes\nLinks | https://claude.ai/artifact/Example1").groups)
        assertEquals(listOf("Later" to "", "Notes" to "Links"), more.shape())
    }

    @Test fun takesClaudesGroupsOnce() {
        val found = SessionBook().withFound(listOf(s("A"), s("B"), s("C"), s("D"), s("E")))
        val claude = listOf("Home" to listOf(s("B").url, s("A").url), "Work" to listOf(s("C").url, s("X").url))
        val b = found.withClaudeGroups(claude)
        assertEquals(listOf("Home" to "BA", "Work" to "C", UNSORTED to "DE"), b.shown().map { g -> g.name to g.sessions.joinToString("") { it.name } })
        assertEquals("a second look changes nothing", b, b.withClaudeGroups(claude))
        assertEquals(b, SessionBook.fromJson(b.toJson()))
        // What the user moves stays, also when it is out of all groups.
        val moved = b.move(s("A").url, "Work").move(s("B").url, UNSORTED)
        assertEquals(moved, moved.withClaudeGroups(claude))
        // A session that is new in a group goes where the user has the others of it.
        val renamed = b.renameGroup("Home", "Family").withClaudeGroups(listOf("Home" to listOf(s("D").url, s("B").url, s("A").url)))
        assertEquals("BAD", renamed.groups.first { it.name == "Family" }.sessions.joinToString("") { it.name })
        assertEquals(false, renamed.groups.any { it.name == "Home" })
        // The user's own groups are left as they are.
        assertEquals(book, book.withClaudeGroups(listOf("Other" to listOf(s("A").url))))
        assertEquals(found, found.withClaudeGroups(emptyList()))
    }

    @Test fun aNameWaitsForItsLink() {
        val b = SessionBook().withPasted(SessionBook.parse("# Work\nMail sorter\nTimer").groups)
        assertEquals(2, b.waitingCount)
        val found = b.withFound(listOf(ChannelLink("\uD83D\uDCE8 Mail-Sorter", "https://claude.ai/code/session_Example1")))
        assertEquals(1, found.waitingCount)
        assertEquals(ChannelLink("Mail sorter", "https://claude.ai/code/session_Example1"), found.groups.single().sessions[0])
        // A link typed for it keeps its place, and one that is taken changes nothing.
        val timer = found.groups[0].sessions[1].url
        assertEquals(s("T").url, found.edit(timer, "Timer", s("T").url).groups[0].sessions[1].url)
        assertEquals(found, found.edit(timer, "Timer", "https://claude.ai/code/session_Example1"))
        // Off the list, a waiting name leaves nothing behind.
        assertEquals(emptySet<String>(), found.remove(timer).removed)
    }

    @Test fun aPastedListSortsWhatIsHere() {
        val sorted = book.withFound(listOf(s("D"))).withPasted(SessionBook.parse("# Home\nB\nD\n# Work\nC").groups)
        assertEquals(listOf("Home" to "BD", "Work" to "AC"), sorted.shape())
        assertEquals(0, sorted.waitingCount)
        assertEquals("a second paste changes nothing", sorted.shape(), sorted.withPasted(SessionBook.parse("# Home\nB\nD\n# Work\nC").groups).shape().map { it })
    }

    @Test fun keepsTheUsersNamesAndFollowsTheOthers() {
        val b = book.withFound(listOf(s("A"), s("B"))).rename(s("A").url, "Mine")
        val later = b.withFound(listOf(ChannelLink("A2", s("A").url), ChannelLink("B2", s("B").url)))
        assertEquals(listOf("Mine", "B2"), later.groups[0].sessions.map { it.name })
        assertEquals("A2", later.otherName(later.groups[0].sessions[0]))
        assertEquals(null, later.otherName(later.groups[0].sessions[1]))
        assertEquals(listOf(s("A").url), later.search("a2").map { it.second.url })
    }

    @Test fun placesSessionsAndGroups() {
        assertEquals(listOf("Work" to "A", "Home" to "BC"), book.place(s("B").url, "Home", s("C").url).shape())
        assertEquals(listOf("Work" to "BA", "Home" to "C"), book.place(s("B").url, "Work", s("A").url).shape())
        assertEquals(book, book.place(s("B").url, "Work", s("B").url))
        assertEquals(listOf("Work" to "", "Home" to "CAB"), book.move(listOf(s("A").url, s("B").url), "Home").shape())
        val three = book.addGroup("New")
        assertEquals(listOf("Home", "New", "Work"), three.placeGroup("Work", "New").groups.map { it.name })
        assertEquals(listOf("New", "Work", "Home"), three.placeGroup("New", "Work").groups.map { it.name })
        assertEquals(book, book.placeGroup("Work", "Nowhere"))
    }

    @Test fun showsPinnedFirstAndHidesWhatIsHidden() {
        val b = book.addGroup("New").move(s("C").url, SessionBook.ARCHIVED).pin(s("B").url).pinGroup("New").hide(s("A").url)
        assertEquals(listOf("New", "Work", "Home", SessionBook.ARCHIVED), b.shown().map { it.name })
        assertEquals("B", b.shown()[1].sessions.joinToString("") { it.name })
        assertEquals("BA", b.shown(withHidden = true)[1].sessions.joinToString("") { it.name })
        assertEquals(true, b.groups.last().closed)
        assertEquals(1, b.hiddenCount)
        assertEquals(b, SessionBook.fromJson(b.color("New", 3).color("New", 3).toJson()).let { r -> r.copy(groups = r.groups.map { it.copy(color = null) }) })
    }

    @Test fun readsItsOwnTextAndAMySessionsBackup() {
        val b = book.withPasted(SessionBook.parse("# Home\nWaits").groups)
        assertEquals(b.shape(), SessionBook().withPasted(SessionBook.read(b.toText()).groups).shape())
        val backup = """{"groups":[{"id":"g1","name":"Work","color":2},{"id":"g2","name":"Empty","color":9}],
            "sessions":[{"id":"1","name":"One","url":"${s("A").url}","group":"g1"},{"id":"2","name":"Two","url":"","group":"g1"}]}"""
        val read = SessionBook.read(backup)
        assertEquals(listOf("Work" to 2, "Empty" to 1), read.groups.map { it.name to it.color })
        assertEquals(1, SessionBook().withPasted(read.groups).waitingCount)
        assertEquals(emptyList<SessionGroup>(), SessionBook.read("").groups)
    }
}
