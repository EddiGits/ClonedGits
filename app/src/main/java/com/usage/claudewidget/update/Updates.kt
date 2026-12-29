package com.usage.claudewidget.update

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.usage.claudewidget.R
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.services.Http

/** Looks for newer versions of this app and of the user's other apps on this phone. */
object Updates {
    /** Every refresh looks, about each 15 minutes; this only holds back retries close together. */
    private const val AT_LEAST_MS = 60 * 1000L

    fun installed(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    /** The version to offer, from the last check; null when this one is the newest. */
    fun waiting(context: Context): Release? =
        Release.fromText(Storage.get(context).newestRelease)?.takeIf { it.isNewerThan(installed(context)) }

    /** Everything to offer. This app comes last, since updating it closes it. */
    fun offers(context: Context): List<Offer> {
        val others = offersOf(context, AppRelease.fromText(Storage.get(context).appReleases))
        val own = waiting(context)?.let { Offer(context.packageName, context.getString(R.string.app_name), it.version, installed(context), it.url) }
        return others.sortedBy { it.name.lowercase() } + listOfNotNull(own)
    }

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
        storage.appReleases = AppRelease.newest(r.body).joinToString("\n")
        storage.updateCheckedAt = System.currentTimeMillis()
        return waiting(context)
    }
}

/** Which of these [releases] are of other apps on this phone, in an older version. */
internal fun offersOf(context: Context, releases: List<AppRelease>): List<Offer> {
    val pm = context.packageManager
    return releases.mapNotNull { r ->
        if (r.packageName == context.packageName) return@mapNotNull null
        val app = try {
            pm.getPackageInfo(r.packageName, 0)
        } catch (_: PackageManager.NameNotFoundException) {
            return@mapNotNull null
        }
        val code = if (Build.VERSION.SDK_INT >= 28) app.longVersionCode
        else @Suppress("DEPRECATION") app.versionCode.toLong()
        if (r.code <= code) return@mapNotNull null
        val name = app.applicationInfo?.loadLabel(pm)?.toString() ?: r.packageName
        Offer(r.packageName, name, r.version, app.versionName.orEmpty(), r.url)
    }
}
