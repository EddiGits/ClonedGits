package com.usage.claudewidget.alert

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.usage.claudewidget.R
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.todo.EddiDo
import com.usage.claudewidget.todo.Todos
import com.usage.claudewidget.widget.LiveService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** What a pop-up shows: something that the user wants to be reminded of, or a word from Claude. */
data class Reminder(
    val key: String,
    val title: String,
    val detail: String?,
    val at: Long,
    val kind: Kind = Kind.REMINDER,
    /** Where its Open button leads; only [Popups] have one. */
    val link: String? = null,
    /** Which session or channel sent it; nobody for a reminder. */
    val from: String? = null,
) {
    /** The others than a reminder come from Claude, through [Popups]. */
    enum class Kind(val label: String) { REMINDER("Reminder"), DONE("Done"), WAITING("Waiting for you"), QUESTION("Needs your answer"), NOTE("Note") }
}

/** What became of a reminder that came up: when it comes again, and how often it came without an answer. */
data class ReminderMark(val until: Long, val shown: Int)

/** Where the user's reminders are kept. */
interface ReminderSource {
    /** False while the user still has to allow or connect it. */
    fun isReady(context: Context): Boolean

    /** The ones of the last day and the coming [days], from what is on the phone. */
    fun read(context: Context, now: Long, days: Int = 7): List<Reminder>
}

/**
 * Brings up the user's reminders as a pop-up, with the screen off or on. They come from [source] and
 * from the to-do list; what was answered is kept in this app.
 */
object Reminders {
    val source: ReminderSource = CalendarReminders

    const val DONE = Long.MAX_VALUE
    /** Came up often enough without an answer; now it waits until someone unlocks the phone. */
    const val AT_UNLOCK = Long.MAX_VALUE - 1

    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE
    private const val DAY = 24 * HOUR
    const val AGAIN = 10 * MINUTE
    private const val TIMES = 3
    /** How far ahead the list looks. */
    const val LIST_DAYS = 60
    private const val CHANNEL = "reminders"
    /** With the key of the reminder as its tag. */
    const val NOTIFICATION = 3

    /** Whether something may come up: from the calendar, once it's allowed, or from the to-do list. */
    fun isOn(context: Context): Boolean = Storage.get(context).reminders && (source.isReady(context) || Todos.reminders(context).isNotEmpty())

    /**
     * Shows what is due and sets the alarm for what comes next. Call it when either may have changed;
     * it reads the reminders, so not on the main thread. [unlocked] when someone just unlocked the phone.
     */
    @Synchronized
    fun check(context: Context, unlocked: Boolean = false) {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        val all = if (!isOn(app)) emptyList() else (if (source.isReady(app)) source.read(app, now) else emptyList()) + Todos.reminders(app)
        val s = Storage.get(app)
        val marks = s.reminderMarks
        // Also for the items that EddiDo brings up: at their time it's asked again, as it may be gone by then.
        setAlarm(app, next(all, marks, now))
        val before = s.listDuty
        val duty = before.next(Todos.isShared(app) && EddiDo.rings(app), now)
        if (duty != before) s.listDuty = duty
        val due = duty.ours(due(all, marks, now, since(app, now), unlocked), before, marks)
        if (due.isEmpty()) return
        when {
            // The pop-up marks what it shows, so one that Android held back comes again.
            Settings.canDrawOverlays(app) -> runCatching { app.startActivity(ReminderActivity.intent(app, due)) }
            EndAlerts.canNotify(app) -> {
                notify(app, due)
                markShown(app, due)
            }
        }
    }

    /** From now on, or for a day back at most: nobody wants a week of old ones after switching it on. */
    private fun since(context: Context, now: Long): Long {
        val s = Storage.get(context)
        if (s.remindersSince == 0L) s.remindersSince = now
        return maxOf(s.remindersSince, now - DAY)
    }

