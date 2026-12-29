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

    @Test fun wrapsIntoRowsInOrder() {
        val links = listOf("Home", "Projects", "Research", "Website", "Budget").map { ChannelLink(it, a) }
        val rows = ChannelLinks.rows(links, 316f)
        assertEquals(links, rows.flatten())
        assertEquals(2, rows.size)
        assertEquals(listOf(5), ChannelLinks.rows(List(5) { ChannelLink("Go", a) }, 316f).map { it.size })
        assertTrue(ChannelLinks.rows(emptyList(), 316f).isEmpty())
        // A name wider than the widget still gets its own row.
        assertEquals(2, ChannelLinks.rows(List(2) { ChannelLink("x".repeat(40), a) }, 100f).size)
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
