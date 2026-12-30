package com.usage.claudewidget.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.usage.claudewidget.R
import com.usage.claudewidget.data.ChannelLink
import com.usage.claudewidget.data.SessionBook
import com.usage.claudewidget.data.SessionGroup
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Light enough for a dark pop-up; [onScreen] deepens them for a light one. */
internal val GROUP_COLORS = listOf(
    0xFFF0935C, 0xFF8DB8F5, 0xFF86CF9C, 0xFFC0A2F2, 0xFFF29ABD, 0xFF77CCD6, 0xFFE3C162, 0xFFB8B5AC,
).map { Color(it) }

/** The user's own pick, or else one by the group's place, so that neighbors differ. */
internal fun SessionBook.colorOf(group: String): Color {
    val at = groups.indexOfFirst { it.name == group }
    if (group == SessionBook.UNSORTED || group == SessionBook.ARCHIVED || at < 0) return GROUP_COLORS.last()
    return GROUP_COLORS[groups[at].color ?: ((at * 3 + 1) % (GROUP_COLORS.size - 1))]
}

/** What the sheet at the bottom shows. */
internal sealed interface Sheet {
    data class OfSession(val url: String) : Sheet
    data class OfGroup(val name: String) : Sheet
    data object Add : Sheet
    data object More : Sheet
    /** [url] is null for a new session. */
    data class Edit(val url: String?, val name: String, val link: String, val group: String) : Sheet
    data class NewGroup(val move: Set<String> = emptySet()) : Sheet
    data class RenameGroup(val name: String) : Sheet
    data class MoveTo(val urls: Set<String>) : Sheet
    data class Paste(val text: String) : Sheet
}

private const val GROUP = "group "
private const val SESSION = "session "

