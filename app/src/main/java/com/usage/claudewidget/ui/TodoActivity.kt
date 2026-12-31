package com.usage.claudewidget.ui

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.usage.claudewidget.alert.CalendarReminders
import com.usage.claudewidget.alert.CalendarWords
import com.usage.claudewidget.alert.Reminders
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.todo.TodoList
import com.usage.claudewidget.todo.Todos
import com.usage.claudewidget.widget.LiveService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

/**
 * The pop-up behind the widget's to-do button: the coming reminders of the calendar, and the to-do list
 * below them. It opens with what is on the phone and then takes over what Claude changed.
 */
class TodoActivity : ComponentActivity() {
    private var reminders by mutableStateOf(emptyList<Reminders.Coming>())
    private var mayRead by mutableStateOf(true)
    /** Why the calendar's reminders are missing, in a line. */
    private var trouble by mutableStateOf<String?>(null)

    private suspend fun look() {
        val storage = Storage.get(this)
        mayRead = !storage.reminders || CalendarReminders.isReady(this)
        if (!storage.reminders || !mayRead) {
            reminders = emptyList()
            trouble = null
            return
        }
        val now = System.currentTimeMillis()
        val look = withContext(Dispatchers.IO) { CalendarReminders.look(applicationContext, now, Reminders.LIST_DAYS) }
        reminders = Reminders.coming(look.reminders, storage.reminderMarks, now)
        trouble = CalendarWords.trouble(look)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val items = Todos.items(this)
        setContent {
            val scope = rememberCoroutineScope()
            val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
                // Refused twice, Android asks no more; the settings of this app say what to do.
                if (!allowed) startActivity(Intent(this, MainActivity::class.java))
                LiveService.watchCalendar()
                scope.launch { look() }
            }
            LaunchedEffect(Unit) {
                // A reminder set just now may not be on the phone yet.
                CalendarReminders.syncNow(applicationContext)
                while (true) {
                    look()
                    delay(3_000)
                }
            }
            LaunchedEffect(Unit) {
                // A message tells of each change too; this is for when it's late.
                while (true) {
                    Todos.sync(this@TodoActivity)
                    delay(20_000)
                }
            }
            PopupTheme {
                // A tap beside the list closes it, as with any pop-up.
                Box(
                    Modifier.fillMaxSize().quietTap { finish() }.safeDrawingPadding().padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(0.94f).quietTap {}, shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        TodoScreen(
                            items.collectAsState().value.orEmpty(), shared = Todos.isShared(this@TodoActivity),
                            onChange = { Todos.change(this@TodoActivity, it) },
                            whenIs = { dayAndTime(this@TodoActivity, it) },
                            pickTime = { start, onPicked -> pickTime(this@TodoActivity, start, onPicked) },
                            close = { finish() },
                            reminders = reminders,
                            onReminderDone = {
                                reminders = reminders.filter { c -> c.reminder != it }
                                Reminders.done(this@TodoActivity, it)
                            },
                            onReminderUndone = {
                                Reminders.undone(this@TodoActivity, it)
                                scope.launch { look() }
                            },
                            onReminderOpen = { r ->
                                val event = CalendarReminders.view(r)
                                if (event == null || runCatching { startActivity(event) }.isFailure) {
                                    Toast.makeText(this@TodoActivity, "No calendar app here can open this.", Toast.LENGTH_LONG).show()
                                }
                            },
                            trouble = trouble,
                            onTrouble = {
                                startActivity(
                                    Intent(this@TodoActivity, MainActivity::class.java).setAction(MainActivity.ACTION_REMINDERS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                                finish()
                            },
                            onAllowCalendar = if (mayRead) null else ({ ask.launch(Manifest.permission.READ_CALENDAR) }),
                        )
                    }
                }
            }
        }
    }
}

/** "Today, 6:00 pm", as the phone's clock shows times. */
internal fun dayAndTime(context: Context, at: Long, now: Long = System.currentTimeMillis()): String {
    val time = DateUtils.formatDateTime(context, at, DateUtils.FORMAT_SHOW_TIME)
    val day = when (TodoList.daysAway(at, now)) {
        -1L -> "Yesterday"
        0L -> "Today"
        1L -> "Tomorrow"
        else -> DateUtils.formatDateTime(context, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_ALL or DateUtils.FORMAT_SHOW_WEEKDAY)
    }
    return "$day, $time"
}

/** Android's own calendar, and then its clock. */
private fun pickTime(context: Context, start: Long, onPicked: (Long) -> Unit) {
    val c = Calendar.getInstance().apply { timeInMillis = start }
    DatePickerDialog(
        context,
        { _, year, month, day ->
            TimePickerDialog(
                context,
                { _, hour, minute ->
                    c.set(year, month, day, hour, minute, 0)
                    c.set(Calendar.MILLISECOND, 0)
                    onPicked(c.timeInMillis)
                },
                c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), DateFormat.is24HourFormat(context),
            ).show()
        },
        c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH),
    ).show()
}
