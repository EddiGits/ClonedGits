package com.usage.claudewidget.ui

import android.app.Activity
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.usage.claudewidget.data.ChannelImages
import com.usage.claudewidget.data.ChannelLink
import com.usage.claudewidget.data.ChannelLinks
import com.usage.claudewidget.data.ClaudeListFinder
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.widget.UsageWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val LOOK_AGAIN_MS = 24 * 60 * 60 * 1000L

/** Ready-made icons; any other emoji can be typed as the name. */
private val ICONS = listOf(
    "🏠", "💼", "💻", "📱", "🖥️", "⚙️", "🔧", "🤖",
    "🏥", "🩺", "📊", "📈", "📅", "✅", "📝", "📚",
    "💬", "📞", "📧", "🔔", "💰", "🛒", "✈️", "🚗",
    "👶", "❤️", "⭐", "🚀", "🎬", "🎵", "🎮", "🔒",
)

/**
 * Channels for the widget: looked up on claude.ai for the user to tick, or pasted by hand.
 * Nothing goes on the widget until a Save button is pressed, and the list stays on the phone.
 */
@Composable
fun ChannelsCard(signedIn: Boolean, lookNow: Boolean) {
    val context = LocalContext.current
    val storage = remember { Storage.get(context) }
    val scope = rememberCoroutineScope()

    var saved by remember { mutableStateOf(storage.channels) }
    var offered by remember { mutableStateOf(allChannels(storage)) }
    var icons by remember { mutableStateOf(storage.channelIcons) }
    var editing by remember { mutableStateOf<String?>(null) }
    var ticked by remember { mutableStateOf(storage.channels.map { it.url }.toSet()) }
    var text by remember { mutableStateOf(ChannelLinks.format(storage.channels)) }
    var looking by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    /** [links] go on the widget. A pasted list also sets the order, as it is written in one. */
    fun save(links: List<ChannelLink>, inThisOrder: Boolean) {
        storage.channelOrder = (if (inThisOrder) ChannelLinks.offer(links, offered) else offered).map { it.url }
        // Names stay known for the channels that go off the widget.
        storage.knownChannels = ChannelLinks.offer(links, saved, storage.knownChannels)
        storage.channels = links
        saved = links
        ticked = links.map { it.url }.toSet()
        offered = allChannels(storage)
        text = ChannelLinks.format(links)
        message = if (links.isEmpty()) "Channel buttons removed" else "Saved ${links.size}"
        scope.launch { UsageWidget.updateAll(context) }
    }

    /** Kept and shown on the widget at once; names, icons and ticks belong to the address, so they come along. */
    fun move(url: String, to: Int) {
        val untouched = text == ChannelLinks.format(saved)
        offered = ChannelLinks.move(offered, url, to)
        storage.channelOrder = offered.map { it.url }
        saved = ChannelLinks.arrange(saved, storage.channelOrder)
        storage.channels = saved
        if (untouched) text = ChannelLinks.format(saved)
        scope.launch { UsageWidget.updateAll(context) }
    }

    fun edit(link: ChannelLink, name: String, icon: String?) {
        val old = icons[link.url]
        if (old != icon) ChannelImages.delete(context, old)
        icons = if (icon == null) icons - link.url else icons + (link.url to icon)
        storage.channelIcons = icons
        val renamed = link.copy(name = name)
        storage.knownChannels = ChannelLinks.offer(listOf(renamed), storage.knownChannels)
        saved = saved.map { if (it.url == link.url) renamed else it }
        storage.channels = saved
        offered = allChannels(storage)
        text = ChannelLinks.format(saved)
        editing = null
        scope.launch { UsageWidget.updateAll(context) }
    }

    suspend fun look() {
        val activity = context as? Activity ?: return
        if (looking) return
        looking = true
        message = "Looking for your channels on claude.ai…"
        try {
            message = when (val r = ClaudeListFinder.CHANNELS.find(activity)) {
                is ClaudeListFinder.Result.Found -> {
                    storage.foundChannels = r.links
                    offered = allChannels(storage)
                    if (saved.isEmpty()) ticked = r.links.take(ChannelLinks.MAX).map { it.url }.toSet()
                    "Found ${r.links.size}. Tick the ones you want, then save."
                }
                ClaudeListFinder.Result.NeedsLogin -> "Sign in to Claude above first, then try again."
                is ClaudeListFinder.Result.Nothing ->
                    "Found no channels on claude.ai. You can paste them below instead. (${r.detail})"
            }
        } finally {
            looking = false
        }
    }

    // Once a day at most, as it loads a whole page.
    LaunchedEffect(signedIn) {
        if (signedIn && (lookNow || System.currentTimeMillis() - storage.foundChannelsAt > LOOK_AGAIN_MS)) look()
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Claude Duet channels", style = MaterialTheme.typography.titleMedium)

            if (offered.size > 1) Text("Drag ≡ to change the order.", style = MaterialTheme.typography.bodySmall)
            ChannelRows(
                offered, ticked, icons, editing,
                onTick = { ticked = if (it in ticked) ticked - it else ticked + it },
                onEdit = { editing = if (editing == it) null else it },
                onMove = ::move,
            ) { link -> ChannelEditor(link, icons[link.url], onSave = { name, icon -> edit(link, name, icon) }) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (offered.isNotEmpty()) {
                    Button(onClick = {
                        val picked = offered.filter { it.url in ticked }
                        if (picked.size > ChannelLinks.MAX) {
                            message = "The widget holds ${ChannelLinks.MAX} at most. Untick ${picked.size - ChannelLinks.MAX}."
                        } else save(picked, inThisOrder = false)
                    }) { Text("Save ticked") }
                }
                OutlinedButton(enabled = !looking, onClick = { scope.launch { look() } }) {
                    Text("Find my channels")
                }
            }
            message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }

            Text(
                "Or paste channels here, one to a line.",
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
                if (parsed.badLines.isEmpty()) save(parsed.links, inThisOrder = true)
                // Nothing is saved, so a half-read list never replaces a good one.
                else message = "Not saved. Check line ${parsed.badLines.joinToString(", ")}: " +
                    "it needs a name and a claude.ai/messages address, and ${ChannelLinks.MAX} lines are the most."
            }) { Text("Save this list") }
        }
    }
}

