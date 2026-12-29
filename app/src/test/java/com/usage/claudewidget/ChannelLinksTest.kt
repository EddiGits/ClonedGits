package com.usage.claudewidget

import com.usage.claudewidget.data.ChannelLink
import com.usage.claudewidget.data.ChannelLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.json.JSONArray
import org.junit.Test

class ChannelLinksTest {
    private val a = "https://claude.ai/messages/chan_Example1"
    private val b = "https://claude.ai/messages/chan_Example2"

    @Test fun readsNameAndAddress() {
        val p = ChannelLinks.parse("Home | $a\n\n my-work | $b \n")
        assertEquals(listOf(ChannelLink("Home", a), ChannelLink("my-work", b)), p.links)
        assertTrue(p.badLines.isEmpty())
    }

    @Test fun toleratesHowListsGetPasted() {
        val p = ChannelLinks.parse("- Home: $a\r\n2. [my work]($b)\nDocs\t$a")
        assertEquals(listOf("Home", "my work", "Docs"), p.links.map { it.name })
        assertEquals(listOf(a, b, a), p.links.map { it.url })
    }

    @Test fun refusesOtherAddressesAndNamelessLines() {
        val p = ChannelLinks.parse(
            "Bad | https://example.com/messages/x\nFake | https://claude.ai.example.com/messages/x\n$a\nHome | $a\nJust text",
        )
        assertEquals(listOf(ChannelLink("Home", a)), p.links)
        assertEquals(listOf(1, 2, 3, 5), p.badLines)
    }

    @Test fun survivesStorage() {
        val links = ChannelLinks.parse("Home | $a\nWork | $b").links
        assertEquals(links, ChannelLinks.parse(ChannelLinks.format(links)).links)
    }

    @Test fun readsSessionsTheSameWay() {
        val links = ChannelLinks.fromPage(JSONArray("""[["session_Aa1","Fix it"],["chan_Bb2","No"]]"""), "code", "session_")
        assertEquals(listOf(ChannelLink("Fix it", "https://claude.ai/code/session_Aa1")), links)
    }

    @Test fun namesFitTheirButton() {
        // Five channels on a phone, then twelve on a narrow widget.
        val phone = ChannelLinks.cellWidth(268f, 5)
        assertEquals("Home", ChannelLinks.fit("Home", phone))
        assertEquals("Proj…", ChannelLinks.fit("Projects", phone))
        assertEquals("P", ChannelLinks.fit("Projects", ChannelLinks.cellWidth(148f, 12)))
        assertEquals("Projects", ChannelLinks.fit("Projects", ChannelLinks.cellWidth(268f, 2)))
        assertEquals("🏠", ChannelLinks.fit("🏠", 12f))
        assertEquals("H", ChannelLinks.fit("H", 12f))
    }

    @Test fun lettersKeepEmojiWhole() {
        assertEquals(listOf("🏠"), ChannelLinks.letters("🏠"))
        assertEquals(listOf("a", "❤️"), ChannelLinks.letters("a❤️"))
        assertEquals("🏠".repeat(40), ChannelLinks.cleanName("🏠".repeat(50)))
        assertEquals("", ChannelLinks.cleanName(" | "))
        assertEquals("a b", ChannelLinks.cleanName("a|b\n"))
    }

    @Test fun emojiNamesSurviveStorage() {
        val links = listOf(ChannelLink("🏠", a), ChannelLink("P", b))
        assertEquals(links, ChannelLinks.parse(ChannelLinks.format(links)).links)
    }

    @Test fun namesOfSwitchedOffChannelsStay() {
        val found = listOf(ChannelLink("long name", a), ChannelLink("other", b))
        assertEquals(
            listOf(ChannelLink("other", b), ChannelLink("H", a)),
            ChannelLinks.offer(listOf(ChannelLink("other", b)), listOf(ChannelLink("H", a)), found),
        )
    }

    @Test fun readsWhatThePageShowed() {
        val links = ChannelLinks.fromPage(
            JSONArray("""[["chan_Aa1","Home"],["chan_Aa1","Home again"],["chan_Bb2"," my | \n work "],["chan_Cc3",""],["other","X"],"junk"]"""),
        )
        assertEquals(listOf("Home", "my work"), links.map { it.name })
        assertEquals("https://claude.ai/messages/chan_Aa1", links[0].url)
        assertEquals(links, ChannelLinks.parse(ChannelLinks.format(links)).links)
    }

    @Test fun savedNamesWinOverFoundOnes() {
        val saved = listOf(ChannelLink("Short", a))
        val found = listOf(ChannelLink("other", b), ChannelLink("a very long name", a))
        assertEquals(listOf(ChannelLink("Short", a), ChannelLink("other", b)), ChannelLinks.offer(saved, found))
    }

    @Test fun foundListIsNotCutToTheWidgetsLimit() {
        val many = List(30) { ChannelLink("c$it", "https://claude.ai/messages/chan_x$it") }
        assertEquals(many, ChannelLinks.parse(ChannelLinks.format(many), Int.MAX_VALUE).links)
        assertEquals(12, ChannelLinks.parse(ChannelLinks.format(many)).links.size)
    }
}
