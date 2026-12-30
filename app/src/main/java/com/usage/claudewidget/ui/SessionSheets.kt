package com.usage.claudewidget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.usage.claudewidget.R
import com.usage.claudewidget.data.ChannelLink
import com.usage.claudewidget.data.ChannelLinks
import com.usage.claudewidget.data.SessionBook

@Composable
internal fun SheetCard(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.padding(8.dp).fillMaxWidth().heightIn(max = 620.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(26.dp))
            .quietTap {}
            .verticalScroll(rememberScrollState())
            .padding(bottom = 10.dp),
    ) {
        Box(
            Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp).size(width = 40.dp, height = 4.dp)
                .background(MaterialTheme.colorScheme.outline, CircleShape)
        )
        content()
    }
}

@Composable
internal fun SheetContent(
    sheet: Sheet,
    book: SessionBook,
    go: (Sheet?) -> Unit,
    onChange: (SessionBook, String?) -> Unit,
    onSelect: (String) -> Unit,
    /** Sessions that were picked together have moved. */
    onMoved: () -> Unit,
    onLoadFile: () -> Unit,
    onFind: () -> Unit,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    copied: () -> String?,
    onOpen: (String) -> Unit,
) = key(sheet) { // so that one sheet's fields never show in the next one
    when (sheet) {
        is Sheet.OfSession -> {
            val session = book.all.firstOrNull { it.url == sheet.url }
            if (session != null) SessionOptions(session, book, go, onChange, onSelect, onCopy, onShare, onOpen)
        }
        is Sheet.OfGroup -> GroupOptions(sheet.name, book, go, onChange)
        Sheet.Add -> {
            Title("Add")
            Option(R.drawable.ic_code, "A session") { go(Sheet.Edit(null, "", "", SessionBook.UNSORTED)) }
            Option(R.drawable.ic_folder, "A group") { go(Sheet.NewGroup()) }
            Option(R.drawable.ic_copy, "A list you copied") { go(Sheet.Paste(copied().orEmpty())) }
            Option(R.drawable.ic_note, "A My Sessions backup file", onClick = onLoadFile)
        }
        Sheet.More -> {
            Title("Your list")
            Option(R.drawable.ic_refresh, "Find new sessions", onClick = onFind)
            Option(R.drawable.ic_collapse, "Close all groups") { onChange(book.closeAll(true), null) }
            Option(R.drawable.ic_expand, "Open all groups") { onChange(book.closeAll(false), null) }
            Option(R.drawable.ic_copy, "Copy the whole list") { onCopy(book.toText()) }
            Note("Hold a session or a group to drag it, or keep still for its options.")
        }
        is Sheet.Edit -> EditSession(sheet, book, onChange)
        is Sheet.NewGroup -> NameSheet("New group", "", "Create", taken = { name -> book.groups.any { it.name == name } }) { name ->
            onChange(book.addGroup(name).move(sheet.move, name), if (sheet.move.isEmpty()) "Added $name" else "Moved to $name")
            if (sheet.move.isNotEmpty()) onMoved()
        }
        is Sheet.RenameGroup -> NameSheet("Rename group", sheet.name, "Save", taken = { name -> name != sheet.name && book.groups.any { it.name == name } }) { name ->
            onChange(book.renameGroup(sheet.name, name), "Renamed")
        }
        is Sheet.MoveTo -> {
            Title("Move ${sheet.urls.size} to")
            GroupChips(book, except = null, onNew = { go(Sheet.NewGroup(sheet.urls)) }) { name ->
                onChange(book.move(sheet.urls, name), "Moved ${sheet.urls.size} to $name")
                onMoved()
            }
        }
        is Sheet.Paste -> PasteList(sheet.text, book, onChange)
    }
}

