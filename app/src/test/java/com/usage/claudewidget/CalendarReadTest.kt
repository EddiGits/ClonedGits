package com.usage.claudewidget

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.usage.claudewidget.alert.CalendarReminders
import com.usage.claudewidget.data.Storage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Reads a made-up calendar the way Android's own is read, by the names of its columns. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalendarReadTest {
    private val now = 1_798_700_000_000L
    private val hour = 3_600_000L
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun start() {
        FakeCalendar.answers = emptyMap()
        FakeCalendar.asked.clear()
        FakeCalendar.fails = false
        Robolectric.buildContentProvider(FakeCalendar::class.java).create("com.android.calendar")
    }

    /** With the owner in capitals, as an account can be typed. */
    private fun event(id: Long, begin: Long, description: String?, title: String = "Call the shop") = mapOf(
        "event_id" to id, "_id" to id, "begin" to begin, "dtstart" to begin, "allDay" to 0, "title" to title, "description" to description,
        "organizer" to "me@example.com", "ownerAccount" to "Me@example.com", "eventStatus" to null,
    )

    @Test fun findsTheMarkedOnes() {
        FakeCalendar.answers = mapOf("instances" to listOf(event(1, now + hour, "[eddi-reminder]"), event(2, now, null)))
        val look = CalendarReminders.look(context, now, 60)
        assertEquals(null, look.error)
        assertEquals(listOf("1 ${now + hour}" to "Call the shop"), look.reminders.map { it.key to it.title })
        assertEquals(mapOf("me@example.com" to 2), look.events)
        assertEquals("two days back and sixty ahead", "/instances/when/${now - 48 * hour}/${now + 60 * 24 * hour}", FakeCalendar.asked.first())
    }

    /** Android leaves those out of the times, but not out of the events. */
    @Test fun findsOneInAHiddenCalendarOnce() {
        val both = event(1, now + hour, "[eddi-reminder]")
        FakeCalendar.answers = mapOf("instances" to listOf(both), "events" to listOf(both, event(3, now + 2 * hour, "[eddi-reminder]")))
        assertEquals(listOf("1 ${now + hour}", "3 ${now + 2 * hour}"), CalendarReminders.look(context, now, 60).reminders.map { it.key })
    }

    @Test fun anErrorIsToldAndNotHidden() {
        FakeCalendar.fails = true
        val look = CalendarReminders.look(context, now, 60)
        assertTrue("${look.error}", look.error!!.startsWith("SecurityException"))
        assertEquals(emptyList<Any>(), CalendarReminders.read(context, now, 7))
        assertEquals(null, CalendarReminders.calendars(context))
    }

    /** Android tells an app of an account only once the user picked it, so a name alone is no answer. */
    @Test fun anAccountThatAndroidHidesIsNotPicked() {
        assertEquals(null, CalendarReminders.sync(context))
        Storage.get(context).calendarAccount = "me@example.com"
        assertEquals(null, CalendarReminders.sync(context))
        CalendarReminders.syncNow(context)
    }

    @Test fun listsTheOwnCalendars() {
        fun calendar(owner: String, syncs: Int) = mapOf("account_name" to "me@example.com", "ownerAccount" to owner, "sync_events" to syncs, "visible" to 0)
        FakeCalendar.answers = mapOf("calendars" to listOf(calendar("me@example.com", 0), calendar("holidays@example.com", 1)))
        val own = CalendarReminders.calendars(context)!!.single()
        assertEquals(listOf("me@example.com", false, false), listOf(own.owner, own.syncs, own.shown))
    }
}

class FakeCalendar : ContentProvider() {
    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor {
        if (fails) throw SecurityException("not allowed")
        asked += uri.path.orEmpty()
        return MatrixCursor(projection!!).apply {
            answers[uri.pathSegments.first()].orEmpty().forEach { row -> addRow(projection.map { require(it in row) { "$it isn't a column" }; row[it] }) }
        }
    }
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?) = 0

    companion object {
        var answers: Map<String, List<Map<String, Any?>>> = emptyMap()
        val asked = mutableListOf<String>()
        var fails = false
    }
}
