package com.usage.claudewidget.ui

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.services.Services
import com.usage.claudewidget.widget.LiveService
import com.usage.claudewidget.widget.DisplayMode
import com.usage.claudewidget.widget.UsageWidget
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** What the widget shows and how. [version] changes when a service is connected or dropped. */
@Composable
fun WidgetCard(version: Int) {
    val context = LocalContext.current
    val storage = remember { Storage.get(context) }
    val scope = rememberCoroutineScope()

    var renaming by remember { mutableStateOf<String?>(null) }

    fun changed() {
        scope.launch { UsageWidget.updateAll(context) }
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("The bar shows", style = MaterialTheme.typography.titleMedium)
            var mode by remember { mutableStateOf(storage.displayMode) }
            listOf(
                DisplayMode.USAGE to "Usage",
                DisplayMode.TIME to "Time gone until the reset",
                DisplayMode.BOTH to "Both, one bar under the other",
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

            LimitSlider("Time bars turn red in the last", storage.timeRed, max = 50) {
                storage.timeRed = it
                changed()
            }

            Text(
                "Show on the widget",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 12.dp),
            )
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
                    TextButton(onClick = { renaming = if (renaming == id) null else id }) { Text("Rename") }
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
                }
            }

            Text(
                "Number left instead of percent used",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 12.dp),
            )
            Services.ALL.filter { it.showsCredits }.forEach { service ->
                var number by remember { mutableStateOf(storage.showsNumber(service.id)) }
                SwitchRow(service.title, number) {
                    number = it
                    storage.setShowsNumber(service.id, it)
                    changed()
                }
            }

            var bar by remember { mutableStateOf(storage.bottomBar) }
            SwitchRow("Bar with the four buttons", bar) {
                bar = it
                storage.bottomBar = it
                changed()
            }
            var battery by remember { mutableStateOf(storage.batteryBar) }
            SwitchRow("Live battery bar", battery) {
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
            if (ring) LimitSlider("Red when muted or under 10%, orange below", storage.ringLow) {
                storage.ringLow = it
                changed()
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Search button opens Nova's search", modifier = Modifier.weight(1f).padding(end = 12.dp))
                TextButton(onClick = {
                    context.startActivity(Intent(context, SearchActivity::class.java).setAction(SearchActivity.ACTION_CHOOSE))
                }) { Text("Choose") }
            }
        }
    }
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