    fun due(all: List<Reminder>, marks: Map<String, ReminderMark>, now: Long, since: Long, unlocked: Boolean): List<Reminder> =
        all.filter { r ->
            val until = marks[r.key]?.until ?: r.at
            r.at in since..now && (until <= now || until == AT_UNLOCK && unlocked)
        }.sortedBy { it.at }

    /** When the next one is due, for the first time or again. */
    fun next(all: List<Reminder>, marks: Map<String, ReminderMark>, now: Long): Long? =
        all.map { marks[it.key]?.until ?: it.at }.filter { it > now && it < AT_UNLOCK }.minOrNull()

    /** One to show in a list, with when it comes up, or came up without an answer. */
    data class Coming(val reminder: Reminder, val at: Long)

    /** Those that are still to be answered, for the pop-up with the to-do list. One that repeats is there once, with its next time. */
    fun coming(all: List<Reminder>, marks: Map<String, ReminderMark>, now: Long): List<Coming> = all.mapNotNull { r ->
        val mark = marks[r.key]
        when {
            mark?.until == DONE -> null
            r.at > now -> Coming(r, r.at)
            r.at <= now - DAY -> null
            // Put off, or else it came up and waits for an answer.
            mark != null && mark.shown == 0 && mark.until > now -> Coming(r, mark.until)
            else -> Coming(r, r.at)
        }
    }.sortedBy { it.at }.distinctBy { it.reminder.key.substringBefore(' ') }

    /** It comes again until it is answered, but not all night long. */
    fun shownOnce(mark: ReminderMark?, now: Long): ReminderMark {
        val times = (mark?.shown ?: 0) + 1
        return ReminderMark(if (times >= TIMES) AT_UNLOCK else now + AGAIN, times)
    }

    fun markShown(context: Context, shown: List<Reminder>) = change(context) { marks ->
        val now = System.currentTimeMillis()
        marks + shown.associate { it.key to shownOnce(marks[it.key], now) }
    }

    fun done(context: Context, reminder: Reminder) {
        change(context) { it + (reminder.key to ReminderMark(DONE, 0)) }
        Todos.onReminderDone(context, reminder)
    }

    /** Takes a [done] back. One whose time has passed comes up again in a while, not on the spot. */
    fun undone(context: Context, reminder: Reminder) = change(context) {
        val now = System.currentTimeMillis()
        if (reminder.at > now) it - reminder.key else it + (reminder.key to ReminderMark(now + AGAIN, 0))
    }

    fun snooze(context: Context, reminder: Reminder, minutes: Int) =
        change(context) { it + (reminder.key to ReminderMark(System.currentTimeMillis() + minutes * MINUTE, 0)) }

    private fun change(context: Context, change: (Map<String, ReminderMark>) -> Map<String, ReminderMark>) {
        val app = context.applicationContext
        val s = Storage.get(app)
        // Those of events long past are of no use any more.
        val old = System.currentTimeMillis() - 3 * DAY
        s.reminderMarks = change(s.reminderMarks).filterKeys { (it.substringAfter(' ').toLongOrNull() ?: 0L) > old }
        CoroutineScope(Dispatchers.IO).launch { check(app) }
    }

    private fun setAlarm(context: Context, at: Long?) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val ring = PendingIntent.getBroadcast(
            context, 0, Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (at == null) return alarms.cancel(ring)
        runCatching {
            if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, ring)
            } else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, ring)
        }
    }

    private fun notify(context: Context, due: List<Reminder>) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH))
        due.forEach { r ->
            val open = PendingIntent.getActivity(
                context, r.key.hashCode(), ReminderActivity.intent(context, listOf(r)),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            manager.notify(
                r.key, NOTIFICATION,
                NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_bell)
                    .setContentTitle(r.title)
                    .setContentText(r.detail ?: "Reminder")
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build(),
            )
        }
    }
}

/** The alarm, and what makes Android forget it: a restart, an update of the app, another clock. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                Reminders.check(context)
                LiveService.sync(context)
            } finally {
                pending.finish()
            }
        }
    }
}
