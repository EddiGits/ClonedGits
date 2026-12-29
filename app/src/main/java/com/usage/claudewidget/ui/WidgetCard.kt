package com.usage.claudewidget.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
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
import com.usage.claudewidget.widget.UsageWidget
import kotlinx.coroutines.launch

/** What the widget shows besides the figures. */
@Composable
fun WidgetCard() {
    val context = LocalContext.current
    val storage = remember { Storage.get(context) }
    val scope = rememberCoroutineScope()
    var bar by remember { mutableStateOf(storage.bottomBar) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Bottom bar on the widget", style = MaterialTheme.typography.titleMedium)
                Text(
                    "When it's off, tapping a usage row opens this app.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Switch(checked = bar, onCheckedChange = {
                bar = it
                storage.bottomBar = it
                scope.launch { UsageWidget.updateAll(context) }
            })
        }
    }
}
