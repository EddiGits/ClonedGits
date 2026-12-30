package com.usage.claudewidget.todo

import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** One thing to do. With a time it comes up as a reminder then; [done] is when it was ticked. */
data class Todo(val id: String, val title: String, val at: Long? = null, val done: Long? = null)

/** One change to the list, which the user's sender makes in the same way (popup-sender/worker.js). */
sealed interface TodoChange {
    val id: String

    /** [before] is the item it goes above; null is the end. */
    data class Add(val todo: Todo, val before: String? = null) : TodoChange {
        override val id get() = todo.id
    }
    data class Edit(override val id: String, val title: String, val at: Long?) : TodoChange
    /** [done] is null to take the tick off. */
    data class Tick(override val id: String, val done: Long?) : TodoChange
    data class Move(override val id: String, val before: String?) : TodoChange
    data class Remove(override val id: String) : TodoChange

    fun toJson(): JSONObject = JSONObject().put("id", id).also { o ->
        when (this) {
            is Add -> o.put("do", "add").put("title", todo.title).putOpt("at", todo.at).putOpt("done", todo.done).putOpt("before", before)
            is Edit -> o.put("do", "edit").put("title", title).put("at", at ?: JSONObject.NULL)
            is Tick -> if (done != null) o.put("do", "tick").put("done", done) else o.put("do", "untick")
            is Move -> o.put("do", "move").put("before", before ?: JSONObject.NULL)
            is Remove -> o.put("do", "remove")
        }
    }

    companion object {
        fun fromJson(o: JSONObject): TodoChange? {
            val id = o.optString("id")
            val before = o.text("before")
            return when (o.optString("do")) {
                "add" -> Add(Todo(id, o.optString("title"), o.time("at"), o.time("done")), before)
                "edit" -> Edit(id, o.optString("title"), o.time("at"))
                "tick" -> Tick(id, o.time("done"))
                "untick" -> Tick(id, null)
                "move" -> Move(id, before)
                "remove" -> Remove(id)
                else -> null
            }
        }
    }
}

private fun JSONObject.text(name: String): String? = if (isNull(name)) null else optString(name).ifEmpty { null }
private fun JSONObject.time(name: String): Long? = if (isNull(name)) null else optLong(name).takeIf { it > 0 }

/** The list without anything of Android, so that it can be tested by itself. */
object TodoList {
    const val MAX_TITLE = 200

    fun newId(): String = ByteArray(8).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    /** One line without anything odd in it. */
    fun cleanTitle(text: String): String = text.replace(Regex("[\\p{Cc}\\s]+"), " ").trim().let {
        if (it.codePointCount(0, it.length) <= MAX_TITLE) it else it.substring(0, it.offsetByCodePoints(0, MAX_TITLE - 1)).trimEnd() + "…"
    }

    /** A change to an item that is gone changes nothing. */
    fun apply(items: List<Todo>, change: TodoChange): List<Todo> {
        val item = items.find { it.id == change.id }
        fun place(rest: List<Todo>, one: Todo, before: String?): List<Todo> {
            val at = rest.indexOfFirst { it.id == before }.let { if (it < 0) rest.size else it }
            return rest.subList(0, at) + one + rest.subList(at, rest.size)
        }
        if (change is TodoChange.Add) return if (item != null || change.todo.title.isEmpty()) items else place(items, change.todo, change.before)
        if (item == null) return items
        return when (change) {
            is TodoChange.Add -> items
            is TodoChange.Edit -> items.map { if (it.id == item.id) it.copy(title = change.title.ifEmpty { it.title }, at = change.at) else it }
            is TodoChange.Tick -> items.map { if (it.id == item.id) it.copy(done = change.done) else it }
            is TodoChange.Move -> if (change.before == item.id) items else place(items - item, item, change.before)
            is TodoChange.Remove -> items - item
        }
    }

    fun open(items: List<Todo>): List<Todo> = items.filter { it.done == null }

    /** The last one ticked first. */
    fun done(items: List<Todo>): List<Todo> = items.filter { it.done != null }.sortedByDescending { it.done }

    /** What puts [id] at place [to] of the open ones, wherever the done ones are among them. */
    fun moved(items: List<Todo>, id: String, to: Int): TodoChange.Move =
        TodoChange.Move(id, open(items).filter { it.id != id }.getOrNull(to)?.id)

    fun toJson(items: List<Todo>): String =
        JSONArray(items.map { JSONObject().put("id", it.id).put("title", it.title).putOpt("at", it.at).putOpt("done", it.done) }).toString()

    /** Empty for anything that isn't a list. */
    fun fromJson(json: String?): List<Todo> = runCatching { read(JSONArray(json ?: "[]")) }.getOrDefault(emptyList())

    fun read(all: JSONArray): List<Todo> = (0 until all.length()).map { all.getJSONObject(it) }.mapNotNull { o ->
        val id = o.optString("id")
        val title = o.optString("title")
        if (id.isEmpty() || title.isEmpty()) null else Todo(id, title, o.time("at"), o.time("done"))
    }.distinctBy { it.id }

    /** Times to pick with one tap; "Today" is left out once it's nearly six. */
    fun usualTimes(now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Pair<String, Long>> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        fun at(day: Long, hour: Int) = today.plusDays(day).atTime(LocalTime.of(hour, 0)).atZone(zone).toInstant().toEpochMilli()
        val evening = at(0, 18)
        // On the full minute, as the other times are.
        val soon = (now + 3_600_000L) / 60_000L * 60_000L
        return listOfNotNull(
            "In 1 hour" to soon, ("This evening" to evening).takeIf { evening - now > 30 * 60_000L },
            "Tomorrow morning" to at(1, 9), "Tomorrow evening" to at(1, 18),
        )
    }

    /** -1 for yesterday, 0 for today, 1 for tomorrow. */
    fun daysAway(at: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        fun day(t: Long) = Instant.ofEpochMilli(t).atZone(zone).toLocalDate().toEpochDay()
        return day(at) - day(now)
    }
}
