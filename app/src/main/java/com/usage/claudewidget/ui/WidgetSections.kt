package com.usage.claudewidget.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.usage.claudewidget.alert.AlertBars
import com.usage.claudewidget.data.ChannelImages
import com.usage.claudewidget.data.ChannelLinks
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.lock.LockActivity
import com.usage.claudewidget.lock.PhoneLock
import com.usage.claudewidget.services.Services
import com.usage.claudewidget.todo.Todos
import com.usage.claudewidget.widget.LiveService
import com.usage.claudewidget.widget.DayMarks
import com.usage.claudewidget.widget.DisplayMode
import com.usage.claudewidget.widget.UsageWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Redraws the widget after a change of what it shows. */
@Composable
private fun redraw(): () -> Unit {
    val context = LocalContext.current
    val scope = LocalWork.current
    return { scope.launch { UsageWidget.updateAll(context) } }
}

/** Which rows the widget has, and their names. [version] changes when a service is connected or dropped. */
@Composable
fun RowsSection(version: Int) {
    val context = LocalContext.current
    val storage = remember { Storage.get(context) }
    val changed = redraw()
    var renaming by remember { mutableStateOf<String?>(null) }

    (listOf(UsageWidget.CLAUDE to "Claude") + Services.ALL.map { it.id to it.title }).forEach { (id, title) ->
        var on by remember(version) {
            mutableStateOf(Services.byId(id)?.isShown(storage) ?: storage.shownChoice(id) ?: true)
        }
        fun set(value: Boolean) {
            on = value
            storage.setShown(id, value)
            changed()
        }
        Row(
            modifier = Modifier.fillMaxWidth().clickable { set(!on) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = on, onCheckedChange = { set(it) })
            Text(title, modifier = Modifier.weight(1f))
            TextButton(onClick = { renaming = if (renaming == id) null else id }) { Text("Edit") }
        }
        if (renaming == id) {
            val own = Services.byId(id)?.rowName ?: "Claude"
            var name by remember { mutableStateOf(storage.rowName(id) ?: own) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(24) },
                    label = { Text("Name, before weekly or monthly") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                // Empty brings the own name back.
                TextButton(onClick = {
                    storage.setRowName(id, name.trim().takeIf { it.isNotEmpty() && it != own })
                    renaming = null
                    changed()
                }) { Text("Save") }
            }
            RowIcon(id, changed)
        }
    }

    PartTitle("Number left instead of percent used")
    Services.ALL.filter { it.showsCredits }.forEach { service ->
        var number by remember { mutableStateOf(storage.showsNumber(service.id)) }
        SwitchRow(service.title, number) {
            number = it
            storage.setShowsNumber(service.id, it)
            changed()
        }
    }

    PartTitle("At the bottom")
    var bar by remember { mutableStateOf(storage.bottomBar) }
    SwitchRow("Bar with the four buttons", bar) {
        bar = it
        storage.bottomBar = it
        changed()
    }
}

/** The picture on a service's rows: the user's own, or the icon of its app. */
@Composable
private fun RowIcon(id: String, changed: () -> Unit) {
    val context = LocalContext.current
    val storage = remember { Storage.get(context) }
    val scope = LocalWork.current
    var own by remember { mutableStateOf(storage.rowIcon(id)) }
    fun set(icon: String?) {
        ChannelImages.delete(context, own)
        own = icon
        storage.setRowIcon(id, icon)
        changed()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch { withContext(Dispatchers.IO) { ChannelImages.add(context, uri) }?.let(::set) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { runCatching { picker.launch("image/*") } }) { Text("My own icon") }
        if (own != null) TextButton(onClick = { set(null) }) { Text("The app's icon") }
    }
}

/** Name of the chat that the widget's pencil opens; null while none is picked. */
internal fun editChatName(s: Storage): String? = s.editChat?.let { url ->
    ChannelLinks.offer(s.channels, s.knownChannels, s.foundChannels).firstOrNull { it.url == url }?.name ?: "the chat you picked"
}

/** The widget's pencil. [visits] goes up when the user comes back from picking. */
@Composable
fun EditSection(visits: Int) {
    val context = LocalContext.current
    val storage = remember { Storage.get(context) }
    val changed = redraw()
    var on by remember { mutableStateOf(storage.editButton) }
    val name = remember(visits) { editChatName(storage) }
    SwitchRow("Edit button on the widget", on) {
        on = it
        storage.editButton = it
        changed()
    }
    Quiet(if (name == null) "It opens the chat in which you change this widget. The first tap asks which one." else "It opens $name.")
    OutlinedButton(onClick = {
        context.startActivity(
            Intent(context, ChannelsActivity::class.java).setAction(ChannelsActivity.ACTION_PICK).putExtra(ChannelsActivity.ONLY_PICK, true)
        )
    }) { Text(if (name == null) "Choose the chat" else "Choose another chat") }
}

