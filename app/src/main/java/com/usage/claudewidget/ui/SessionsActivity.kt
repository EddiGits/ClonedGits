package com.usage.claudewidget.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.usage.claudewidget.R
import com.usage.claudewidget.data.ChannelLink
import com.usage.claudewidget.data.ChannelLinks
import com.usage.claudewidget.data.ClaudeListFinder
import com.usage.claudewidget.data.SessionBook
import com.usage.claudewidget.data.SessionGroup
import com.usage.claudewidget.data.Storage
import kotlinx.coroutines.launch

/**
 * The pop-up behind the widget's menu button: the user's Claude Code sessions in their groups,
 * over the home screen. A window of its own, so the app itself doesn't open behind it.
 */
class SessionsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                // A tap beside the list closes it, as with any pop-up.
                Box(
                    modifier = Modifier.fillMaxSize().quietTap { finish() }.safeDrawingPadding(),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.86f)
                            .quietTap {}, // so a tap between the rows doesn't reach the one around it
                        shape = RoundedCornerShape(24.dp),
                    ) { SessionsList(close = { finish() }) }
                }
            }
        }
    }
}

@Composable
private fun Modifier.quietTap(onTap: () -> Unit): Modifier =
    clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onTap)

private const val LOOK_AGAIN_MS = 60 * 60 * 1000L

@Composable
private fun SessionsList(close: () -> Unit) {
    val context = LocalContext.current
    val storage = remember { Storage.get(context) }
    val scope = rememberCoroutineScope()

    var book by remember { mutableStateOf(storage.sessions) }
    var before by remember { mutableStateOf<SessionBook?>(null) }
    var editing by remember { mutableStateOf(false) }
    var opened by remember { mutableStateOf<String?>(null) }
    var looking by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    val channels = remember { ChannelLinks.offer(storage.channels, storage.knownChannels, storage.foundChannels) }

    fun change(new: SessionBook, undoable: String? = null) {
        before = if (undoable != null) book else null
        message = undoable
        book = new
        storage.sessions = new
    }

    suspend fun look() {
        val activity = context as? Activity ?: return
        if (looking) return
        looking = true
        before = null
        message = "Looking for your sessions on claude.ai…"
        try {
            message = when (val r = ClaudeListFinder.SESSIONS.find(activity)) {
                is ClaudeListFinder.Result.Found -> {
                    storage.sessionsLookedAt = System.currentTimeMillis()
                    val new = book.withFound(r.links)
                    val added = new.all.size - book.all.size
                    change(new)
                    if (added == 0) "No new sessions." else "Added $added new. Press Edit to sort them."
                }
                ClaudeListFinder.Result.NeedsLogin -> "Sign in to Claude in the ${context.getString(R.string.app_name)} app first."
                is ClaudeListFinder.Result.Nothing ->
                    "Found no sessions on claude.ai. Press Edit to paste them instead. (${r.detail})"
            }
        } finally {
            looking = false
        }
    }

    LaunchedEffect(Unit) {
        if (storage.isLoggedIn && System.currentTimeMillis() - storage.sessionsLookedAt > LOOK_AGAIN_MS) look()
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Claude Code", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(enabled = !looking, onClick = { scope.launch { look() } }) { Text("Find new") }
            TextButton(onClick = { editing = !editing; opened = null }) { Text(if (editing) "Done" else "Edit") }
            TextButton(onClick = close) { Text("✕") }
        }
        message?.let {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                before?.let { old -> TextButton(onClick = { change(old) }) { Text("Undo") } }
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Search sessions and channels") },
            singleLine = true,
            trailingIcon = { if (query.isNotEmpty()) TextButton(onClick = { query = "" }) { Text("✕") } },
            modifier = Modifier.fillMaxWidth(),
        )
        if (query.isNotBlank()) {
            val sessions = book.search(query.trim())
            val rooms = channels.filter { SessionBook.matches(it.name, query.trim()) }
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                if (sessions.isEmpty() && rooms.isEmpty()) item {
                    Text("Nothing with that name.", modifier = Modifier.padding(vertical = 16.dp))
                }
                items(sessions, key = { it.second.url }) { (group, session) ->
                    FoundRow(session.name, group.name) { open(context, session.url); close() }
                }
                items(rooms, key = { it.url }) { channel ->
                    FoundRow(channel.name, "Channel") { open(context, channel.url); close() }
                }
            }
        } else LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            if (book.groups.isEmpty()) item {
                Text("No sessions yet.", modifier = Modifier.padding(vertical = 16.dp))
            }
            book.groups.forEach { group ->
                item(key = "group " + group.name) {
                    GroupHeader(group, editing, onToggle = { change(book.toggle(group.name)) }, onChange = ::change, book = book)
                }
                if (!group.closed || editing) items(group.sessions, key = { it.url }) { session ->
                    SessionRow(
                        session, editing,
                        opened = opened == session.url,
                        onTap = {
                            if (editing) opened = if (opened == session.url) null else session.url
                            else { open(context, session.url); close() }
                        },
                    )
                    if (editing && opened == session.url) {
                        SessionEditor(session, group, book) { new, undo -> opened = null; change(new, undo) }
                    }
                }
            }
            if (editing) item(key = "add") { AddMore(book, ::change) }
        }
    }
}

