package com.usage.claudewidget

import com.usage.claudewidget.alert.Reminder
import com.usage.claudewidget.alert.ReminderMark
import com.usage.claudewidget.todo.ListDuty
import com.usage.claudewidget.todo.Todo
import com.usage.claudewidget.todo.TodoChange
import com.usage.claudewidget.todo.TodoList
import com.usage.claudewidget.todo.Todos
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class TodoListTest {
    private val milk = Todo("milk", "Buy milk")
    private val bread = Todo("bread", "Buy bread", done = 5L)
    private val shop = Todo("shop", "Call the shop", at = 7L)
    private val all = listOf(milk, bread, shop)
    private fun List<Todo>.ids() = joinToString(" ") { it.id }
    private fun after(vararg changes: TodoChange) = changes.fold(all, TodoList::apply)

    @Test fun eachChangeDoesWhatItSays() {
        val new = Todo("new", "New")
        assertEquals("milk bread shop new", after(TodoChange.Add(new)).ids())
        assertEquals("milk new bread shop", after(TodoChange.Add(new, before = "bread")).ids())
        assertEquals("sent twice", all, after(TodoChange.Add(milk)))
        assertEquals(Todo("shop", "Ask the shop"), after(TodoChange.Edit("shop", "Ask the shop", null)).last())
        assertEquals(9L, after(TodoChange.Tick("milk", 9L)).first().done)
        assertNull(after(TodoChange.Tick("bread", null))[1].done)
        assertEquals("shop milk bread", after(TodoChange.Move("shop", "milk")).ids())
        assertEquals("bread shop milk", after(TodoChange.Move("milk", null)).ids())
        assertEquals("milk shop", after(TodoChange.Remove("bread")).ids())
        listOf(TodoChange.Tick("gone", 1L), TodoChange.Remove("gone"), TodoChange.Move("gone", "milk"), TodoChange.Move("milk", "milk"))
            .forEach { assertEquals(all, after(it)) }
    }

    /** The done ones are among the open ones in the list, but not on the screen. */
    @Test fun draggingCountsOnlyTheOpenOnes() {
        val items = listOf(milk, bread, shop, Todo("post", "Post the letter"))
        fun drag(id: String, to: Int) = TodoList.open(TodoList.apply(items, TodoList.moved(items, id, to))).ids()
        assertEquals("shop milk post", drag("milk", 1))
        assertEquals("shop post milk", drag("milk", 2))
        assertEquals("post milk shop", drag("post", 0))
        assertEquals("milk shop post", drag("milk", 0))
    }

    @Test fun whatIsKeptComesBackTheSame() {
        assertEquals(all, TodoList.fromJson(TodoList.toJson(all)))
        assertEquals(emptyList<Todo>(), TodoList.fromJson(null))
        assertEquals(emptyList<Todo>(), TodoList.fromJson("nonsense"))
        assertEquals(listOf(milk), TodoList.read(JSONArray("""[{"id":"milk","title":"Buy milk","at":null},{"id":"x"},{"title":"y"}]""")))
        listOf(
            TodoChange.Add(shop, "milk"), TodoChange.Add(bread), TodoChange.Edit("milk", "Buy oat milk", 3L), TodoChange.Edit("milk", "Buy oat milk", null),
            TodoChange.Tick("milk", 4L), TodoChange.Tick("milk", null), TodoChange.Move("milk", "shop"), TodoChange.Move("milk", null), TodoChange.Remove("milk"),
        ).forEach { assertEquals(it, TodoChange.fromJson(JSONObject(it.toJson().toString()))) }
        assertNull(TodoChange.fromJson(JSONObject("""{"do":"other","id":"milk"}""")))
    }

    @Test fun titlesAreOneCleanLine() {
        assertEquals("Buy milk and bread", TodoList.cleanTitle("  Buy milk\n and\tbread "))
        assertEquals("", TodoList.cleanTitle(" \n"))
        val long = TodoList.cleanTitle("\uD83C\uDF31".repeat(300))
        assertEquals(TodoList.MAX_TITLE, long.codePointCount(0, long.length))
        assertTrue(long.endsWith("…"))
        assertTrue(Regex("[\\w-]{4,40}").matches(TodoList.newId()))
        assertNotEquals(TodoList.newId(), TodoList.newId())
    }

    @Test fun oneWithATimeIsAReminderUntilItIsDone() {
        val r = Todos.reminders(all)
        assertEquals(listOf(Reminder("todo:shop 7", "Call the shop", "From your to-do list", 7L)), r)
        assertEquals("shop", Todos.idOf(r.single()))
        assertNull("one from the calendar", Todos.idOf(Reminder("7 100", "Call", null, 100L)))
        assertEquals(emptyList<Reminder>(), Todos.reminders(after(TodoChange.Tick("shop", 9L))))
    }

    @Test fun timesToPick() {
        val zone = ZoneId.of("Asia/Kolkata")
        fun at(clock: String) = Instant.parse("2030-01-31T$clock:00+05:30".let { java.time.OffsetDateTime.parse(it).toInstant().toString() }).toEpochMilli()
        fun shown(now: Long) = TodoList.usualTimes(now, zone).map { (name, t) -> "$name ${Instant.ofEpochMilli(t).atZone(zone).toLocalDateTime()}" }
        assertEquals(
            listOf("In 1 hour 2030-01-31T11:15", "This evening 2030-01-31T18:00", "Tomorrow morning 2030-02-01T09:00", "Tomorrow evening 2030-02-01T18:00"),
            shown(at("10:15") + 20_000),
        )
        assertEquals(3, shown(at("17:45")).size)
        assertEquals(listOf(-1L, 0L, 1L), listOf(at("10:15") - 11 * 3_600_000L, at("23:59"), at("23:59") + 60_000L).map { TodoList.daysAway(it, at("10:15"), zone) })
    }

    /** Of what is due, by who brings it up. */
    @Test fun onlyOneAppBringsUpAnItem() {
        val now = 1_798_700_000_000L
        val minute = 60_000L
        val calendar = Reminder("7 $now", "From the calendar", null, now)
        fun item(id: String, at: Long) = Todos.reminders(listOf(Todo(id, id, at = at))).single()
        val fresh = item("fresh", now)
        val old = item("old", now - 60 * minute)
        val due = listOf(calendar, fresh, old)
        fun ours(duty: ListDuty, before: ListDuty, marks: Map<String, ReminderMark> = emptyMap()) = duty.ours(due, before, marks).map { it.title }

        val start = ListDuty()
        assertEquals("without EddiDo all are ours", listOf("From the calendar", "fresh", "old"), ours(start.next(false, now), start))
        val handed = start.next(true, now)
        assertEquals("what is due when it's first asked is still ours", listOf("From the calendar", "fresh", "old"), ours(handed, start))
        assertEquals("then only the calendar is", listOf("From the calendar"), ours(handed.next(true, now), handed))
        assertEquals("and what was put off here", listOf("From the calendar", "old"), ours(handed, handed, mapOf(old.key to ReminderMark(now, 0))))
        val back = handed.next(false, now)
        assertEquals("taken back, without what it rang before", listOf("From the calendar", "fresh"), ours(back, handed))
        assertEquals("and it stays that way", back, back.next(false, now + minute))
    }
}
