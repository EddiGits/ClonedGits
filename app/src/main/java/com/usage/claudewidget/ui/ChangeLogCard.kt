package com.usage.claudewidget.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.usage.claudewidget.R

/** Stands for the app's name in a line. */
private const val APP = "%app"

/** Newest first. Add a version here with each release. */
private val CHANGES = listOf(
    "1.10" to listOf(
        "New name: $APP",
        "Updates of your other apps show on the widget by name; a tap opens them in a pop-up",
        "Live battery and ring volume lines, red when low as in Alert Bars; each has a switch and a limit",
        "A tap on the ring volume line sets it to 80%",
        "The arrows open and close faster",
        "With the time bar alone, each row shows the days and the percent used too",
        "Time bars fill toward the end, in their service's color, and turn red in the last 10%, which you can change",
        "A pop-up when credit is left and its time ends soon; allow it once under Alerts",
        "Search button that opens Nova's search; pick it once from Nova's list",
    ),
    "1.9" to listOf(
        "The Update button shows as soon as a new version is out; every refresh still looks too",
    ),
    "1.8" to listOf(
        "Drag your Claude Duet channels into any order; the widget follows at once",
        "Refresh button beside the last check; every refresh button also looks for a new version",
    ),
    "1.7" to listOf(
        "ElevenLabs has an arrow on the widget that opens all its credits",
        "An open arrow shows only that service; close it to see them all",
        "Looks for a new version at every refresh, about each 15 minutes, and shows it on the widget",
    ),
    "1.6" to listOf(
        "Claude API credit shows the plan's credit from the Console, not the bought balance",
        "ChatGPT API credit counts from what was granted, as the first month can be smaller",
        "Both say when there's no credit yet, and why",
    ),
    "1.5" to listOf(
        "Three modes: usage, time left, or both",
        "One Claude row, with an arrow for All models and Fable",
        "Pop-up with your Claude Code sessions in groups, and a search over sessions and channels",
        "Channels in one row, with icons, own names and a plus",
        "Manus and ElevenLabs as percent used or number left",
        "ElevenLabs counts 2 million a month; all credits are in the app",
        "API credits of Claude and ChatGPT",
        "Choose and rename what the widget shows",
        "Update button in the app, and on the widget when a new version is out",
        "Slim last line with the last check, sessions and settings",
    ),
    "1.4" to listOf(
        "Yellow and red bars, and a green time when a reset is near",
        "Channel lookup, and no title bar",
    ),
)

@Composable
fun ChangeLogCard() {
    var open by remember { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth().clickable { open = !open }) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (open) "What's new ▴" else "What's new in ${CHANGES.first().first} ▾", style = MaterialTheme.typography.titleMedium)
            if (open) CHANGES.forEach { (version, lines) ->
                Text(version, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                lines.forEach { Text("• ${it.replace(APP, LocalContext.current.getString(R.string.app_name))}", style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}
