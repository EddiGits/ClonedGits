package com.usage.claudewidget.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.usage.claudewidget.R
import com.usage.claudewidget.alert.Reminder
import com.usage.claudewidget.alert.Reminders
import com.usage.claudewidget.todo.Todo
import com.usage.claudewidget.todo.TodoChange
import com.usage.claudewidget.todo.TodoList
import kotlinx.coroutines.delay

internal val GREEN = Color(0xFF5FE0A0)
private val BLUE = Color(0xFFA5B4FF)

/** Done items that show; the older ones are still kept for a while. */
private const val DONE_SHOWN = 20

/** What just left the list, for as long as it can be taken back. */
private class Gone(val says: String, val undo: () -> Unit)

/** Everything in the pop-up. It keeps no list itself, so a test can draw it with made-up items. */
@Composable
internal fun TodoScreen(
    items: List<Todo>,
    /** Claude can change it too. */
    shared: Boolean,
    onChange: (TodoChange) -> Unit,
    /** "Today, 6:00 pm". */
    whenIs: (Long) -> String,
    pickTime: (start: Long, onPicked: (Long) -> Unit) -> Unit,
    close: () -> Unit,
    now: () -> Long = System::currentTimeMillis,
    /** Those of the calendar, above the list. */
    reminders: List<Reminders.Coming> = emptyList(),
    onReminderDone: (Reminder) -> Unit = {},
    onReminderUndone: (Reminder) -> Unit = {},
    onReminderOpen: (Reminder) -> Unit = {},
    /** Asks for the calendar where it isn't allowed yet; null where there is nothing to ask. */
    onAllowCalendar: (() -> Unit)? = null,
    /** Why there are none from the calendar, where something is wrong with it. */
    trouble: String? = null,
    onTrouble: () -> Unit = {},
) {
    var editing by remember { mutableStateOf<Todo?>(null) }
    var gone by remember { mutableStateOf<Gone?>(null) }
    val colors = MaterialTheme.colorScheme
    val open = TodoList.open(items)
    val done = TodoList.done(items)

    BackHandler(enabled = editing != null) { editing = null }
    LaunchedEffect(gone) {
        if (gone != null) {
            delay(8_000)
            gone = null
        }
    }

    Box(Modifier.fillMaxWidth().glow(Glow.TODO)) {
        Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) {
            Row(Modifier.fillMaxWidth().height(76.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    PopupTitle("To do", Modifier)
                    val today = done.count { TodoList.daysAway(it.done ?: 0L, now()) == 0L }
                    Text(
                        listOfNotNull(
                            when (reminders.size) {
                                0 -> null
                                1 -> "1 reminder"
                                else -> "${reminders.size} reminders"
                            },
                            if (open.isEmpty()) "Nothing left" else "${open.size} left", "$today done today".takeIf { today > 0 },
                        ).joinToString(" · "),
                        fontSize = 13.sp, color = colors.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp),
                    )
                }
                IconTap(R.drawable.ic_close, "Close", round = true, onClick = close)
            }
            Column(Modifier.weight(1f, fill = false).clip(RoundedCornerShape(22.dp)).verticalScroll(rememberScrollState())) {
                if (onAllowCalendar != null) Notice("Allow the calendar once, and your reminders show here", BLUE, onAllowCalendar)
                if (trouble != null) Notice(trouble, colors.primary, onTrouble)
                if (reminders.isNotEmpty()) {
                    PartLabel("Reminders")
                    reminders.forEach { c ->
                        TodoRow(
                            Todo("", c.reminder.title, c.at), whenIs, now(), Modifier.padding(bottom = 8.dp), handle = null,
                            tint = BLUE,
                            onTick = {
                                onReminderDone(c.reminder)
                                gone = Gone("Done: ${c.reminder.title}") { onReminderUndone(c.reminder) }
                            },
                        ) { onReminderOpen(c.reminder) }
                    }
                    PartLabel("To-do list")
                }
                if (items.isEmpty()) Box(Modifier.padding(start = 8.dp, bottom = 8.dp)) {
                    Quiet(if (shared) "Nothing here yet. Add something below, or tell Claude what to put on it." else "Nothing here yet. Add something below.")
                }
                DragColumn(
                    open, idOf = { it.id }, onMove = { id, to -> onChange(TodoList.moved(items, id, to)) },
                    gap = 8.dp, held = colors.surfaceContainerHighest, shape = RoundedCornerShape(22.dp),
                ) { t, handle ->
                    TodoRow(t, whenIs, now(), Modifier, handle.takeIf { open.size > 1 }, onTick = { onChange(TodoChange.Tick(t.id, now())) }) { editing = t }
                }
                done.take(DONE_SHOWN).forEach { t ->
                    TodoRow(t, whenIs, now(), Modifier.padding(bottom = 8.dp), handle = null, onTick = { onChange(TodoChange.Tick(t.id, null)) }) { editing = t }
                }
            }
            gone?.let { g ->
                MessageBar(g.says, onUndo = {
                    g.undo()
                    gone = null
                }, Modifier)
            }
            AddField(onAdd = { onChange(TodoChange.Add(Todo(TodoList.newId(), it))) }, onAddWithTime = { editing = Todo("", it, TodoList.usualTimes(now()).first().second) })
        }
        editing?.let { t ->
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.55f)).quietTap { editing = null })
            SheetCard(Modifier.align(Alignment.BottomCenter)) {
                TodoEditor(
                    t, whenIs, pickTime, now(),
                    onSave = { title, at ->
                        onChange(if (t.id.isEmpty()) TodoChange.Add(Todo(TodoList.newId(), title, at)) else TodoChange.Edit(t.id, title, at))
                        editing = null
                    },
                    onRemove = {
                        val next = items.getOrNull(items.indexOfFirst { it.id == t.id } + 1)?.id
                        // Back as a new item, since the sender takes no removed one back.
                        gone = Gone("Removed ${t.title}") { onChange(TodoChange.Add(t.copy(id = TodoList.newId()), before = next)) }
                        onChange(TodoChange.Remove(t.id))
                        editing = null
                    },
                )
            }
        }
    }
}

