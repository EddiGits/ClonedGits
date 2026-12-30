package com.usage.claudewidget.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.usage.claudewidget.R
import com.usage.claudewidget.alert.EndAlerts
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.services.Http
import com.usage.claudewidget.ui.UpdateActivity
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Brings up each new version of the user's apps once, as a pop-up that installs it. One that was put
 * off stays on the widget's Update button and doesn't come up again until there is a newer one.
 */
object UpdateNews {
    private const val CHANNEL = "updates"
    private const val NOTIFICATION = 4

    /** What a version brings can stand beside its install file, with the version itself in the first line. */
    private const val NOTES = "release/whats-new.txt"
    private const val MAX_LINES = 3
    private const val MAX_LENGTH = 160

    /** Looks at what the last check found, so call it after one, or when the phone is unlocked. */
    fun check(context: Context) {
        val app = context.applicationContext
        val new = due(Updates.offers(app), Storage.get(app))
        if (new.isEmpty()) return
        when {
            // The pop-up marks what it shows, so one that Android held back comes again.
            Settings.canDrawOverlays(app) ->
                if (EndAlerts.someoneIsLooking(app)) runCatching { app.startActivity(UpdateActivity.news(app, new.map { it.packageName })) }
            EndAlerts.canNotify(app) -> {
                notify(app, new)
                markShown(app, new)
            }
        }
    }

    private fun due(offers: List<Offer>, s: Storage): List<Offer> = due(offers, s.hiddenApps, s.shownUpdates)

    /** Not shown in this version yet, and not taken off the list of the user's apps. */
    fun due(offers: List<Offer>, hidden: Set<String>, shown: Map<String, String>): List<Offer> =
        offers.filter { it.packageName !in hidden && shown[it.packageName] != it.version }

    fun markShown(context: Context, offers: List<Offer>) {
        val s = Storage.get(context)
        s.shownUpdates = s.shownUpdates + offers.associate { it.packageName to it.version }
    }

    /** Fetches what is new in each of [offers], once per version. An app without such a file just shows none. */
    suspend fun fetchNotes(context: Context, offers: List<Offer>) {
        val s = Storage.get(context)
        val known = s.updateNotes
        val now = offers.associate { offer ->
            val old = known[offer.packageName]?.takeIf { it.lines().first() == offer.version }
            offer.packageName to (old ?: fetch(offer, s.appsKey))
        }
        s.updateNotes = now.mapNotNull { (id, text) -> text?.let { id to it } }.toMap()
    }

    /** Null when it couldn't be asked; only the version when there is nothing for it. */
    private suspend fun fetch(offer: Offer, key: String?): String? = try {
        val headers = key?.takeIf { offer.isPrivate }?.let(GitHubKey::forFile).orEmpty()
        withTimeoutOrNull(8_000) { Http.get(notesUrl(offer.url), headers) }?.let { r ->
            when (r.code) {
                200 -> (listOf(offer.version) + linesOf(r.body, offer.version)).joinToString("\n")
                404 -> offer.version
                else -> null
            }
        }
    } catch (_: java.io.IOException) {
        null
    }

    internal fun notesUrl(apk: String): String = apk.replace(Regex("release/[^/?]+\\.apk"), NOTES)

    /** Nothing when the file was left from another version. */
    internal fun linesOf(text: String, version: String): List<String> {
        val lines = text.lines().map { it.trim().removePrefix("- ") }.filter { it.isNotEmpty() }
        return if (lines.firstOrNull() == version) lines.drop(1).take(MAX_LINES).map { it.take(MAX_LENGTH) } else emptyList()
    }

    private fun notify(context: Context, new: List<Offer>) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "New versions of your apps", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(
            context, NOTIFICATION, UpdateActivity.news(context, new.map { it.packageName }), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        manager.notify(
            NOTIFICATION,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_down)
                .setContentTitle(new.singleOrNull()?.let { "${it.name} ${it.version} is ready" } ?: "${new.size} updates are ready")
                .setContentText(new.singleOrNull()?.notes?.firstOrNull() ?: new.joinToString { "${it.name} ${it.version}" })
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }
}
