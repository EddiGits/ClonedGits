package com.usage.claudewidget.alert

import android.Manifest
import android.accounts.Account
import android.accounts.AccountManager
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import androidx.core.content.ContextCompat
import com.usage.claudewidget.data.Storage
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Reminders that are ordinary events in a calendar on the phone, told apart by [WORD] in their
 * description. So they arrive with the phone's own calendar sync, work without a connection after
 * that, and are changed or deleted there. The calendar is only read.
 */
object CalendarReminders : ReminderSource {
    /** Stands anywhere in the description of an event that is a reminder. */
    const val WORD = "[eddi-reminder]"

    private const val DAY = 24 * 3_600_000L
    private const val WHOLE_DAY_AT = 9

    override fun isReady(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    override fun read(context: Context, now: Long, days: Int): List<Reminder> = look(context, now, days).reminders

    /**
     * Reads the marked events of the last two days and the next [days], and says how it went. Never
     * throws: what went wrong is in [CalendarLook.error], so that the app can tell it from an empty calendar.
     */
    fun look(context: Context, now: Long, days: Int): CalendarLook {
        val from = now - 2 * DAY
        val to = now + days * DAY
        val resolver = context.contentResolver
        fun rows(uri: Uri, columns: Array<String>, where: String? = null, args: Array<String>? = null): List<CalendarRow> =
            (resolver.query(uri, columns, where, args, null) ?: throw IllegalStateException("The phone's calendar gave no answer")).use(::rows)
        return try {
            val range = Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, from) }.also { ContentUris.appendId(it, to) }.build()
            val shown = rows(range, COLUMNS)
            // Android leaves the calendars that are hidden in the calendar app out of the list above.
            // The events themselves are still there; one that repeats has only its first time here.
            val hidden = runCatching { rows(Events.CONTENT_URI, EVENT_COLUMNS, "${Events.DTSTART} BETWEEN $from AND $to AND $MARKED_ONCE", arrayOf("%$WORD%")) }.getOrDefault(emptyList())
            CalendarLook.of((shown + hidden).distinctBy { it.id to it.begin }, now)
        } catch (e: Exception) {
            CalendarLook(error = listOfNotNull(e.javaClass.simpleName, e.message?.take(140)).joinToString(": "))
        }
    }

    private val COLUMNS = arrayOf(
        Instances.EVENT_ID, Instances.BEGIN, Instances.ALL_DAY, Instances.TITLE, Instances.DESCRIPTION,
        Instances.ORGANIZER, Instances.OWNER_ACCOUNT, Instances.STATUS,
    )

    /** The same of the event itself. */
    private val EVENT_COLUMNS = COLUMNS.copyOf().also {
        it[0] = Events._ID
        it[1] = Events.DTSTART
    }
    private const val MARKED_ONCE = "${Events.DESCRIPTION} LIKE ? AND ${Events.DELETED} = 0 AND " +
        "(${Events.RRULE} IS NULL OR ${Events.RRULE} = '') AND (${Events.RDATE} IS NULL OR ${Events.RDATE} = '')"

    private fun rows(c: Cursor): List<CalendarRow> = buildList {
        while (c.moveToNext()) add(
            CalendarRow(
                c.getLong(0), c.getLong(1), c.getInt(2) == 1, c.getString(3), c.getString(4), c.getString(5), c.getString(6),
                cancelled = !c.isNull(7) && c.getInt(7) == Instances.STATUS_CANCELED,
            )
        )
    }

    /** A reminder, or null for any other event. Only the user's own: an invitation can't bring up a pop-up. */
    internal fun of(
        id: Long, begin: Long, wholeDay: Boolean, title: String?, description: String?, organizer: String?, owner: String?,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Reminder? {
        if (description == null || !description.contains(WORD, ignoreCase = true)) return null
        if (!organizer.isNullOrEmpty() && !organizer.equals(owner, ignoreCase = true)) return null
        // An event for a whole day begins at midnight in UTC, wherever the phone is.
        val at = if (!wholeDay) begin
        else Instant.ofEpochMilli(begin).atZone(ZoneOffset.UTC).toLocalDate().atTime(WHOLE_DAY_AT, 0).atZone(zone).toInstant().toEpochMilli()
        val detail = description.replace(WORD, "", ignoreCase = true).replace(Regex("<[^>]*>"), " ").replace(Regex("\\s+"), " ").trim()
        return Reminder("$id $begin", title?.trim().orEmpty().ifEmpty { "Reminder" }, detail.take(300).ifEmpty { null }, at)
    }

    /** Opens the event in the phone's calendar app, where it is changed or deleted. */
    fun view(reminder: Reminder): Intent? {
        val (id, begin) = reminder.key.split(' ').mapNotNull { it.toLongOrNull() }.takeIf { it.size == 2 } ?: return null
        return Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(Events.CONTENT_URI, id))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** The user's own calendars on this phone, one for each account; null when they can't be read. */
    fun calendars(context: Context): List<PhoneCalendar>? = runCatching {
        context.contentResolver.query(
            Calendars.CONTENT_URI, arrayOf(Calendars.ACCOUNT_NAME, Calendars.OWNER_ACCOUNT, Calendars.SYNC_EVENTS, Calendars.VISIBLE), null, null, null,
        )?.use { c ->
            buildList {
                while (c.moveToNext()) add(PhoneCalendar(c.getString(0).orEmpty(), c.getString(1).orEmpty(), c.getInt(2) == 1, c.getInt(3) == 1))
            }
        }
    }.getOrNull()?.filter { it.isOwn }

    /** Whether Android fetches the accounts of this phone by itself. */
    fun syncsByItself(): Boolean = runCatching { ContentResolver.getMasterSyncAutomatically() }.getOrDefault(true)

    /**
     * The account that the user picked for the reminders. Android tells an app about an account, and
     * fetches a single one for it, only after the user has picked it in Android's own list.
     */
    private fun account(context: Context): Account? {
        val name = Storage.get(context).calendarAccount.ifEmpty { return null }
        return runCatching { AccountManager.get(context).getAccountsByType(GOOGLE).firstOrNull { it.name == name } }.getOrNull()
    }

    /** Android's own list of the accounts on this phone; the answer goes to [picked]. */
    fun pick(): Intent = AccountManager.newChooseAccountIntent(null, null, arrayOf(GOOGLE), null, null, null, null)
    fun picked(context: Context, answer: Intent?) {
        answer?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)?.let { Storage.get(context).calendarAccount = it }
    }

    /** How Android's fetching of the picked account's calendar stands, or null while none is picked. */
    fun sync(context: Context): AccountSync? = runCatching {
        val account = account(context) ?: return null
        val authority = CalendarContract.AUTHORITY
        AccountSync(
            account.name, possible = ContentResolver.getIsSyncable(account, authority) > 0, on = ContentResolver.getSyncAutomatically(account, authority),
            running = ContentResolver.isSyncActive(account, authority), waiting = ContentResolver.isSyncPending(account, authority),
        )
    }.getOrNull()

    /**
     * Asks Android to fetch the calendar now instead of when it next would: only that of the picked
     * account, or else all of them, which can take turns for a while.
     */
    fun syncNow(context: Context) {
        val now = Bundle().apply {
            putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
            // The first in the queue. From Android 12 on also a job that battery saver holds back less; the two exclude each other.
            putBoolean(if (Build.VERSION.SDK_INT >= 31) ContentResolver.SYNC_EXTRAS_SCHEDULE_AS_EXPEDITED_JOB else ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
        }
        runCatching { ContentResolver.requestSync(account(context), CalendarContract.AUTHORITY, now) }
    }

    private const val GOOGLE = "com.google"
}