@Composable
private fun SessionOptions(
    session: ChannelLink,
    book: SessionBook,
    go: (Sheet?) -> Unit,
    onChange: (SessionBook, String?) -> Unit,
    onSelect: (String) -> Unit,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    onOpen: (String) -> Unit,
) {
    val url = session.url
    val group = book.groupOf(url)
    val linked = !SessionBook.isWaiting(url)
    Title(session.name)
    Text(
        listOfNotNull(group, book.otherName(session)?.let { "In Claude: $it" }).joinToString(" · "),
        fontSize = 13.sp, color = book.colorOf(group).onScreen(), modifier = Modifier.padding(horizontal = 18.dp),
    )
    Note("Move to")
    GroupChips(book, except = group, onNew = { go(Sheet.NewGroup(setOf(url))) }) { onChange(book.move(url, it), "Moved to $it") }
    if (linked) Option(R.drawable.ic_open, "Open") { onOpen(url) }
    Option(R.drawable.ic_edit, if (linked) "Edit name or link" else "Add its link") { go(Sheet.Edit(url, session.name, if (linked) url else "", group)) }
    Option(R.drawable.ic_pin, if (url in book.pinned) "Unpin" else "Pin to the top of its group") { onChange(book.pin(url), if (url in book.pinned) "Unpinned" else "Pinned") }
    Option(R.drawable.ic_check, "Select several") { onSelect(url) }
    if (linked) {
        Option(R.drawable.ic_copy, "Copy the link") { onCopy(url) }
        Option(R.drawable.ic_share, "Share the link") { onShare(url) }
    }
    Option(R.drawable.ic_hide, if (url in book.hidden) "Show again" else "Hide") { onChange(book.hide(url), if (url in book.hidden) "Shown again" else "Hidden") }
    if (group != SessionBook.ARCHIVED) Option(R.drawable.ic_archive, "Archive") { onChange(book.move(url, SessionBook.ARCHIVED), "Archived") }
    Option(R.drawable.ic_bin, "Remove from this list", MaterialTheme.colorScheme.primary) {
        onChange(book.remove(url), if (linked) "Off your list. It's still in Claude." else "Off your list.")
    }
}

@Composable
private fun GroupOptions(name: String, book: SessionBook, go: (Sheet?) -> Unit, onChange: (SessionBook, String?) -> Unit) {
    val group = book.groups.firstOrNull { it.name == name } ?: return
    val own = name == SessionBook.UNSORTED || name == SessionBook.ARCHIVED
    Title(name)
    if (!own) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            GROUP_COLORS.forEachIndexed { i, color ->
                Box(
                    Modifier.size(34.dp).clip(CircleShape).clickable { onChange(book.color(name, i), "Color changed") }
                        .border(2.dp, if (book.colorOf(name) == color) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                        .padding(5.dp).background(color, CircleShape)
                )
            }
        }
        Option(R.drawable.ic_edit, "Rename") { go(Sheet.RenameGroup(name)) }
    }
    Option(R.drawable.ic_add, "Add a session here") { go(Sheet.Edit(null, "", "", name)) }
    Option(R.drawable.ic_sort, "Sort A to Z") { onChange(book.sort(name), "Sorted $name") }
    if (!own) {
        Option(R.drawable.ic_pin, if (group.pinned) "Unpin" else "Pin to the top") { onChange(book.pinGroup(name), if (group.pinned) "Unpinned" else "Pinned") }
        val at = book.groups.indexOf(group)
        if (at > 0) Option(R.drawable.ic_up, "Move up") { onChange(book.shiftGroup(name, -1), "Moved $name") }
        if (at < book.groups.lastIndex) Option(R.drawable.ic_down, "Move down") { onChange(book.shiftGroup(name, 1), "Moved $name") }
    }
    Option(R.drawable.ic_hide, if (group.hidden) "Show again" else "Hide") { onChange(book.hideGroup(name), if (group.hidden) "Shown again" else "Hidden") }
    if (name != SessionBook.UNSORTED) Option(R.drawable.ic_bin, "Delete group", MaterialTheme.colorScheme.primary) {
        onChange(book.removeGroup(name), if (group.sessions.isEmpty()) "Deleted $name" else "Deleted $name. Its sessions are kept.")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GroupChips(book: SessionBook, except: String?, onNew: () -> Unit, onPick: (String) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        book.shown(withHidden = true).map { it.name }.filter { it != except && it != SessionBook.ARCHIVED && it != SessionBook.UNSORTED }
            .forEach { Chip(it, book.colorOf(it), picked = false) { onPick(it) } }
        Chip("+ New group", null, picked = false, onClick = onNew)
    }
}

