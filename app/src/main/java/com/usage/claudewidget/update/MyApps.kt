package com.usage.claudewidget.update

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import android.os.Build
import com.usage.claudewidget.data.Storage

/** One of the user's own apps on this phone. */
data class MyApp(
    val packageName: String,
    val name: String,
    val version: String,
    val icon: Drawable?,
    val state: State,
) {
    sealed interface State {
        data class Update(val offer: Offer) : State
        data object UpToDate : State
        /** No install file of it was found, and the private place can't be read without a key. */
        data object NeedsKey : State
        data object NothingPublished : State
    }
}

/**
 * Finds the user's own apps without a list of them in this public code: they are the ones that were
 * installed from a file rather than from a store. One that isn't theirs can be taken off the list.
 */
object MyApps {

    fun onThisPhone(context: Context): List<MyApp> {
        val pm = context.packageManager
        val storage = Storage.get(context)
        val offers = Updates.offers(context).associateBy { it.packageName }
        val published = AppRelease.fromText(storage.appReleases).map { it.packageName }.toSet() + context.packageName
        val launchable = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName }.toSet() + context.packageName
        return launchable.mapNotNull { id ->
            val info = runCatching { pm.getPackageInfo(id, 0) }.getOrNull() ?: return@mapNotNull null
            val app = info.applicationInfo ?: return@mapNotNull null
            val system = app.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            val own = id == context.packageName
            if (!own && id !in published && (system || !isFromAFile(installer(context, id), context.packageName))) return@mapNotNull null
            MyApp(
                id, app.loadLabel(pm).toString(), info.versionName.orEmpty(), runCatching { app.loadIcon(pm) }.getOrNull(),
                state(offers[id], id in published, hasKey = !storage.appsKey.isNullOrBlank()),
            )
        }.sortedWith(compareBy({ it.state !is MyApp.State.Update }, { it.name.lowercase() }))
    }

    fun state(offer: Offer?, published: Boolean, hasKey: Boolean): MyApp.State = when {
        offer != null -> MyApp.State.Update(offer)
        published -> MyApp.State.UpToDate
        hasKey -> MyApp.State.NothingPublished
        else -> MyApp.State.NeedsKey
    }

    /** A store names itself as the installer; a file comes through Android's own installer or this app. */
    fun isFromAFile(installer: String?, ownPackage: String): Boolean =
        installer == null || "packageinstaller" in installer || installer == "com.android.shell" || installer == ownPackage

    private fun installer(context: Context, id: String): String? = runCatching {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(id).installingPackageName
        else @Suppress("DEPRECATION") pm.getInstallerPackageName(id)
    }.getOrNull()
}
