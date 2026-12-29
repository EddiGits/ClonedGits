package com.usage.claudewidget

import com.usage.claudewidget.update.AppRelease
import com.usage.claudewidget.update.GitHubKey
import com.usage.claudewidget.update.MyApp
import com.usage.claudewidget.update.MyApps
import com.usage.claudewidget.update.Offer
import com.usage.claudewidget.update.Release
import com.usage.claudewidget.update.Updates
import com.usage.claudewidget.update.updateText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseTest {
    private val sha = "a85a7f4b73c06157f766ec61a25f653190f0fc95"
    /** As git lists the branches of a repository. */
    private fun list(vararg branches: String) =
        "001e# service=git-upload-pack\n0000" + "0175$sha HEAD\u0000multi_ack symref=HEAD:refs/heads/main agent=git/github\n" +
            branches.joinToString("") { "0048$sha refs/heads/$it\n" } + "0000"

    @Test fun newestBranchWins() {
        val r = Release.newest(list("ai-usage-widget", "apk-ai-usage-1.10", "apk-ai-usage-1.4", "apk-ai-usage-1.9", "main"))!!
        assertEquals("1.10", r.version)
        assertEquals("https://raw.githubusercontent.com/EddiGits/ClonedGits/$sha/release/AI-Usage-1.10.apk", r.url)
    }

    @Test fun oddBranchesAreLeftOut() {
        assertNull(Release.newest(""))
        assertNull(Release.newest(list("main", "apk-ai-usage-test", "apk-ai-usage-9.9-beta", "apk-ai-usage-9.9/../x", "x/apk-ai-usage-9.9")))
        assertNull(Release.newest("0048junk refs/heads/apk-ai-usage-9.9\n"))
    }

    @Test fun everyRefreshLooks() {
        val now = 1_798_530_000_000L
        assertTrue(Updates.isDue(0L, now, asked = false))
        assertTrue(Updates.isDue(now - 15 * 60_000L, now, asked = false))
        assertTrue(Updates.isDue(now - 2 * 60_000L, now, asked = false))
        assertFalse(Updates.isDue(now - 5_000L, now, asked = false))
        assertTrue(Updates.isDue(now + 3_600_000L, now, asked = false)) // the phone's clock was set back
        assertTrue(Updates.isDue(now - 5_000L, now, asked = true)) // a refresh button always looks
    }

    @Test fun onlyNewerVersionsAreOffered() {
        val r = Release("1.5", sha)
        assertTrue(r.isNewerThan("1.4"))
        assertTrue(r.isNewerThan("1.4.9"))
        assertFalse(r.isNewerThan("1.5"))
        assertFalse(r.isNewerThan("1.5.0"))
        assertFalse(r.isNewerThan("1.10"))
    }

    @Test fun otherAppsAreReadFromTheSameList() {
        val found = AppRelease.newest(
            list(
                "apk/com.example.notes/1.9-9", "apk/com.example.notes/1.10-10", "apk/com.example.recipes/2.0.1-7",
                "apk-ai-usage-1.9", "main",
                "apk/notes/1.0-1", "apk/com.example.notes/1.0", "apk/com.example.notes/../x-99", "x/apk/com.example.notes/3-99",
            )
        )
        assertEquals(listOf("com.example.notes 1.10 10", "com.example.recipes 2.0.1 7"), found.map { "${it.packageName} ${it.version} ${it.code}" })
        assertEquals("https://raw.githubusercontent.com/EddiGits/ClonedGits/$sha/release/app.apk", found[0].url)
        assertEquals(found, AppRelease.fromText(found.joinToString("\n")))
        assertEquals(emptyList<AppRelease>(), AppRelease.fromText(null))
        assertEquals("1.9", Release.newest(list("apk-ai-usage-1.9", "apk/com.example.notes/9.9-99"))!!.version)
    }

    @Test fun privateFilesNeedTheKeyAndPublicOnesDoNot() {
        val public = AppRelease.newest(list("apk/com.example.notes/1.0-1", "apk/com.example.recipes/3.0-3"))
        val private = AppRelease.newest(list("apk/com.example.notes/1.1-2", "apk/com.example.weather/2.0-5"), isPrivate = true)
        val all = AppRelease.newestOf(public + private).associateBy { it.packageName }
        assertEquals(setOf("com.example.notes", "com.example.recipes", "com.example.weather"), all.keys)
        assertTrue(all.getValue("com.example.notes").isPrivate)
        assertFalse(all.getValue("com.example.recipes").isPrivate)
        assertEquals("api.github.com", java.net.URI(all.getValue("com.example.weather").url).host)
        assertEquals(all.values.toList(), AppRelease.fromText(all.values.joinToString("\n")))
    }

    @Test fun troubleWithTheKeyIsSaidInWords() {
        assertNull(GitHubKey.problem(200))
        assertNull(GitHubKey.problem(503)) // only for now
        assertTrue("make a new one" in GitHubKey.problem(401)!!)
        assertTrue("can't open the repository" in GitHubKey.problem(404)!!)
    }

    @Test fun appsFromAStoreAreNotTheUsersOwn() {
        assertTrue(MyApps.isFromAFile(null, "me"))
        assertTrue(MyApps.isFromAFile("com.google.android.packageinstaller", "me"))
        assertTrue(MyApps.isFromAFile("me", "me"))
        assertFalse(MyApps.isFromAFile("com.android.vending", "me"))
    }

    @Test fun everyAppSaysWhereItStands() {
        val offer = Offer("a", "A", "2", "1", "")
        assertEquals(MyApp.State.Update(offer), MyApps.state(offer, published = true, hasKey = false))
        assertEquals(MyApp.State.UpToDate, MyApps.state(null, published = true, hasKey = false))
        assertEquals(MyApp.State.NeedsKey, MyApps.state(null, published = false, hasKey = false))
        assertEquals(MyApp.State.NothingPublished, MyApps.state(null, published = false, hasKey = true))
    }

    @Test fun theButtonNamesTheApps() {
        assertEquals("Update Notes", updateText(listOf("Notes"), 100f))
        assertEquals("Update Recipes and Notes", updateText(listOf("Recipes", "Notes"), 244f))
        assertEquals("Update Recipes, Notes and Eddi Station", updateText(listOf("Recipes", "Notes", "Eddi Station"), 300f))
        assertEquals("Update 3 apps", updateText(listOf("Recipes", "Notes", "Eddi Station"), 244f))
    }

    @Test fun survivesStorage() {
        val r = Release("1.6", sha)
        assertEquals(r, Release.fromText(r.toString()))
        assertNull(Release.fromText(null))
        assertNull(Release.fromText("1.6"))
    }
}
