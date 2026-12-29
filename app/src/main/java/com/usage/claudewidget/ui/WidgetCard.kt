package com.usage.claudewidget.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.usage.claudewidget.widget.UsageWidget
import kotlinx.coroutines.launch

/** What the widget shows and how. [version] changes when a service is connected or dropped. */
@Composable
fun WidgetCard(version: Int) {
    val context = LocalContext.current
    val storage = remember { Storage.get(context) }
    val scope = rememberCoroutineScope()

    fun changed() {
        scope.launch { UsageWidget.updateAll(context) }
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Show on the widget", style = MaterialTheme.typography.titleMedium)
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
                    Text(title)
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
        }
    }
}

@Composable
private fun SwitchRow(text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = on, onCheckedChange = onChange)
    }
}