@Composable
private fun FoundRow(name: String, where: String, onTap: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable { onTap() }.padding(horizontal = 8.dp, vertical = 10.dp)) {
        Text(name)
        Text(where, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun GroupHeader(
    group: SessionGroup,
    editing: Boolean,
    onToggle: () -> Unit,
    onChange: (SessionBook, String?) -> Unit,
    book: SessionBook,
) {
    var renaming by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(group.name) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(enabled = !editing) { onToggle() }.padding(top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${group.name} (${group.sessions.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            if (!editing) Text(if (group.closed) "▾" else "▴")
        }
        if (editing) Row {
            TextButton(onClick = { renaming = !renaming }) { Text("Rename") }
            TextButton(onClick = { onChange(book.shiftGroup(group.name, -1), null) }) { Text("▲") }
            TextButton(onClick = { onChange(book.shiftGroup(group.name, 1), null) }) { Text("▼") }
            TextButton(onClick = { onChange(book.removeGroup(group.name), "Group removed, its sessions are kept.") }) {
                Text("Delete group")
            }
        }
        if (editing && renaming) NameField(name, onChange = { name = it }) {
            renaming = false
            onChange(book.renameGroup(group.name, ChannelLinks.cleanName(name)), null)
        }
    }
}

@Composable
private fun SessionRow(session: ChannelLink, editing: Boolean, opened: Boolean, onTap: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onTap() }.padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(session.name, modifier = Modifier.weight(1f))
        if (editing) Text(if (opened) "▴" else "▾")
    }
}

@Composable
private fun SessionEditor(
    session: ChannelLink,
    group: SessionGroup,
    book: SessionBook,
    onChange: (SessionBook, String?) -> Unit,
) {
    var name by remember { mutableStateOf(session.name) }
    Column(Modifier.padding(start = 16.dp, bottom = 12.dp)) {
        NameField(name, onChange = { name = it }) {
            val clean = ChannelLinks.cleanName(name)
            if (clean.isNotEmpty()) onChange(book.rename(session.url, clean), null)
        }
        Row {
            TextButton(onClick = { onChange(book.shift(session.url, -1), null) }) { Text("▲") }
            TextButton(onClick = { onChange(book.shift(session.url, 1), null) }) { Text("▼") }
            TextButton(onClick = { onChange(book.remove(session.url), "Off your list. It's still in Claude.") }) {
                Text("Delete from list")
            }
        }
        val others = book.groups.filter { it.name != group.name }
        if (others.isNotEmpty()) Text("Move to", style = MaterialTheme.typography.bodySmall)
        others.forEach { other ->
            TextButton(onClick = { onChange(book.move(session.url, other.name), "Moved to ${other.name}.") }) { Text(other.name) }
        }
    }
}

@Composable
private fun NameField(value: String, onChange: (String) -> Unit, onSave: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            label = { Text("Name") },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onSave) { Text("Save") }
    }
}

/** New groups, and a pasted list for the sessions that a lookup doesn't find. */
@Composable
private fun AddMore(book: SessionBook, onChange: (SessionBook, String?) -> Unit) {
    var group by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("New group", style = MaterialTheme.typography.titleSmall)
        NameField(group, onChange = { group = it }) {
            onChange(book.addGroup(ChannelLinks.cleanName(group)), null)
            group = ""
        }
        Text("Paste sessions", style = MaterialTheme.typography.titleSmall)
        Text(
            "One to a line. A line like # Work starts a group.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("Name | https://claude.ai/code/session_…") },
            minLines = 3,
            maxLines = 8,
            modifier = Modifier.fillMaxWidth(),
        )
        problem?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        OutlinedButton(enabled = text.isNotBlank(), onClick = {
            val pasted = SessionBook.parse(text)
            if (pasted.badLines.isEmpty()) {
                problem = null
                text = ""
                onChange(book.withPasted(pasted.groups), "Added ${pasted.groups.sumOf { it.sessions.size }}.")
            } else {
                problem = "Not added. Check line ${pasted.badLines.joinToString(", ")}: it needs a name and a claude.ai address."
            }
        }) { Text("Add these") }
    }
}

/** In the Claude app where it takes the address, or else in the browser. */
private fun open(context: Context, url: String) {
    val view = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val tries = listOf(Intent(view).setPackage("com.anthropic.claude"), view)
    if (tries.none { runCatching { context.startActivity(it) }.isSuccess }) {
        Toast.makeText(context, "No app here can open this session.", Toast.LENGTH_LONG).show()
    }
}
