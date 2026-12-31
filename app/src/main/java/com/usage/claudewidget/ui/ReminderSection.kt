package com.usage.claudewidget.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.CalendarContract
import android.provider.Settings
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.usage.claudewidget.alert.CalendarReminders
import com.usage.claudewidget.alert.CalendarWords
import com.usage.claudewidget.alert.ReminderActivity
import com.usage.claudewidget.alert.Reminders
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.widget.LiveService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How the reminders stand, in a few words, and whether Android still wants something allowed. */
internal fun reminderSummary(context: Context, s: Storage): Pair<String, Boolean> = when {
    !s.reminders -> "Off" to false
    !CalendarReminders.isReady(context) || !Settings.canDrawOverlays(context) -> "Android wants your okay" to true
    else -> "Pop up when their time comes" to false
}

/** The reminders from the calendar, and what Android wants allowed for them. [visits] rises on each return. */
@Composable
fun ReminderSection(visits: Int) {
    val context = LocalContext.current
    val storage = remember { Storage.get(context) }
    val scope = LocalWork.current
    var on by remember { mutableStateOf(storage.reminders) }
    var looks by remember { mutableIntStateOf(0) }
    val mayRead = remember(visits, looks) { CalendarReminders.isReady(context) }
    var status by remember { mutableStateOf("") }

    fun changed() {
        LiveService.sync(context)
        LiveService.watchCalendar()
        scope.launch(Dispatchers.IO) { Reminders.check(context) }
        looks++
    }

    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        // Refused twice, Android asks no more and only its settings can change it.
        if (!allowed && (context as? Activity)?.shouldShowRequestPermissionRationale(Manifest.permission.READ_CALENDAR) == false) runCatching {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
        }
        changed()
    }

    LaunchedEffect(visits, looks, on) {
        status = withContext(Dispatchers.IO) { if (on && mayRead) describe(context) else "" }
    }

    SwitchRow("Pop-up for your reminders", on) {
        on = it
        storage.reminders = it
        // What was missed while it was off doesn't come all at once.
        storage.remindersSince = 0L
        changed()
    }
    Quiet("Events in your calendar with ${CalendarReminders.WORD} in their description come up at their time, with Done and Snooze, and so does what is on your to-do list with a time. Others are left alone.")
    if (storage.listDuty.theirs) Quiet("EddiDo is connected to the same list, so it brings up what is on it. Your calendar's reminders still come up here.")
    if (on && !mayRead) {
        Text("Android wants your okay once, to read the calendar on this phone.", style = MaterialTheme.typography.bodyMedium)
        Button(onClick = { ask.launch(Manifest.permission.READ_CALENDAR) }) { Text("Allow the calendar") }
    }
    if (on) PopUpQuestion(visits)
    if (status.isNotEmpty()) Quiet(status)
    val google = remember { context.packageManager.getLaunchIntentForPackage(GOOGLE_CALENDAR) }
    val hasAccount = remember(visits, looks) { CalendarReminders.sync(context) != null }
    fun lookNow() {
        scope.launch {
            withContext(Dispatchers.IO) { CalendarReminders.syncNow(context) }
            // Android takes its own time, longer with many accounts.
            for (i in 1..12) {
                delay(3_000)
                val (words, sync) = withContext(Dispatchers.IO) { describe(context) to CalendarReminders.sync(context) }
                status = words
                if (i >= 3 && sync?.running != true && sync?.waiting != true) break
            }
            changed()
        }
        status = "Fetching the calendar…"
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { answer ->
        CalendarReminders.picked(context, answer.data)
        looks++
        if (CalendarReminders.sync(context) != null) lookNow()
    }
    if (on && mayRead && !hasAccount) {
        Text("Choose the account of your reminders once. The phone then fetches that calendar first.", style = MaterialTheme.typography.bodyMedium)
        Button(onClick = { runCatching { pick.launch(CalendarReminders.pick()) } }) { Text("Choose the account") }
    }
    if (on) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (mayRead) OutlinedButton(onClick = ::lookNow) { Text("Look now") }
        OutlinedButton(onClick = { context.startActivity(ReminderActivity.intent(context, listOf(ReminderActivity.sample()))) }) { Text("Try it") }
    }
    if (on && mayRead) {
        OutlinedButton(onClick = {
            runCatching { context.startActivity(Intent(Settings.ACTION_SYNC_SETTINGS).putExtra(Settings.EXTRA_AUTHORITIES, arrayOf(CalendarContract.AUTHORITY))) }
        }) { Text("Android's sync settings") }
        if (google != null) OutlinedButton(onClick = { runCatching { context.startActivity(google) } }) { Text("Open Google Calendar") }
    }
}

private fun describe(context: Context): String {
    val now = System.currentTimeMillis()
    val look = CalendarReminders.look(context, now, Reminders.LIST_DAYS)
    val coming = look.reminders.filter { it.at > now }.sortedBy { it.at }
    fun time(at: Long) = DateUtils.formatDateTime(context, at, DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY)
    val next = coming.firstOrNull()?.let { "Next: ${it.title}, ${time(it.at)}." + if (coming.size > 1) " ${coming.size - 1} more after it." else "" }
        ?: "No coming reminder from your calendar."
    val savesBattery = context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
    val report = CalendarWords.report(look, CalendarReminders.calendars(context), Reminders.LIST_DAYS, CalendarReminders.syncsByItself(), savesBattery, now, CalendarReminders.sync(context), ::time)
    return (listOf(next) + report).joinToString("\n")
}

private const val GOOGLE_CALENDAR = "com.google.android.calendar"
