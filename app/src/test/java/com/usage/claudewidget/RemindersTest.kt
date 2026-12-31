package com.usage.claudewidget

import com.usage.claudewidget.alert.CalendarLook
import com.usage.claudewidget.alert.CalendarReminders
import com.usage.claudewidget.alert.CalendarRow
import com.usage.claudewidget.alert.CalendarWords
import com.usage.claudewidget.alert.PhoneCalendar
import com.usage.claudewidget.alert.Reminder
import com.usage.claudewidget.alert.ReminderMark
import com.usage.claudewidget.alert.Reminders
import com.usage.claudewidget.alert.Reminders.AT_UNLOCK
import com.usage.claudewidget.alert.Reminders.DONE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class RemindersTest {
    private val minute = 60_000L
    private val hour = 60 * minute
    private val now = 1_798_700_000_000L

    private fun event(
        description: String? = "[eddi-reminder]", title: String? = " Call the shop ", organizer: String? = "Me@example.com", begin: Long = now, wholeDay: Boolean = false,
    ) = CalendarReminders.of(7, begin, wholeDay, title, description, organizer, "me@example.com", ZoneId.of("Asia/Kolkata"))

    @Test fun onlyMarkedEventsOfTheUserAreReminders() {
        assertEquals(Reminder("7 $now", "Call the shop", null, now), event())
        assertEquals("Ask for the blue one", event("<p>Ask for the <b>blue</b> one</p>\n[Eddi-Reminder]")?.detail)
        assertEquals("Reminder", event(title = "")?.title)
        assertNull(event("a meeting"))
        assertNull(event(null))
        assertNull("an invitation can't bring up a pop-up", event(organizer = "someone@example.com"))
        assertEquals(now, event(organizer = null)?.at)
    }

    @Test fun aWholeDayComesInTheMorning() {
        // Midnight in UTC on 31 December 2026, and 9 in the morning in India.
        val at = event(begin = 1_798_675_200_000L, wholeDay = true)!!.at
        assertEquals("2026-12-31T09:00+05:30[Asia/Kolkata]", java.time.Instant.ofEpochMilli(at).atZone(ZoneId.of("Asia/Kolkata")).toString())
    }

    private fun row(id: Long, description: String?, owner: String = "me@example.com", organizer: String = owner, cancelled: Boolean = false) =
        CalendarRow(id, now, false, "Private title", description, organizer, owner, cancelled)

    @Test fun theLookCountsWhatItRead() {
        val look = CalendarLook.of(
            listOf(row(1, "[eddi-reminder]"), row(2, null), row(3, "x"), row(4, "[eddi-reminder]", cancelled = true), row(5, "[EDDI-reminder]", "Work@example.com", "someone@example.com")),
        )
        assertEquals(listOf("1 $now"), look.reminders.map { it.key })
        assertEquals(mapOf("me@example.com" to 4, "work@example.com" to 1), look.events)
        assertEquals(2, look.leftOut)
        assertNull(CalendarWords.trouble(look))
        assertEquals("an error is no empty calendar", false, CalendarLook(error = "SecurityException").isEmpty)
    }

    @Test fun theReportSaysWhyOneIsMissing() {
        val calendars = listOf(
            PhoneCalendar("me@example.com", "Me@example.com", syncs = true, shown = false), PhoneCalendar("work@example.com", "work@example.com", syncs = false, shown = true),
        )
        val some = CalendarLook.of(listOf(row(1, "[eddi-reminder]"), row(2, null), row(3, "[eddi-reminder]", cancelled = true)))
        assertEquals(
            listOf(
                "Read 3 events from two days ago to 60 days ahead. 1 of them marked as a reminder.", "1 marked one left out: cancelled, or from someone else.",
                "Your calendars: Me@example.com (3, hidden), work@example.com (sync is off).",
            ),
            CalendarWords.report(some, calendars, 60, syncsByItself = true, savesBattery = true),
        )
        val none = CalendarWords.report(CalendarLook(), emptyList(), 60, syncsByItself = false, savesBattery = true).joinToString("\n")
        listOf("Read 0 events", "No calendar is synced", "Automatic sync is off", "Battery saver is on", "Share Google Calendar data with other apps").forEach { assertTrue(it, it in none) }
        val failed = CalendarWords.report(CalendarLook(error = "SecurityException: no"), null, 60, syncsByItself = true, savesBattery = false)
        assertEquals(listOf("Android couldn't read the calendar: SecurityException: no", "The list of calendars couldn't be read."), failed)
        assertTrue("no title is told", "Private" !in (failed + none + CalendarWords.report(some, calendars, 60, true, true)).joinToString())
        assertTrue(CalendarWords.trouble(CalendarLook())!!.startsWith("No event"))
        assertTrue(CalendarWords.trouble(CalendarLook(error = "x"))!!.startsWith("Your calendar couldn't be read"))
    }

    private fun r(key: String, at: Long) = Reminder(key, key, null, at)
    private fun due(all: List<Reminder>, marks: Map<String, ReminderMark> = emptyMap(), since: Long = now - 24 * hour, unlocked: Boolean = false) =
        Reminders.due(all, marks, now, since, unlocked).joinToString("") { it.key }

    @Test fun comesAtItsTimeAndUntilItIsAnswered() {
        val all = listOf(r("b", now), r("a", now - hour), r("c", now + 1))
        assertEquals("ab", due(all))
        assertEquals("not from before it was switched on", "b", due(all, since = now - minute))
        assertEquals("b", due(all, mapOf("a" to ReminderMark(DONE, 0))))
        assertEquals("snoozed", "b", due(all, mapOf("a" to ReminderMark(now + minute, 0))))
        assertEquals("ab", due(all, mapOf("a" to ReminderMark(now, 0))))
        assertEquals("b", due(all, mapOf("a" to ReminderMark(AT_UNLOCK, 3))))
        assertEquals("ab", due(all, mapOf("a" to ReminderMark(AT_UNLOCK, 3)), unlocked = true))
        assertEquals("b", due(all, mapOf("a" to ReminderMark(DONE, 0)), unlocked = true))
    }

    @Test fun theListShowsWhatIsStillToCome() {
        val all = listOf(r("1 a", now + hour), r("2 a", now + 24 * hour), r("2 b", now + 48 * hour), r("3 a", now - hour), r("4 a", now - 30 * hour), r("5 a", now - hour))
        fun shown(marks: Map<String, ReminderMark>) = Reminders.coming(all, marks, now).joinToString { "${it.reminder.key} ${(it.at - now) / minute}" }
        assertEquals("one that repeats is there once", "3 a -60, 5 a -60, 1 a 60, 2 a 1440", shown(emptyMap()))
        assertEquals(
            "3 a -60, 5 a 10, 2 b 2880",
            shown(mapOf("1 a" to ReminderMark(DONE, 0), "2 a" to ReminderMark(DONE, 0), "3 a" to ReminderMark(AT_UNLOCK, 3), "5 a" to ReminderMark(now + 10 * minute, 0))),
        )
    }

    @Test fun theAlarmIsForTheNextOne() {
        val all = listOf(r("a", now - hour), r("b", now + hour), r("c", now + 2 * hour))
        assertEquals(now + hour, Reminders.next(all, emptyMap(), now))
        assertEquals(now + minute, Reminders.next(all, mapOf("a" to ReminderMark(now + minute, 1)), now))
        assertEquals(now + 2 * hour, Reminders.next(all, mapOf("a" to ReminderMark(AT_UNLOCK, 3), "b" to ReminderMark(DONE, 0)), now))
        assertNull(Reminders.next(listOf(r("a", now - hour)), emptyMap(), now))
    }

    @Test fun withoutAnAnswerItComesTwiceMoreAndThenWaits() {
        val first = Reminders.shownOnce(null, now)
        assertEquals(ReminderMark(now + 10 * minute, 1), first)
        val second = Reminders.shownOnce(first, now)
        assertEquals(ReminderMark(now + 10 * minute, 2), second)
        assertEquals(AT_UNLOCK, Reminders.shownOnce(second, now).until)
    }
}
