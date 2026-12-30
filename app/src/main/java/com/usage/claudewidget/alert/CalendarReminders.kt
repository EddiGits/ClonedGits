package com.usage.claudewidget.alert

import android.Manifest
import android.accounts.Account
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.os.Bundle
import android.provider.CalendarContract
import android.provider.CalendarContract.Instances
import androidx.core.content.ContextCompat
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

    override fun read(context: Context, now: Long, days: Int): List<Reminder> = runCatching {
        val range = Instances.CONTENT_URI.buildUpon()
            .also { ContentUris.appendId(it, now - 2 * DAY) }.also { ContentUris.appendId(it, now + days * DAY) }.build()
        context.contentResolver.query(range, COLUMNS, null, null, null)?.use(::rows)
    }.getOrNull().orEmpty()

    internal val COLUMNS = arrayOf(
        Instances.EVENT_ID, Instances.BEGIN, Instances.ALL_DAY, Instances.TITLE, Instances.DESCRIPTION,
        Instances.ORGANIZER, Instances.OWNER_ACCOUNT, Instances.STATUS,
    )

    internal fun rows(c: Cursor): List<Reminder> = buildList {
        while (c.moveToNext()) {
            if (c.getInt(7) == Instances.STATUS_CANCELED && !c.isNull(7)) continue
            of(c.getLong(0), c.getLong(1), c.getInt(2) == 1, c.getString(3), c.getString(4), c.getString(5), c.getString(6))?.let(::add)
        }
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
        return Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** The accounts whose calendars are on this phone, to see whether the right one is among them. */
    fun accounts(context: Context): List<String> = if (!isReady(context)) emptyList() else runCatching {
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI, arrayOf(CalendarContract.Calendars.ACCOUNT_NAME),
            "${CalendarContract.Calendars.SYNC_EVENTS} = 1", null, null,
        )?.use { c -> buildList { while (c.moveToNext()) c.getString(0)?.let(::add) } }
    }.getOrNull().orEmpty().distinct()

    /** Asks Android to fetch the calendars now instead of when it next would. */
    fun syncNow() {
        val now = Bundle().apply {
            putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
            putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
        }
        val everyAccount: Account? = null
        runCatching { ContentResolver.requestSync(everyAccount, CalendarContract.AUTHORITY, now) }
    }
}