/** Everything in the pop-up. It keeps nothing itself, so a test can draw it with made-up sessions. */
@Composable
internal fun SessionsScreen(
    book: SessionBook,
    channels: List<ChannelLink>,
    message: String?,
    looking: Boolean,
    /** A shared or loaded text that may hold sessions. */
    offered: String?,
    onOfferedDone: () -> Unit,
    /** With words, the change can be undone. */
    onChange: (SessionBook, String?) -> Unit,
    onUndo: (() -> Unit)?,
    onMessageGone: () -> Unit,
    onFind: () -> Unit,
    onLoadFile: () -> Unit,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    copied: () -> String?,
    onOpen: (String) -> Unit,
    close: () -> Unit,
) {
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var selected by remember { mutableStateOf<Set<String>?>(null) }
    var withHidden by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    val hold = remember { Hold(list) }
    val haptics = LocalHapticFeedback.current
    val q = query.trim()

    BackHandler(enabled = sheet != null || selected != null || q.isNotEmpty()) {
        if (sheet != null) sheet = null else if (selected != null) selected = null else query = ""
    }
    LaunchedEffect(offered) {
        val text = offered ?: return@LaunchedEffect
        val read = SessionBook.read(text)
        val links = read.groups.flatMap { it.sessions }.filterNot { SessionBook.isWaiting(it.url) }
        val one = links.singleOrNull()?.takeIf { read.groups.size == 1 }
        val bare = SessionBook.addressIn(text)
        sheet = when {
            one != null -> Sheet.Edit(null, one.name, one.url, SessionBook.UNSORTED)
            bare != null && links.isEmpty() -> Sheet.Edit(null, "", bare, SessionBook.UNSORTED)
            else -> Sheet.Paste(text)
        }
        onOfferedDone()
    }
    LaunchedEffect(message, looking) {
        if (message != null && !looking) {
            delay(if (message.length > 120) 30_000 else 8000)
            onMessageGone()
        }
    }

    fun tap(url: String) {
        val now = selected
        when {
            now != null -> selected = if (url in now) now - url else now + url
            SessionBook.isWaiting(url) -> book.all.firstOrNull { it.url == url }?.let { s ->
                sheet = Sheet.Edit(url, s.name, "", book.groupOf(url))
            }
            else -> onOpen(url)
        }
    }

    fun drop(key: String, over: String, low: Boolean) {
        val shown = book.shown(withHidden)
        val overGroup = if (over.startsWith(GROUP)) over.removePrefix(GROUP) else book.groupOf(over.removePrefix(SESSION))
        if (key.startsWith(GROUP)) {
            val name = key.removePrefix(GROUP)
            if (name != overGroup && overGroup.isNotEmpty()) onChange(book.placeGroup(name, overGroup), "Moved $name")
            return
        }
        val url = key.removePrefix(SESSION)
        val rows = shown.firstOrNull { it.name == overGroup }?.sessions ?: return
        val next = if (over.startsWith(GROUP)) rows.firstOrNull { it.url != url }?.url else {
            val at = rows.indexOfFirst { it.url == over.removePrefix(SESSION) }
            rows.getOrNull(if (low) at + 1 else at)?.url
        }
        if (next == url) return
        val new = book.place(url, overGroup, next)
        if (new != book) onChange(new, "Moved to $overGroup")
    }

    Box(Modifier.fillMaxSize().glow(Glow.SESSIONS)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            val picked = selected
            if (picked == null) TopRow(looking, onFind, { sheet = Sheet.Add }, { sheet = Sheet.More }, close)
            else Row(Modifier.fillMaxWidth().height(60.dp), verticalAlignment = Alignment.CenterVertically) {
                IconTap(R.drawable.ic_close, "Stop selecting") { selected = null }
                Text("${picked.size} selected", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(start = 6.dp))
                TextButton(enabled = picked.isNotEmpty(), onClick = { sheet = Sheet.MoveTo(picked) }) { Text("Move to…") }
                TextButton(enabled = picked.isNotEmpty(), onClick = {
                    onChange(picked.fold(book) { b, url -> b.remove(url) }, "${picked.size} off your list. They're still in Claude.")
                    selected = null
                }) { Text("Remove") }
            }
            SearchField(query) { query = it }
            Spacer(Modifier.height(8.dp))

            val groups = if (q.isEmpty()) book.shown(withHidden) else emptyList()
            val found = if (q.isEmpty()) emptyList() else book.search(q)
            val rooms = if (q.isEmpty()) emptyList() else channels.filter { SessionBook.matches(it.name, q) }
            ScrollAtTheEdges(hold)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    state = list,
                    modifier = Modifier.fillMaxSize().holdRows(
                        hold,
                        canDrag = q.isEmpty() && selected == null,
                        onHeld = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                        onOptions = { key ->
                            if (key.startsWith(GROUP)) sheet = Sheet.OfGroup(key.removePrefix(GROUP))
                            else if (key.startsWith(SESSION)) sheet = Sheet.OfSession(key.removePrefix(SESSION))
                        },
                        onDrop = ::drop,
                    ),
                ) {
                    if (q.isNotEmpty()) {
                        if (found.isEmpty() && rooms.isEmpty()) item { Quiet("Nothing with that name.") }
                        items(found, key = { SESSION + it.second.url }) { (group, s) ->
                            SessionRow(s, group.name, book.colorOf(group.name), selected?.contains(s.url), s.url in book.pinned) { tap(s.url) }
                        }
                        items(rooms, key = { "channel " + it.url }) { c ->
                            SessionRow(c, "Channel", MaterialTheme.colorScheme.primary, null, false, R.drawable.ic_chat) { onOpen(c.url) }
                        }
                    } else {
                        if (book.groups.isEmpty()) item {
                            Quiet("No sessions yet. The round arrow looks for them on claude.ai, and + adds a list you copied.")
                        }
                        groups.forEach { g ->
                            val open = !g.closed && g.sessions.isNotEmpty()
                            item(key = GROUP + g.name) {
                                Marked(hold, GROUP + g.name, Modifier.padding(top = 8.dp).cardPart(book.colorOf(g.name), first = true, last = !open)) {
                                    GroupRow(
                                        g, book.colorOf(g.name),
                                        onTap = { onChange(book.toggle(g.name), null) },
                                        onAdd = { sheet = Sheet.Edit(null, "", "", g.name) },
                                    )
                                }
                            }
                            if (open) items(g.sessions, key = { SESSION + it.url }) { s ->
                                Marked(hold, SESSION + s.url, Modifier.cardPart(book.colorOf(g.name), first = false, last = s == g.sessions.last())) {
                                    SessionRow(
                                        s, if (SessionBook.isWaiting(s.url)) "No link yet" else book.otherName(s), book.colorOf(g.name),
                                        selected?.contains(s.url), s.url in book.pinned, dim = s.url in book.hidden || g.hidden,
                                    ) { tap(s.url) }
                                }
                            }
                        }
                        if (book.hiddenCount > 0 || withHidden || book.groups.any { it.hidden }) item(key = "hidden") {
                            TextButton(onClick = { withHidden = !withHidden }) {
                                Text(if (withHidden) "Leave out the hidden ones" else "Show hidden (${book.hiddenCount})")
                            }
                        }
                    }
                    item(key = "end") { Spacer(Modifier.height(72.dp)) }
                }
                Ghost(hold, book)
            }
        }
        if (message != null && sheet == null) MessageBar(message, onUndo, Modifier.align(Alignment.BottomCenter))
        sheet?.let { now ->
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).quietTap { sheet = null })
            SheetCard(Modifier.align(Alignment.BottomCenter)) {
                SheetContent(
                    now, book,
                    go = { sheet = it },
                    onChange = { new, words -> sheet = null; onChange(new, words) },
                    onSelect = { selected = setOf(it); sheet = null; query = "" },
                    onMoved = { selected = null },
                    onLoadFile = { sheet = null; onLoadFile() },
                    onFind = { sheet = null; onFind() },
                    onCopy = { sheet = null; onCopy(it) },
                    onShare = { sheet = null; onShare(it) },
                    copied = copied, onOpen = onOpen,
                )
            }
        }
    }
}

