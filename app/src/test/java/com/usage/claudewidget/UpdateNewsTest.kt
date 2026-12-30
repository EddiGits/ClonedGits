package com.usage.claudewidget

import com.usage.claudewidget.update.Offer
import com.usage.claudewidget.update.UpdateNews
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UpdateNewsTest {
    private fun offer(id: String, version: String) = Offer(id, id, version, "1.0", "")

    /** Once per version: "Later" keeps it away until there is a newer one. */
    @Test fun eachVersionComesUpOnce() {
        val offers = listOf(offer("a", "1.1"), offer("b", "2.0"), offer("c", "3.0"))
        fun due(hidden: Set<String>, vararg shown: Pair<String, String>) = UpdateNews.due(offers, hidden, mapOf(*shown)).map { it.packageName }
        assertEquals(listOf("a", "b", "c"), due(emptySet()))
        assertEquals(listOf("b", "c"), due(emptySet(), "a" to "1.1"))
        assertEquals("a newer one than the one put off", listOf("a", "c"), due(emptySet(), "a" to "1.0", "b" to "2.0"))
        assertEquals("one taken off the list", listOf("a", "b"), due(setOf("c")))
    }

    @Test fun whatIsNewStandsBesideTheInstallFile() {
        assertEquals(
            "https://raw.githubusercontent.com/o/r/abc/release/whats-new.txt",
            UpdateNews.notesUrl("https://raw.githubusercontent.com/o/r/abc/release/AI-Usage-1.22.apk"),
        )
        assertEquals(
            "https://api.github.com/repos/o/r/contents/release/whats-new.txt?ref=abc",
            UpdateNews.notesUrl("https://api.github.com/repos/o/r/contents/release/app.apk?ref=abc"),
        )
    }

    @Test fun onlyTheLinesOfThatVersionCount() {
        assertEquals(listOf("One", "Two"), UpdateNews.linesOf("1.22\r\n\n- One\n Two \n", "1.22"))
        assertEquals("left from the version before", emptyList<String>(), UpdateNews.linesOf("1.21\nOne", "1.22"))
        assertEquals(emptyList<String>(), UpdateNews.linesOf("1.22", "1.22"))
        assertEquals(emptyList<String>(), UpdateNews.linesOf("", "1.22"))
        assertEquals(3, UpdateNews.linesOf("1.22\n" + "x\n".repeat(9), "1.22").size)
    }

    /** So that no version goes out with the words of the one before. */
    @Test fun thisVersionSaysWhatIsNew() {
        val version = Regex("versionName = \"([^\"]+)\"").find(File("build.gradle.kts").readText())!!.groupValues[1]
        val lines = UpdateNews.linesOf(File("../release/whats-new.txt").readText(), version)
        assertTrue("release/whats-new.txt says nothing about $version", lines.isNotEmpty())
    }
}
