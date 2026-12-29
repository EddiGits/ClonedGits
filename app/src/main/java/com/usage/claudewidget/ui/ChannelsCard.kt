package com.usage.claudewidget.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.usage.claudewidget.data.ChannelLinks
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.widget.UsageWidget
import kotlinx.coroutines.launch

/** Lets the user paste the channels that the widget opens; the list stays on the phone. */
@Composable
fun ChannelsCard() {
    val context = LocalContext.current
    val storage = remember { Storage.get(context) }
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf(ChannelLinks.format(storage.channels)) }
    var message by remember { mutableStateOf<String?>(null) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Claude Duet channels", style = MaterialTheme.typography.titleMedium)
            Text(
                "One channel to a line: a short name, then | and its address. " +
                    "They become buttons on the widget.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Name | https://claude.ai/messages/…") },
                minLines = 3,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = {
                val parsed = ChannelLinks.parse(text)
                if (parsed.badLines.isEmpty()) {
                    storage.channels = parsed.links
                    text = ChannelLinks.format(parsed.links)
                    message = if (parsed.links.isEmpty()) "Channel buttons removed" else "Saved ${parsed.links.size}"
                    scope.launch { UsageWidget.updateAll(context) }
                } else {
                    // Nothing is saved, so a half-read list never replaces a good one.
                    message = "Not saved. Check line ${parsed.badLines.joinToString(", ")}: " +
                        "it needs a name and a claude.ai/messages address, and ${ChannelLinks.MAX} lines are the most."
                }
            }) { Text("Save channels") }
            message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        }
    }
}
