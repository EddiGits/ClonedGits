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
        assertEquals(found, found.withFound(listOf(s("D"), s("A"))))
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
        val p = SessionBook.parse("One | ${s("A").url}\n\n# Work\n- Two: ${s("B").url}\nThree ${s("C").url}\nno link\n${s("D").url}")
        assertEquals(listOf(UNSORTED, "Work"), p.groups.map { it.name })
        assertEquals(listOf("One", "Two", "Three"), p.groups.flatMap { g -> g.sessions.map { it.name } })
        assertEquals(listOf(6, 7), p.badLines)
        // A group can wait for its sessions, and other claude.ai pages can be bookmarked too.
        val more = SessionBook().withPasted(SessionBook.parse("# Later\n# Notes\nLinks | https://claude.ai/artifact/Example1").groups)
        assertEquals(listOf("Later" to "", "Notes" to "Links"), more.shape())
    }
}