/** One event of the phone's calendar, or one time of an event that repeats. */
internal data class CalendarRow(
    val id: Long, val begin: Long, val wholeDay: Boolean, val title: String?, val description: String?, val organizer: String?, val owner: String?,
    val cancelled: Boolean = false,
)

/** What reading the phone's calendar came to. */
data class CalendarLook(
    val reminders: List<Reminder> = emptyList(),
    /** How many events there are in each calendar, by its owner. */
    val events: Map<String, Int> = emptyMap(),
    /** Of today, and with any description at all: they tell an old copy from one without descriptions. */
    val today: Int = 0,
    val described: Int = 0,
    /** Marked, but cancelled or from someone else. */
    val leftOut: Int = 0,
    /** Android's words, when it couldn't be read. */
    val error: String? = null,
) {
    val isEmpty: Boolean get() = error == null && events.isEmpty()

    companion object {
        internal fun of(rows: List<CalendarRow>, now: Long, zone: ZoneId = ZoneId.systemDefault()): CalendarLook {
            val reminders = rows.filter { !it.cancelled }
                .mapNotNull { CalendarReminders.of(it.id, it.begin, it.wholeDay, it.title, it.description, it.organizer, it.owner) }
            val marked = rows.count { it.description?.contains(CalendarReminders.WORD, ignoreCase = true) == true }
            fun day(at: Long, wholeDay: Boolean) = Instant.ofEpochMilli(at).atZone(if (wholeDay) ZoneOffset.UTC else zone).toLocalDate()
            return CalendarLook(
                reminders, rows.groupingBy { it.owner.orEmpty().lowercase() }.eachCount(),
                today = rows.count { day(it.begin, it.wholeDay) == day(now, false) }, described = rows.count { !it.description.isNullOrBlank() },
                leftOut = marked - reminders.size,
            )
        }
    }
}