internal fun SessionBook.groupOf(url: String): String =
    groups.firstOrNull { g -> g.sessions.any { it.url == url } }?.name.orEmpty()

@Composable
private fun TopRow(looking: Boolean, onFind: () -> Unit, onAdd: () -> Unit, onMore: () -> Unit, close: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(60.dp), verticalAlignment = Alignment.CenterVertically) {
        PopupTitle("Claude Code", Modifier.weight(1f))
        IconTap(R.drawable.ic_refresh, "Find new sessions", if (looking) MaterialTheme.colorScheme.primary else null, round = true) { if (!looking) onFind() }
        IconTap(R.drawable.ic_add, "Add", MaterialTheme.colorScheme.onSurface, round = true, onClick = onAdd)
        IconTap(R.drawable.ic_more, "More", MaterialTheme.colorScheme.onSurface, round = true, onClick = onMore)
        IconTap(R.drawable.ic_close, "Close", round = true, onClick = close)
    }
}

/** [round] puts it on a round spot, a little smaller than what takes the tap. */
@Composable
internal fun IconTap(iconRes: Int, description: String, tint: Color? = null, size: Dp = 42.dp, round: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(size).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        if (round) Box(Modifier.size(size - 6.dp).background(colors.onSurface.copy(alpha = 0.09f), CircleShape))
        Icon(painterResource(iconRes), description, tint = tint ?: colors.onSurfaceVariant, modifier = Modifier.size(if (round) 19.dp else 21.dp))
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().height(46.dp).background(colors.onSurface.copy(alpha = 0.09f), CircleShape).padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_search), null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Box(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            if (query.isEmpty()) Text("Search sessions and channels", fontSize = 15.sp, color = colors.onSurfaceVariant)
            BasicTextField(
                query, onChange, singleLine = true, modifier = Modifier.fillMaxWidth(),
                textStyle = TextStyle(color = colors.onSurface, fontSize = 15.sp), cursorBrush = SolidColor(colors.primary),
            )
        }
        if (query.isNotEmpty()) IconTap(R.drawable.ic_close, "Clear") { onChange("") }
    }
}

/** A group's rows look like one card in its color, though the list draws them one by one. */
@Composable
private fun Modifier.cardPart(color: Color, first: Boolean, last: Boolean): Modifier {
    val r = 24.dp
    val shape = if (first || last) RoundedCornerShape(if (first) r else 0.dp, if (first) r else 0.dp, if (last) r else 0.dp, if (last) r else 0.dp) else RectangleShape
    // From side to side, so that the parts of a card meet without a seam.
    return this.clip(shape).background(cardColor()).background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.2f), color.copy(alpha = 0f))))
}

