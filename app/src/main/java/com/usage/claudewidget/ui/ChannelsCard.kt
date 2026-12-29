package com.usage.claudewidget.ui

import android.app.Activity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.usage.claudewidget.data.ChannelFinder
import com.usage.claudewidget.data.ChannelLink
import com.usage.claudewidget.data.ChannelLinks
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.widget.UsageWidget
import kotlinx.coroutines.launch

private const val LOOK_AGAIN_MS = 24 * 60 * 60 * 1000L

/**
 * Channels for the widget: looked up on claude.ai for the user to tick, or pasted by hand.
 * Nothing goes on the widget until a Save button is pressed, and the list stays on the phone.
 */
@Composable
fun ChannelsCard(signedIn: Boolean) {
    val context = LocalContext.current
    val storage = remember { Storage.get(context) }
    val scope = rememberCoroutineScope()

    var saved by remember { mutableStateOf(storage.channels) }
    var offered by remember { mutableStateOf(ChannelLinks.offer(storage.channels, storage.foundChannels)) }
    var ticked by remember { mutableStateOf(storage.channels.map { it.url }.toSet()) }
    var text by remember { mutableStateOf(ChannelLinks.format(storage.channels)) }
    var looking by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun save(links: List<ChannelLink>) {
        storage.channels = links
        saved = links
        ticked = links.map { it.url }.toSet()
        offered = ChannelLinks.offer(links, storage.foundChannels)
        text = ChannelLinks.format(links)
        message = if (links.isEmpty()) "Channel buttons removed" else "Saved ${links.size}"
        scope.launch { UsageWidget.updateAll(context) }
    }

    suspend fun look() {
        val activity = context as? Activity ?: return
        if (looking) return
        looking = true
        message = "Looking for your channels on claude.ai…"
        try {
            message = when (val r = ChannelFinder.find(activity)) {
                is ChannelFinder.Result.Found -> {
                    storage.foundChannels = r.links
                    offered = ChannelLinks.offer(saved, r.links)
                    if (saved.isEmpty()) ticked = r.links.take(ChannelLinks.MAX).map { it.url }.toSet()
                    "Found ${r.links.size}. Tick the ones you want, then save."
                }
                ChannelFinder.Result.NeedsLogin -> "Sign in to Claude above first, then try again."
                is ChannelFinder.Result.Nothing ->
                    "Found no channels on claude.ai. You can paste them below instead. (${r.detail})"
            }
        } finally {
            looking = false
        }
    }

    // Once a day at most, as it loads a whole page.
    LaunchedEffect(signedIn) {
        if (signedIn && System.currentTimeMillis() - storage.foundChannelsAt > LOOK_AGAIN_MS) look()
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Claude Duet channels", style = MaterialTheme.typography.titleMedium)

            offered.forEach { link ->
                val on = link.url in ticked
                fun toggle() {
                    ticked = if (on) ticked - link.url else ticked + link.url
                }
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { toggle() },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = on, onCheckedChange = { toggle() })
                    Text(link.name)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (offered.isNotEmpty()) {
                    Button(onClick = {
                        val picked = offered.filter { it.url in ticked }
                        if (picked.size > ChannelLinks.MAX) {
                            message = "The widget holds ${ChannelLinks.MAX} at most. Untick ${picked.size - ChannelLinks.MAX}."
                        } else save(picked)
                    }) { Text("Save ticked") }
                }
                OutlinedButton(enabled = !looking, onClick = { scope.launch { look() } }) {
                    Text("Find my channels")
                }
            }
            message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }

            Text(
                "Or edit the list here, for shorter names or to paste your own. One channel to a line.",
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
            OutlinedButton(onClick = {
                val parsed = ChannelLinks.parse(text)
                if (parsed.badLines.isEmpty()) save(parsed.links)
                // Nothing is saved, so a half-read list never replaces a good one.
                else message = "Not saved. Check line ${parsed.badLines.joinToString(", ")}: " +
                    "it needs a name and a claude.ai/messages address, and ${ChannelLinks.MAX} lines are the most."
            }) { Text("Save this list") }
        }
    }
}
