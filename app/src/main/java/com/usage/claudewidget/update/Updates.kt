package com.usage.claudewidget.update

import android.content.Context
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.services.Http

/** Looks for a newer version of this app. */
object Updates {
    /** Every refresh looks, about each 15 minutes; this only holds back retries close together. */
    private const val AT_LEAST_MS = 60 * 1000L

    fun installed(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    /** The version to offer, from the last check; null when this one is the newest. */
    fun waiting(context: Context): Release? =
        Release.fromText(Storage.get(context).newestRelease)?.takeIf { it.isNewerThan(installed(context)) }

    /** Always when the user [asked], with any refresh button. */
    fun isDue(checkedAt: Long, now: Long, asked: Boolean): Boolean =
        asked || now - checkedAt >= AT_LEAST_MS || checkedAt > now

    /** For a refresh of the widget: silent when it fails. */
    suspend fun checkQuietly(context: Context, asked: Boolean) {
        if (isDue(Storage.get(context).updateCheckedAt, System.currentTimeMillis(), asked)) {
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
        if ("refs/heads/" !in r.body) throw java.io.IOException("GitHub sent no list")
        val storage = Storage.get(context)
        storage.newestRelease = Release.newest(r.body)?.toString()
        storage.updateCheckedAt = System.currentTimeMillis()
        return waiting(context)
    }
}
