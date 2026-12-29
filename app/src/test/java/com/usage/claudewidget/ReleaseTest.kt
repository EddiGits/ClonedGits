package com.usage.claudewidget

import com.usage.claudewidget.update.Release
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseTest {
    private val sha = "a85a7f4b73c06157f766ec61a25f653190f0fc95"
    private fun ref(name: String, sha: String = this.sha) =
        """{"ref":"refs/heads/apk-ai-usage-$name","object":{"sha":"$sha","type":"commit"}}"""

    @Test fun newestBranchWins() {
        val r = Release.newest("[${ref("1.9")},${ref("1.10")},${ref("1.4")}]")!!
        assertEquals("1.10", r.version)
        assertEquals("https://raw.githubusercontent.com/EddiGits/ClonedGits/$sha/release/AI-Usage-1.10.apk", r.url)
    }

    @Test fun oddBranchesAreLeftOut() {
        assertNull(Release.newest("[]"))
        assertNull(Release.newest("[${ref("test")},${ref("9.9-beta")},${ref("9.9/../x")},${ref("9.9", "junk")},{}]"))
    }

    @Test fun onlyNewerVersionsAreOffered() {
        val r = Release("1.5", sha)
        assertTrue(r.isNewerThan("1.4"))
        assertTrue(r.isNewerThan("1.4.9"))
        assertFalse(r.isNewerThan("1.5"))
        assertFalse(r.isNewerThan("1.5.0"))
        assertFalse(r.isNewerThan("1.10"))
    }

    @Test fun survivesStorage() {
        val r = Release("1.6", sha)
        assertEquals(r, Release.fromText(r.toString()))
        assertNull(Release.fromText(null))
        assertNull(Release.fromText("1.6"))
    }
}
