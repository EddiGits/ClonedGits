package com.usage.claudewidget

import com.usage.claudewidget.alert.PopupKey
import com.usage.claudewidget.alert.Popups
import com.usage.claudewidget.alert.Reminder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PopupsTest {
    // Made up, and encrypted the way popup-sender/worker.js does it.
    private val key = "BwcHBwcHBwcHBwcHBwcHBwcHBwcHBwcHBwcHBwcHBwc"
    private val hidden = "AQEBAQEBAQEBAQEBOJFtHuNF_-PDF8TtdeTP9WylFKd5upvlhlyRjbH8VGULRNGAhQ3qNGB4_zKXF0wviepUIm6O8o6wgd6uPcCAjaLnPgJwuNrayRq_GfRsg36Y" +
        "UeJSBP-QC08-I3uC08HlDSdihB7MJISwzT2OEyR5RdW5qt7XLbhmKfsZk5Ej-UQeKLbQZPfV"

    @Test fun opensWhatTheSenderMade() {
        assertEquals("popup-dacadfa9801317caec37250285aa4a2431226afb", PopupKey.topic(key))
        assertEquals(
            Reminder("note 1798700000000", "Build finished", "All tests passed", 1_798_700_000_000L, Reminder.Kind.DONE, "https://claude.ai/code/x"),
            Popups.read(key, hidden),
        )
    }

    @Test fun eachKindHasItsWord() {
        assertEquals(
            listOf("Done", "Waiting for you", "Needs your answer", "Note", "Note"),
            listOf("done", "waiting", "question", "note", "something new").map { Popups.kind(it).label },
        )
    }

    @Test fun aMessageFromAnyoneElseOpensNothing() {
        assertNull(Popups.read(PopupKey.make(), hidden))
        assertNull(Popups.read(key, hidden.replaceRange(40, 41, if (hidden[40] == 'A') "B" else "A")))
        assertNull(Popups.read(key, "hello"))
        assertNull(Popups.read(key, ""))
    }

    @Test fun eachPhoneMakesItsOwnKey() {
        assertEquals(43, PopupKey.make().length)
        assertNotEquals(PopupKey.make(), PopupKey.make())
    }

    @Test fun takesTheAddressHoweverItIsTyped() {
        listOf("sender.example.workers.dev", " https://Sender.example.workers.dev/ ", "sender.example.workers.dev/mcp").forEach {
            assertEquals("https://sender.example.workers.dev", Popups.homeOf(it))
        }
        listOf("", "sender", "http://sender.example.dev", "a b.dev", "user@sender.example.dev").forEach { assertNull(it, Popups.homeOf(it)) }
    }

    @Test fun onlyTheNeededPartsOfTheKeyFileLeaveThePhone() {
        val file = """{"type":"service_account","project_id":"p","private_key_id":"i","private_key":"k","client_email":"e","client_id":"c"}"""
        assertEquals(setOf("client_email", "private_key", "project_id"), Popups.keyFile(file)!!.keys().asSequence().toSet())
        assertNull(Popups.keyFile("""{"type":"authorized_user"}"""))
        assertNull(Popups.keyFile("no"))
    }
}