/** The reminders and the to-do list are a pop-up of their own; here is only its button. */
@Composable
fun TodoSection() {
    val context = LocalContext.current
    val storage = remember { Storage.get(context) }
    val changed = redraw()
    var on by remember { mutableStateOf(storage.todoButton) }
    SwitchRow("Their button on the widget", on) {
        on = it
        storage.todoButton = it
        changed()
    }
    Quiet(
        "It opens your coming reminders with the to-do list below them. One on the list with a time comes up as a reminder too. " + if (Todos.isShared(context)) "Your Claude sessions can see the list and change it when you ask."
        else "Connect your sender under Pop-ups from Claude, and your Claude sessions can change it too.",
    )
    OutlinedButton(onClick = { context.startActivity(Intent(context, TodoActivity::class.java)) }) { Text("Open the list") }
}

/** The widget's lock, which has to be switched on in Android's settings once. [visits] goes up when the user comes back from it. */
@Composable
fun LockSection(visits: Int) {
    val context = LocalContext.current
    var on by remember(visits) { mutableStateOf(PhoneLock.isAllowed(context)) }
    SwitchRow("Lock the phone with the widget's lock", on) {
        if (it) context.startActivity(Intent(context, LockActivity::class.java)) else {
            if (PhoneLock.switchOff()) on = false else runCatching { context.startActivity(PhoneLock.settings()) }
        }
    }
    Quiet("Your fingerprint opens the phone again. This uses Android's accessibility only to lock, and can't read your screen. A bank or payment app may refuse to open while it's on; switching it off here ends it at once.")
}

/** What each row shows, and how the days show. */
@Composable
fun BarsSection() {
    val context = LocalContext.current
    val storage = remember { Storage.get(context) }
    val changed = redraw()
    var mode by remember { mutableStateOf(storage.displayMode) }
    listOf(
        DisplayMode.BOTH to "Icons, a time line and a usage ring",
        DisplayMode.USAGE to "Names and a usage bar",
        DisplayMode.TIME to "Names and a time bar",
    ).forEach { (value, title) ->
        fun choose() {
            mode = value
            storage.displayMode = value
            changed()
        }
        Row(
            modifier = Modifier.fillMaxWidth().clickable { choose() },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = mode == value, onClick = { choose() })
            Text(title)
        }
    }

    if (mode == DisplayMode.BOTH) {
        var marks by remember { mutableStateOf(storage.dayMarks) }
        PartTitle("Days on the time line")
        listOf(DayMarks.STROKES to "Strokes", DayMarks.DOTS to "Dots", DayMarks.OFF to "Off").forEach { (value, title) ->
            fun choose() {
                marks = value
                storage.dayMarks = value
                changed()
            }
            Row(
                modifier = Modifier.fillMaxWidth().clickable { choose() },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = marks == value, onClick = { choose() })
                Text(title)
            }
        }
    }

    LimitSlider("Time turns red in the last", storage.timeRed, max = 50) {
        storage.timeRed = it
        changed()
    }
}

/** The phone's own lines. */
@Composable
fun PhoneSection() {
    val context = LocalContext.current
    val storage = remember { Storage.get(context) }
    val changed = redraw()
    var battery by remember { mutableStateOf(storage.batteryBar) }
    SwitchRow("Live battery", battery) {
        battery = it
        storage.batteryBar = it
        LiveService.sync(context)
        changed()
    }
    if (battery) LimitSlider("Red below", storage.batteryLow) {
        storage.batteryLow = it
        changed()
    }
    var ring by remember { mutableStateOf(storage.ringLine) }
    SwitchRow("Live ring volume", ring) {
        ring = it
        storage.ringLine = it
        LiveService.sync(context)
        changed()
    }
    val bars = remember { AlertBars.isThere(context) }
    var wakes by remember { mutableStateOf(storage.startsAlertBars) }
    if (ring || bars && wakes) LimitSlider("Red when muted or below", storage.ringLow) {
        storage.ringLow = it
        changed()
    }
    if (bars) {
        SwitchRow("Start Alert Bars when the ring volume is low or muted", wakes) {
            wakes = it
            storage.startsAlertBars = it
            LiveService.sync(context)
        }
        Quiet("Low is what is red here. Alert Bars must have been opened once and allowed to display over other apps.")
    }
    Quiet("A tap on the battery opens its settings. A tap on the ring volume sets it to 80% and shows the volume bar.")
}

@Composable
fun SearchSection() {
    val context = LocalContext.current
    Quiet("The search bar on the widget opens Nova's search. Pick it once from Nova's own list.")
    OutlinedButton(onClick = {
        context.startActivity(Intent(context, SearchActivity::class.java).setAction(SearchActivity.ACTION_CHOOSE))
    }) { Text("Choose from Nova's list") }
}

/** Saves when the finger lifts, so the widget isn't drawn for every step on the way. */
@Composable
private fun LimitSlider(text: String, value: Int, max: Int = 99, onChange: (Int) -> Unit) {
    var now by remember { mutableIntStateOf(value) }
    Text("$text $now%", style = MaterialTheme.typography.bodyMedium)
    Slider(
        value = now.toFloat(),
        onValueChange = { now = it.roundToInt() },
        onValueChangeFinished = { onChange(now) },
        valueRange = 1f..max.toFloat(),
    )
}

@Composable
internal fun SwitchRow(text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = on, onCheckedChange = onChange)
    }
}