@Composable
private fun Notice(text: String, color: Color, onTap: () -> Unit) = Text(
    text, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface,
    modifier = Modifier.padding(bottom = 8.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(color.copy(alpha = 0.2f)).clickable(onClick = onTap).padding(16.dp),
)

@Composable
private fun PartLabel(text: String) = Text(
    text, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(start = 8.dp, top = 2.dp, bottom = 8.dp),
)

/** [handle] is null where the row can't be dragged. */
@Composable
private fun TodoRow(
    t: Todo, whenIs: (Long) -> String, now: Long, modifier: Modifier, handle: Modifier?, onTick: () -> Unit, tint: Color = Color.Transparent, onTap: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val done = t.done != null
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(cardColor())
            .background(Brush.horizontalGradient(listOf(tint.copy(alpha = tint.alpha * 0.22f), tint.copy(alpha = 0f))))
            .clickable(onClick = onTap).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The tap reaches further than the circle.
        Box(Modifier.size(52.dp).clip(CircleShape).clickable(onClick = onTick), contentAlignment = Alignment.Center) {
            val round = Modifier.size(24.dp)
            if (done) Box(round.background(GREEN.onScreen(), CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_check), "Done; tap to open it again", tint = colors.background, modifier = Modifier.size(17.dp))
            } else Box(round.border(2.dp, colors.onSurfaceVariant, CircleShape))
        }
        Column(Modifier.weight(1f).padding(top = 9.dp, bottom = 9.dp, end = if (handle == null) 14.dp else 0.dp)) {
            Text(
                t.title, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis,
                color = if (done) colors.onSurfaceVariant else colors.onSurface, textDecoration = if (done) TextDecoration.LineThrough else null,
            )
            if (t.at != null && !done) Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                val color = if (t.at < now) colors.primary else BLUE.onScreen()
                Icon(painterResource(R.drawable.ic_bell), null, tint = color, modifier = Modifier.size(13.dp))
                Text(whenIs(t.at), fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, color = color, modifier = Modifier.padding(start = 5.dp))
            }
        }
        if (handle != null) Box(handle.size(48.dp), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_drag), "Drag to another place", tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun AddField(onAdd: (String) -> Unit, onAddWithTime: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var text by remember { mutableStateOf("") }
    val clean = TodoList.cleanTitle(text)
    fun take(use: (String) -> Unit) {
        if (clean.isNotEmpty()) {
            use(clean)
            text = ""
        }
    }
    Row(
        Modifier.padding(top = 6.dp).fillMaxWidth().heightIn(min = 52.dp).background(colors.onSurface.copy(alpha = 0.09f), RoundedCornerShape(26.dp))
            .padding(start = 16.dp, end = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (clean.isEmpty()) Icon(painterResource(R.drawable.ic_add), null, tint = GREEN.onScreen(), modifier = Modifier.padding(end = 10.dp).size(20.dp))
        Box(Modifier.weight(1f).padding(vertical = 12.dp)) {
            if (text.isEmpty()) Text("Add something to do", fontSize = 16.sp, color = colors.onSurfaceVariant)
            BasicTextField(
                text, { text = it }, maxLines = 4, modifier = Modifier.fillMaxWidth(),
                textStyle = TextStyle(color = colors.onSurface, fontSize = 16.sp), cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                // The keyboard stays, for the next one.
                keyboardActions = KeyboardActions(onDone = { take(onAdd) }),
            )
        }
        if (clean.isNotEmpty()) {
            IconTap(R.drawable.ic_bell, "Add with a time", BLUE.onScreen()) { take(onAddWithTime) }
            Box(Modifier.size(42.dp).clip(CircleShape).background(GREEN.onScreen()).clickable { take(onAdd) }, contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_add), "Add", tint = colors.background, modifier = Modifier.size(22.dp))
            }
        }
    }
}

/** An item with an empty id is a new one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TodoEditor(
    t: Todo, whenIs: (Long) -> String, pickTime: (Long, (Long) -> Unit) -> Unit, now: Long,
    onSave: (String, Long?) -> Unit, onRemove: () -> Unit,
) {
    var title by remember(t.id) { mutableStateOf(t.title) }
    var at by remember(t.id) { mutableStateOf(t.at) }
    val clean = TodoList.cleanTitle(title)
    Title(if (t.id.isEmpty()) "Add with a time" else "Change it")
    Field("What", title) { title = it }
    Text(
        at?.let { "Comes up ${whenIs(it)}" } ?: "No time", fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
        color = if (at == null) MaterialTheme.colorScheme.onSurfaceVariant else BLUE.onScreen(), modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
    )
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TodoList.usualTimes(now).forEach { (name, time) -> Chip(name, null, picked = at == time) { at = time } }
        Chip("Another time", null, picked = false) { pickTime(at ?: now) { at = it } }
        if (at != null) Chip("No time", null, picked = false) { at = null }
    }
    Button(
        enabled = clean.isNotEmpty(), onClick = { onSave(clean, at) }, modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
    ) { Text(if (t.id.isEmpty()) "Add" else "Save") }
    if (t.id.isNotEmpty()) Option(R.drawable.ic_bin, "Take it off the list", MaterialTheme.colorScheme.primary, onRemove)
}
