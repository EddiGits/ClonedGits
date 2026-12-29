package com.usage.claudewidget.update

import android.content.Context
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.services.Http

/** Looks for a newer version of this app. */
object Updates {
    private const val EVERY_MS = 6 * 60 * 60 * 1000L

    fun installed(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    /** The version to offer, from the last check; null when this one is the newest. */
    fun waiting(context: Context): Release? =
        Release.fromText(Storage.get(context).newestRelease)?.takeIf { it.isNewerThan(installed(context)) }

    /** For the background refresh: a check now and then, silent when it fails. */
    suspend fun checkSometimes(context: Context) {
        val now = System.currentTimeMillis()
        if (now - Storage.get(context).updateCheckedAt >= EVERY_MS) {
            try {
                check(context)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // No network or a busy GitHub; the next round tries again.
            }
        }
    }

    /** Asks GitHub. Sends nothing but the request. */
    suspend fun check(context: Context): Release? {
        val r = Http.get(Release.LIST, emptyMap())
        if (r.code != 200) throw java.io.IOException("GitHub error ${r.code}")
        val storage = Storage.get(context)
        storage.newestRelease = Release.newest(r.body)?.toString()
        storage.updateCheckedAt = System.currentTimeMillis()
        return waiting(context)
    }
}