@Composable
internal fun Chip(text: String, color: Color?, picked: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.height(36.dp).clip(CircleShape).background(if (picked) colors.primary.copy(alpha = 0.25f) else colors.surfaceContainerHighest)
            .clickable(onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (color != null) Box(Modifier.size(10.dp).background(color, CircleShape))
        Text(text, fontSize = 14.sp, color = if (color == null) colors.primary else colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditSession(sheet: Sheet.Edit, book: SessionBook, onChange: (SessionBook, String?) -> Unit) {
    var name by remember { mutableStateOf(sheet.name) }
    var link by remember { mutableStateOf(sheet.link) }
    var group by remember { mutableStateOf(sheet.group) }
    var problem by remember { mutableStateOf<String?>(null) }
    Title(if (sheet.url == null) "Add a session" else "Edit session")
    Field("Name", name) { name = it }
    Field("Link from claude.ai", link) { link = it }
    if (sheet.url == null) FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        (book.groups.map { it.name } + SessionBook.UNSORTED).distinct().forEach { Chip(it, book.colorOf(it), picked = it == group) { group = it } }
    }
    problem?.let { Note(it) }
    SheetButton("Save", name.isNotBlank()) {
        val clean = ChannelLinks.cleanName(name)
        val address = SessionBook.addressIn(link)
        val url = address ?: SessionBook.waitingFor(clean)
        when {
            clean.isEmpty() -> problem = "It needs a name."
            address == null && link.isNotBlank() -> problem = "That isn't a claude.ai link."
            url != sheet.url && book.all.any { it.url == url } -> problem = "It's in your list already, in ${book.groupOf(url)}."
            sheet.url == null -> onChange(book.add(ChannelLink(clean, url), group), "Added to $group")
            else -> onChange(book.edit(sheet.url, clean, url), "Saved")
        }
    }
}

@Composable
private fun NameSheet(title: String, start: String, button: String, taken: (String) -> Boolean, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf(start) }
    val clean = ChannelLinks.cleanName(name)
    Title(title)
    Field("Name", name) { name = it }
    if (taken(clean)) Note("There is a group with that name.")
    SheetButton(button, clean.isNotEmpty() && !taken(clean)) { onDone(clean) }
}

@Composable
private fun PasteList(start: String, book: SessionBook, onChange: (SessionBook, String?) -> Unit) {
    // Whatever else was copied last is no list.
    var text by remember { mutableStateOf(start.takeIf { t -> SessionBook.read(t).groups.any { it.sessions.isNotEmpty() } }.orEmpty()) }
    val read = remember(text) { SessionBook.read(text) }
    val count = read.groups.sumOf { it.sessions.size }
    Title("Add a list")
    Note("One session to a line, as Name | link. A line like # Work starts a group. A name alone waits for its link.")
    OutlinedTextField(
        value = text, onValueChange = { text = it }, minLines = 4, maxLines = 8,
        label = { Text("Your list") }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    )
    if (read.badLines.isNotEmpty()) Note("Check line ${read.badLines.take(5).joinToString(", ")}: it needs a name and a claude.ai link.")
    val groups = read.groups.count { it.name != SessionBook.UNSORTED }
    SheetButton(
        if (count == 0 && groups == 0) "Add" else "Add $count sessions" + if (groups > 0) " in $groups groups" else "",
        (count > 0 || groups > 0) && read.badLines.isEmpty(),
    ) { onChange(book.withPasted(read.groups), "Added $count sessions") }
}

@Composable
internal fun Title(text: String) = Text(
    text, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
    modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 2.dp),
)

@Composable
private fun Note(text: String) = Text(
    text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
)

@Composable
internal fun Field(label: String, value: String, onChange: (String) -> Unit) = OutlinedTextField(
    value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
)

@Composable
private fun SheetButton(text: String, enabled: Boolean, onClick: () -> Unit) =
    Button(enabled = enabled, onClick = onClick, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) { Text(text) }

@Composable
internal fun Option(iconRes: Int, text: String, color: Color = MaterialTheme.colorScheme.onSurface, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp).height(44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val plain = color == MaterialTheme.colorScheme.onSurface
        Icon(painterResource(iconRes), null, tint = if (plain) MaterialTheme.colorScheme.onSurfaceVariant else color, modifier = Modifier.size(20.dp))
        Text(text, fontSize = 15.sp, color = color)
    }
}