/** A calendar as Android keeps it on this phone. */
data class PhoneCalendar(val account: String, val owner: String, val syncs: Boolean, val shown: Boolean) {
    /** The main one of its account, rather than one of holidays or of someone else. */
    val isOwn: Boolean get() = account.equals(owner, ignoreCase = true)
}

/** How Android's own fetching of one account's calendar stands. */
data class AccountSync(val account: String, val possible: Boolean, val on: Boolean, val running: Boolean, val waiting: Boolean)

/** Says in words why a reminder may be missing. Of the events only the reminders are named, the others are counted. */
internal object CalendarWords {
    /** For the pop-up, in one line; null when nothing is wrong. */
    fun trouble(look: CalendarLook): String? = when {
        look.error != null -> "Your calendar couldn't be read, so its reminders are missing here. Tap to see why"
        look.isEmpty -> "No event of your calendar reaches this app. Tap to see why"
        else -> null
    }

    /** For the settings, a line each. [time] writes the time of a reminder. */
    fun report(
        look: CalendarLook, calendars: List<PhoneCalendar>?, days: Int, syncsByItself: Boolean, savesBattery: Boolean,
        now: Long, sync: AccountSync?, time: (Long) -> String,
    ): List<String> = buildList {
        if (look.error != null) add("Android couldn't read the calendar: ${look.error}")
        else {
            val all = look.events.values.sum()
            add("Read ${count(all, "event")} from two days ago to $days days ahead: ${look.today} today, ${look.described} with a description, ${look.reminders.size} marked as a reminder.")
            // The latest first, as an old one says how old the phone's copy is.
            look.reminders.sortedByDescending { it.at }.take(NAMED).forEach { add("Found: ${it.title}, ${time(it.at)}${if (it.at <= now) ", already past" else ""}.") }
            if (look.leftOut > 0) add("${count(look.leftOut, "marked one")} left out: cancelled, or from someone else.")
        }
        when {
            calendars == null -> add("The list of calendars couldn't be read.")
            calendars.isEmpty() -> add("No calendar is synced on this phone.")
            else -> add(
                "Your calendars: " + calendars.distinctBy { it.owner.lowercase() }.joinToString(", ") {
                    val note = if (!it.syncs) "sync is off" else "${look.events[it.owner.lowercase()] ?: 0}" + if (it.shown) "" else ", hidden"
                    "${it.owner} ($note)"
                } + "."
            )
        }
        if (!syncsByItself) add("Automatic sync is off on this phone, so new events don't come by themselves.")
        if (sync != null) add(
            when {
                !sync.possible -> "Android can't fetch the calendar of ${sync.account} on this phone."
                sync.running -> "Android is fetching the calendar of ${sync.account} right now."
                sync.waiting -> "Fetching the calendar of ${sync.account} waits its turn in Android."
                !sync.on -> "Android's sync settings have Calendar switched off for ${sync.account}. Switch it on there, or new events don't come by themselves."
                else -> "Android's calendar sync is on for ${sync.account}, and nothing is waiting."
            }
        )
        if (look.error == null && look.reminders.none { it.at > now }) {
            if (savesBattery) add("Battery saver is on. The phone may fetch new events later then.")
            add(
                if (look.isEmpty) "In Google Calendar, open Settings, General, and switch on \"Share Google Calendar data with other apps\"."
                else "Is one in Google Calendar but not here? Then this phone's own copy of the calendar is behind."
            )
        }
    }

    private const val NAMED = 5
    private fun count(n: Int, what: String) = if (n == 1) "1 $what" else "$n ${what}s"
}
