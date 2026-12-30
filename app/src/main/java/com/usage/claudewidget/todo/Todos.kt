package com.usage.claudewidget.todo

import android.content.Context
import com.usage.claudewidget.alert.Reminder
import com.usage.claudewidget.alert.Reminders
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.services.Http
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.util.TimeZone

/**
 * The to-do list. It is on this phone and works without a connection. With the user's own sender
 * connected (see popup-sender/), Claude can change it too: the sender then has the list, each change
 * made here goes to it as soon as it can, and the list that comes back is the one that counts.
 */
object Todos {
    /** Starts the key of a reminder that comes from the list. */
    private const val KEY = "todo:"
    /** So many changes at a time; more than anyone makes between two connections. */
    private const val AT_ONCE = 500

    private val work = CoroutineScope(Dispatchers.IO)
    private val sending = Mutex()
    private val shown = MutableStateFlow<List<Todo>?>(null)

    /** The list, for what is on the screen. */
    fun items(context: Context): StateFlow<List<Todo>?> {
        if (shown.value == null) shown.value = Storage.get(context).todos
        return shown
    }

    /** Whether Claude can see and change it too. */
    fun isShared(context: Context): Boolean = Storage.get(context).run { popupKey != null && popupSender != null }

    fun change(context: Context, vararg changes: TodoChange) {
        val app = context.applicationContext
        synchronized(this) {
            val s = Storage.get(app)
            save(s, changes.fold(s.todos, TodoList::apply))
            if (isShared(app)) s.todoWaiting = s.todoWaiting + changes
        }
        work.launch {
            Reminders.check(app)
            sync(app)
        }
    }

    /** Sends what is waiting and takes over the list. False when the sender couldn't be reached. */
    suspend fun sync(context: Context): Boolean = sending.withLock {
        val app = context.applicationContext
        val s = Storage.get(app)
        val key = s.popupKey ?: return@withLock false
        val sender = s.popupSender ?: return@withLock false
        val sent = s.todoWaiting.take(AT_ONCE)
        val body = JSONObject().put("changes", JSONArray(sent.map { it.toJson() })).put("zone", TimeZone.getDefault().id)
        val items = runCatching {
            val r = Http.send("POST", "$sender/list", key, body.toString())
            if (r.code == 200) TodoList.read(JSONObject(r.body).getJSONArray("items")) else null
        }.getOrNull() ?: return@withLock false
        synchronized(this) {
            // Disconnected meanwhile: what is on the phone stays as it is.
            if (s.popupKey != key) return@withLock false
            val since = s.todoWaiting.drop(sent.size)
            s.todoWaiting = since
            save(s, since.fold(items, TodoList::apply))
        }
        Reminders.check(app)
        true
    }

    /** A message with nothing in it but that the list has changed. */
    fun isAbout(message: Map<String, String>): Boolean = "list" in message

    /** A sender that was just connected gets what is on the phone. */
    suspend fun onConnected(context: Context) {
        synchronized(this) {
            val s = Storage.get(context)
            s.todoWaiting = s.todos.map { TodoChange.Add(it) }
        }
        sync(context)
    }

    private fun save(s: Storage, items: List<Todo>) {
        s.todos = items
        shown.value = items
    }

    // As reminders: each one that has a time and isn't done.

    fun reminders(context: Context): List<Reminder> = reminders(Storage.get(context).todos)

    internal fun reminders(items: List<Todo>): List<Reminder> = items.mapNotNull { t ->
        val at = t.at
        // With the time in its key, one that is moved comes up again.
        if (at == null || t.done != null) null else Reminder("$KEY${t.id} $at", t.title, "From your to-do list", at)
    }

    /** The item that a reminder is about, or null for one from the calendar. */
    internal fun idOf(reminder: Reminder): String? =
        if (reminder.key.startsWith(KEY)) reminder.key.removePrefix(KEY).substringBefore(' ') else null

    /** Done in the pop-up is done on the list. */
    fun onReminderDone(context: Context, reminder: Reminder) {
        idOf(reminder)?.let { change(context, TodoChange.Tick(it, System.currentTimeMillis())) }
    }
}