/** Shows where a dragged row would go: a line above or below this one, or a frame around a group. */
@Composable
private fun Marked(hold: Hold, key: String, modifier: Modifier, content: @Composable () -> Unit) {
    val mark by remember(hold, key) {
        derivedStateOf {
            val held = hold.key
            if (!hold.moving || held == null || held == key) null
            else hold.under(hold.y)?.takeIf { it.first == key }?.let { (_, low) ->
                if (key.startsWith(GROUP)) 0 else if (held.startsWith(GROUP)) null else if (low) 1 else -1
            }
        }
    }
    val lifted by remember(hold, key) { derivedStateOf { hold.moving && hold.key == key } }
    val color = MaterialTheme.colorScheme.primary
    Box(
        modifier.alpha(if (lifted) 0.35f else 1f).drawWithContent {
            drawContent()
            val w = 2.dp.toPx()
            when (mark) {
                0 -> drawRoundRect(color, Offset(w, w), Size(size.width - 2 * w, size.height - 2 * w), CornerRadius(22.dp.toPx()), Stroke(w))
                -1 -> drawLine(color, Offset(0f, w / 2), Offset(size.width, w / 2), w)
                1 -> drawLine(color, Offset(0f, size.height - w / 2), Offset(size.width, size.height - w / 2), w)
            }
        }
    ) { content() }
}

/** The name of what is dragged, just above the finger. */
@Composable
private fun Ghost(hold: Hold, book: SessionBook) {
    val key = hold.key ?: return
    if (!hold.moving) return
    val name = if (key.startsWith(GROUP)) key.removePrefix(GROUP) else book.all.firstOrNull { SESSION + it.url == key }?.name ?: return
    Box(
        Modifier.offset { IntOffset(24.dp.roundToPx(), (hold.y - 58.dp.toPx()).roundToInt()) }
            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = 10.dp)
    ) { Text(name, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

@Composable
private fun GroupRow(group: SessionGroup, color: Color, onTap: () -> Unit, onAdd: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onTap).padding(start = 16.dp, end = 6.dp).height(50.dp).alpha(if (group.hidden) 0.5f else 1f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(13.dp).background(color, CircleShape))
        Row(Modifier.weight(1f).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                group.name, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text(
                "${group.sessions.size}", fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, color = color.onScreen(),
                modifier = Modifier.padding(start = 10.dp).background(color.copy(alpha = 0.2f), CircleShape).padding(horizontal = 9.dp, vertical = 2.dp),
            )
            if (group.pinned) SmallPin()
        }
        IconTap(R.drawable.ic_add, "Add a session to ${group.name}", size = 38.dp, onClick = onAdd)
        Icon(
            painterResource(if (group.closed) R.drawable.ic_expand else R.drawable.ic_collapse), if (group.closed) "Open" else "Close",
            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 6.dp).size(24.dp),
        )
    }
}

@Composable
private fun SmallPin() = Icon(
    painterResource(R.drawable.ic_pin), "Pinned", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp).size(14.dp),
)

/** [selected] is null while nothing is being selected. */
@Composable
private fun SessionRow(
    session: ChannelLink,
    second: String?,
    color: Color,
    selected: Boolean?,
    pinned: Boolean,
    iconRes: Int = if ("/artifact/" in session.url) R.drawable.ic_note else R.drawable.ic_code,
    dim: Boolean = false,
    onTap: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onTap)
            .background(if (selected == true) colors.primary.copy(alpha = 0.16f) else Color.Transparent)
            .padding(start = 12.dp, end = 14.dp).heightIn(min = 46.dp).alpha(if (dim || SessionBook.isWaiting(session.url)) 0.55f else 1f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
            when (selected) {
                null -> IconTile(iconRes, color.onScreen(), 34.dp)
                true -> Box(Modifier.size(24.dp).background(colors.primary, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_check), "Selected", tint = colors.onPrimary, modifier = Modifier.size(17.dp))
                }
                false -> Box(Modifier.size(24.dp).border(2.dp, colors.outline, CircleShape))
            }
        }
        Column(Modifier.weight(1f, fill = false).padding(start = 12.dp, top = 7.dp, bottom = 7.dp)) {
            Text(session.name, fontSize = 15.5.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            second?.let { Text(it, fontSize = 12.sp, lineHeight = 15.sp, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (pinned) SmallPin()
    }
}

@Composable
internal fun MessageBar(text: String, onUndo: (() -> Unit)?, modifier: Modifier) {
    Row(
        modifier.padding(12.dp).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(16.dp))
            .padding(start = 16.dp, end = 4.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text, fontSize = 14.sp, modifier = Modifier.weight(1f).padding(vertical = 10.dp))
        if (onUndo != null) TextButton(onClick = onUndo) { Text("Undo") } else Spacer(Modifier.width(8.dp))
    }
}