/** Everything to tick: on the widget now, then named before, then found on claude.ai; or as the user ordered them. */
private fun allChannels(storage: Storage): List<ChannelLink> = ChannelLinks.arrange(
    ChannelLinks.offer(storage.channels, storage.knownChannels, storage.foundChannels), storage.channelOrder,
)

/** One row for each channel, with a handle to drag it by; the arrows beside an open [editor] do the same. */
@Composable
internal fun ChannelRows(
    links: List<ChannelLink>,
    ticked: Set<String>,
    icons: Map<String, String>,
    editing: String?,
    onTick: (String) -> Unit,
    onEdit: (String) -> Unit,
    onMove: (String, Int) -> Unit,
    editor: @Composable (ChannelLink) -> Unit,
) {
    DragColumn(links, idOf = { it.url }, onMove = onMove) { link, handle ->
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier.weight(1f).clickable { onTick(link.url) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = link.url in ticked, onCheckedChange = { onTick(link.url) })
                    IconPreview(icons[link.url])
                    Text(link.name, modifier = Modifier.weight(1f))
                }
                TextButton(onClick = { onEdit(link.url) }) { Text("Edit") }
                // An open editor makes its row too tall to drag.
                if (links.size > 1 && editing == null) Box(
                    modifier = handle.size(44.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("≡", fontSize = 24.sp) }
            }
            if (editing == link.url) {
                val place = links.indexOf(link)
                if (links.size > 1) Row(modifier = Modifier.padding(start = 12.dp)) {
                    TextButton(enabled = place > 0, onClick = { onMove(link.url, place - 1) }) { Text("▲ Move up") }
                    TextButton(enabled = place < links.lastIndex, onClick = { onMove(link.url, place + 1) }) { Text("▼ Move down") }
                }
                editor(link)
            }
        }
    }
}

@Composable
private fun IconPreview(icon: String?) {
    val context = LocalContext.current
    val image = remember(icon) { ChannelImages.load(context, icon) }
    when {
        image != null -> Image(
            bitmap = image.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier.padding(end = 8.dp).size(28.dp),
        )
        icon != null && !ChannelImages.isImage(icon) -> Text(icon, fontSize = 20.sp, modifier = Modifier.padding(end = 8.dp))
    }
}

/** Name and icon of one channel. Nothing changes until Save. */
@Composable
private fun ChannelEditor(link: ChannelLink, current: String?, onSave: (String, String?) -> Unit) {
    val context: Context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(link.name) }
    var icon by remember { mutableStateOf(current) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun choose(new: String?) {
        // A picture picked just now and then replaced isn't used anywhere.
        if (icon != current) ChannelImages.delete(context, icon)
        icon = new
        problem = null
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val added = withContext(Dispatchers.IO) { ChannelImages.add(context, uri) }
            if (added != null) choose(added) else problem = "That picture couldn't be read."
        }
    }

    Column(Modifier.padding(start = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Name: text, one letter or an emoji") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Text("Icon, shown instead of the name", style = MaterialTheme.typography.bodySmall)
        ICONS.chunked(8).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth()) {
                row.forEach { emoji ->
                    val on = icon == emoji
                    Box(
                        modifier = Modifier.weight(1f)
                            .background(
                                if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                CircleShape,
                            )
                            .clickable { choose(emoji) }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(emoji, fontSize = 20.sp) }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { runCatching { picker.launch("image/*") } }) { Text("My picture") }
            if (icon != null) TextButton(onClick = { choose(null) }) { Text("No icon") }
            IconPreview(icon)
        }
        problem?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        val clean = ChannelLinks.cleanName(name)
        Button(enabled = clean.isNotEmpty(), onClick = { onSave(clean, icon) }) { Text("Save") }
    }
}
