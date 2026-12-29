package com.usage.claudewidget

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.test.core.app.ApplicationProvider
import com.usage.claudewidget.update.AppRelease
import com.usage.claudewidget.update.Offer
import com.usage.claudewidget.update.offersOf
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/** Only apps that are on the phone, in an older version, are offered, by the name the phone shows. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OffersTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun install(id: String, label: String, code: Long) =
        Shadows.shadowOf(context.packageManager).installPackage(
            PackageInfo().apply {
                packageName = id
                versionName = "1.$code"
                longVersionCode = code
                applicationInfo = ApplicationInfo().apply { packageName = id; name = label; nonLocalizedLabel = label }
            }
        )

    @Test fun onlyOlderAppsOnThisPhoneAreOffered() {
        install("com.example.old", "Recipes", 1)
        install("com.example.current", "Notes", 5)
        val sha = "a85a7f4b73c06157f766ec61a25f653190f0fc95"
        val releases = listOf("com.example.old" to 2L, "com.example.current" to 5L, "com.example.missing" to 9L, context.packageName to 99L)
            .map { (id, code) -> AppRelease(id, "2.0", code, sha) }
        val url = "https://raw.githubusercontent.com/EddiGits/ClonedGits/$sha/release/app.apk"
        assertEquals(listOf(Offer("com.example.old", "Recipes", "2.0", "1.1", url)), offersOf(context, releases))
    }
}
