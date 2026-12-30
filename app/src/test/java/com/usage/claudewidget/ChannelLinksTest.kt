package com.usage.claudewidget

import com.usage.claudewidget.data.ChannelLink
import com.usage.claudewidget.data.ChannelLinks
import com.usage.claudewidget.data.ClaudeGroups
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

    @Test fun readsTheGroupsOfThePage() {
        val found = ClaudeGroups.fromPage(JSONArray("""[[["Home",["session_Aa1","session_Aa1","x\"y"]],["Empty",[]],["",["session_Bb2"]]],"settings 200, lists 2\u00e9"]"""))
        assertEquals(listOf("Home" to listOf("https://claude.ai/code/session_Aa1")), found.groups)
        assertEquals("settings 200, lists 2", found.detail)
        assertEquals(ClaudeGroups.NONE, ClaudeGroups.fromPage(null))
        assertEquals(ClaudeGroups.NONE, ClaudeGroups.fromPage(JSONArray("[1]")))
        // Nothing but an id goes into the page.
        assertEquals("(window.__aiGroups && window.__aiGroups.look('ab-1x'))", ClaudeGroups.look("ab-1'\");x"))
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

    @Test fun foundListIsNotCutToTheLimit() {
        val many = List(60) { ChannelLink("c$it", "https://claude.ai/messages/chan_x$it") }
        assertEquals(many, ChannelLinks.parse(ChannelLinks.format(many), Int.MAX_VALUE).links)
        assertEquals(ChannelLinks.MAX, ChannelLinks.parse(ChannelLinks.format(many)).links.size)
    }

    private val c = "https://claude.ai/messages/chan_Example3"
    private val three = listOf(ChannelLink("A", a), ChannelLink("B", b), ChannelLink("C", c))
    private fun names(links: List<ChannelLink>) = links.joinToString("") { it.name }

    @Test fun aChannelMovesToAnyPlace() {
        assertEquals("BCA", names(ChannelLinks.move(three, a, 2)))
        assertEquals("CAB", names(ChannelLinks.move(three, c, 0)))
        assertEquals("ACB", names(ChannelLinks.move(three, b, 2)))
        assertEquals("BCA", names(ChannelLinks.move(three, a, 99)))
        assertEquals("ABC", names(ChannelLinks.move(three, a, -1)))
        assertEquals("ABC", names(ChannelLinks.move(three, "gone", 0)))
    }

    @Test fun theOrderHoldsForChannelsOnAndOffTheWidget() {
        val order = ChannelLinks.move(three, c, 0).map { it.url }
        assertEquals("CAB", names(ChannelLinks.arrange(three, order)))
        // Only two are on the widget; they keep that same order, with their own names.
        assertEquals(listOf(ChannelLink("mine", c), ChannelLink("B", b)), ChannelLinks.arrange(listOf(ChannelLink("B", b), ChannelLink("mine", c)), order))
        // Nothing ordered yet, and a channel that was found later.
        assertEquals("ABC", names(ChannelLinks.arrange(three, emptyList())))
        assertEquals("CAB", names(ChannelLinks.arrange(three, listOf(c, a))))
    }

    @Test fun aDraggedRowLandsPastTheOnesItHalfCovers() {
        val rows = listOf(100, 100, 40, 100)
        assertEquals(0, ChannelLinks.dropPlace(rows, 0, 0f))
        assertEquals(0, ChannelLinks.dropPlace(rows, 0, 50f))
        assertEquals(1, ChannelLinks.dropPlace(rows, 0, 51f))
        assertEquals(2, ChannelLinks.dropPlace(rows, 0, 121f))
        assertEquals(3, ChannelLinks.dropPlace(rows, 0, 9_000f))
        assertEquals(2, ChannelLinks.dropPlace(rows, 3, -21f))
        assertEquals(0, ChannelLinks.dropPlace(rows, 3, -9_000f))
    }
}
