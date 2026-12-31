package com.usage.claudewidget.alert

import android.Manifest
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.usage.claudewidget.R
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.services.Services
import com.usage.claudewidget.widget.TimeFmt
import com.usage.claudewidget.widget.UsageWidget
import kotlin.math.roundToInt

/** An allowance that runs out at [resetsAt], used or not. */
data class Ending(
    val id: String,
    val name: String,
    val usedPct: Float?,
    /** What's left as a number, like "1.6M"; null where only the percent is known. */
    val left: String?,
    val resetsAt: Long,
    val periodMs: Long,
)

/**
 * Says once per service and period that its time is nearly over while credit is left. It comes when
 * the time bar turns red, as a pop-up over whatever is open. Android only lets the user allow that
 * ("Display over other apps"); without it, a notification says the same, if those are allowed.
 */
object EndAlerts {
    private const val DAY_MS = 24 * 3_600_000L
    private const val CHANNEL = "ends"

    /** Looks at what was last read, so call it after a refresh, or when the phone is unlocked. */
    fun check(context: Context) {
        val app = context.applicationContext
        val s = Storage.get(app)
        if (!s.endAlerts) return
        val now = System.currentTimeMillis()
        val due = due(endings(s), s.alertedEnds, now, s.timeRed)
        if (due.isEmpty()) return
        val open = EndAlertActivity.intent(app, due, now)
        when {
            // The pop-up marks itself as shown, so one that Android held back comes again.
            Settings.canDrawOverlays(app) -> if (someoneIsLooking(app)) runCatching { app.startActivity(open) }
            canNotify(app) -> {
                notify(app, open, due.map { text(it, now) })
                markShown(app, due.associate { it.id to it.resetsAt })
            }
        }
    }

    fun canNotify(context: Context): Boolean = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun markShown(context: Context, ends: Map<String, Long>) {
        val s = Storage.get(context)
        s.alertedEnds = s.alertedEnds + ends
    }

    /** In the last [redPct] percent of its period, with something left, and not told yet for this period. */
    fun due(endings: List<Ending>, alerted: Map<String, Long>, now: Long, redPct: Int): List<Ending> = endings.filter { e ->
        val left = e.resetsAt - now
        // A limit of a few hours ends many times a day; nobody wants to hear of each.
        e.periodMs > DAY_MS && left > 0 &&
            TimeFmt.isNearEnd((left * 100 / e.periodMs).toInt(), redPct) &&
            e.usedPct != null && e.usedPct < 99.5f &&
            // The time a service gives for the same end can move a little.
            alerted[e.id].let { it == null || e.resetsAt - it > e.periodMs / 2 }
    }

    /** "ElevenLabs ends in 2 days, 1.6M left to use" */
    fun text(e: Ending, now: Long): String {
        val left = e.left ?: "${(100 - (e.usedPct ?: 0f)).roundToInt()}%"
        return "${e.name} ends in ${inWords(e.resetsAt - now)}, $left left to use"
    }

    private fun inWords(ms: Long): String {
        fun of(n: Long, unit: String) = if (n == 1L) "1 $unit" else "$n ${unit}s"
        val minutes = ms / 60_000
        return when {
            minutes >= 24 * 60 -> of(minutes / (24 * 60), "day")
            minutes >= 60 -> of(minutes / 60, "hour")
            else -> of(minutes.coerceAtLeast(1), "minute")
        }
    }

    /** Only what the widget shows. */
    private fun endings(s: Storage): List<Ending> {
        val claude = if (s.shownChoice(UsageWidget.CLAUDE) == false || !s.isLoggedIn || !s.hasSnapshot) null
        else Ending(
            UsageWidget.CLAUDE, s.rowName(UsageWidget.CLAUDE) ?: "Claude", s.sevenDayUtil, null, s.sevenDayReset, 7 * DAY_MS,
        )
        val others = Services.ALL.filter { it.isShown(s) && it.isConnected(s) }.flatMap { service ->
            s.serviceSnapshot(service.id)?.meters.orEmpty().map { m ->
                Ending(
                    id = "${service.id} ${m.label}",
                    name = s.rowName(service.id) ?: service.rowName,
                    usedPct = m.usedPct,
                    left = m.value?.removeSuffix(" left")?.takeIf { service.numberIsOfThePeriod },
                    resetsAt = m.resetsAtEpochMs,
                    periodMs = m.periodMs,
                )
            }
        }
        return listOfNotNull(claude) + others
    }

    internal fun someoneIsLooking(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java).isInteractive &&
            !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun notify(context: Context, open: Intent, lines: List<String>) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Credit that ends soon", NotificationManager.IMPORTANCE_HIGH))
        val tap = PendingIntent.getActivity(
            context, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        manager.notify(
            2,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_station)
                .setContentTitle("Ends soon")
                .setContentText(lines.joinToString("; "))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build(),
        )
    }
}
