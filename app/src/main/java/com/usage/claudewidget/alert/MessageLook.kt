package com.usage.claudewidget.alert

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.usage.claudewidget.R
import com.usage.claudewidget.data.ChannelImages
import com.usage.claudewidget.data.ChannelLink
import com.usage.claudewidget.data.ChannelLinks
import com.usage.claudewidget.data.SessionBook

private val DARK = darkColorScheme(
    background = Color(0xFF101012), onBackground = Color(0xFFF5F3EE), surface = Color(0xFF101012), onSurface = Color(0xFFF5F3EE),
    onSurfaceVariant = Color(0xFFABA9A1), surfaceContainer = Color(0xFF1C1C1F), surfaceContainerHighest = Color(0xFF2A2A2E),
    onPrimary = Color(0xFF141416),
)
private val LIGHT = lightColorScheme(
    background = Color.White, onBackground = Color(0xFF1A1A19), surface = Color.White, onSurface = Color(0xFF1A1A19),
    onSurfaceVariant = Color(0xFF62615C), surfaceContainer = Color(0xFFF4F3EF), surfaceContainerHighest = Color(0xFFE9E7E1),
    onPrimary = Color.White,
)

@Composable
internal fun MessageTheme(dark: Boolean, content: @Composable () -> Unit) = MaterialTheme(colorScheme = if (dark) DARK else LIGHT, content = content)

/** The card of a pop-up that comes up by itself: it moves in, in the middle of the screen. */
@Composable
internal fun ComingIn(content: @Composable () -> Unit) {
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 420f)) }
    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.92f).graphicsLayer {
                val at = enter.value
                alpha = (at * 1.6f).coerceIn(0f, 1f)
                scaleX = 0.88f + 0.12f * at
                scaleY = 0.88f + 0.12f * at
                translationY = (1f - at) * 48.dp.toPx()
            },
            shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.background, content = content,
        )
    }
}

/** Each kind has a color of its own, bright on dark and deep on light, so that text on it stays readable. */
@Composable
private fun Reminder.Kind.color(): Color {
    val dark = MaterialTheme.colorScheme.background == DARK.background
    return when (this) {
        Reminder.Kind.DONE -> if (dark) Color(0xFF4ADE9C) else Color(0xFF0E7A54)
        Reminder.Kind.WAITING -> if (dark) Color(0xFFFFBE55) else Color(0xFF955800)
        Reminder.Kind.QUESTION -> if (dark) Color(0xFFF08F70) else Color(0xFFB0442A)
        Reminder.Kind.REMINDER -> if (dark) Color(0xFFA5B4FF) else Color(0xFF4052C4)
        Reminder.Kind.NOTE -> if (dark) Color(0xFF6FC9F2) else Color(0xFF1B6489)
    }
}

/** Finds the user's own picture for whoever sent a message, among the channels and sessions in the app. */
internal class Senders(private val channels: List<ChannelLink>, private val icons: Map<String, String>, private val sessions: SessionBook) {
    /** Its picture or emoji, or null when the app has none. */
    fun icon(message: Reminder): String? = channel(message)?.let { icons[it.url] }

    /** What the user calls it, or else what it calls itself. */
    fun name(message: Reminder): String = channel(message)?.name
        ?: sessions.all.find { it.url == message.link?.substringBefore('?') }?.name
        ?: message.from
        ?: if (message.kind == Reminder.Kind.REMINDER) "Eddi Station" else "Claude"

    private fun channel(message: Reminder): ChannelLink? =
        channels.find { message.link?.startsWith(it.url) == true } ?: channels.find { it.name.equals(message.from, ignoreCase = true) }

    companion object {
        /** Always the same for the same name. */
        fun color(name: String): Color = COLORS[Math.floorMod(name.lowercase().hashCode(), COLORS.size)]

        // White letters stay readable on each of these.
        private val COLORS = listOf(0xFF4C7DF0, 0xFF7A5AE0, 0xFFC2577E, 0xFF0F8A6B, 0xFFB5652B, 0xFF3A7CA5, 0xFF9A4FB8, 0xFF5E7A2E).map(::Color)
    }
}

/** One message large, or several as a list. */
@Composable
internal fun Messages(
    messages: List<Reminder>,
    senders: Senders,
    time: (Long) -> String,
    onDone: (Reminder) -> Unit,
    onOpen: (Reminder) -> Unit,
    onSnooze: (Reminder, Int) -> Unit,
    onClear: () -> Unit,
    close: () -> Unit,
) {
    val first = messages.firstOrNull() ?: return
    val glow = with(LocalDensity.current) { 140.dp.toPx() }
    Column(
        Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(first.kind.color().copy(alpha = 0.26f), Color.Transparent), startY = 0f, endY = glow))
            .animateContentSize(),
    ) {
        if (messages.size == 1) One(first, senders, time, onDone, onOpen, onSnooze, close)
        else Many(messages, senders, time, onDone, onOpen, onSnooze, onClear, close)
    }
}

@Composable
private fun One(
    r: Reminder, senders: Senders, time: (Long) -> String,
    onDone: (Reminder) -> Unit, onOpen: (Reminder) -> Unit, onSnooze: (Reminder, Int) -> Unit, close: () -> Unit,
) {
    val color = r.kind.color()
    Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 22.dp, top = 22.dp, end = 22.dp, bottom = 22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Face(r, senders, 52.dp, MaterialTheme.colorScheme.background)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(senders.name(r), fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
                Row(Modifier.padding(top = 2.dp)) {
                    Text(r.kind.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = color)
                    Text(" · ${time(r.at)}", fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Close(close)
        }
        Text(
            r.title, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 22.dp),
        )
        if (r.detail != null) Text(
            r.detail, fontSize = 16.sp, lineHeight = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
        )
        Row(Modifier.padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            when {
                r.kind == Reminder.Kind.REMINDER -> Pill("Done", Modifier.weight(1f), color) { onDone(r) }
                r.link != null -> {
                    Pill("Got it", Modifier.weight(1f)) { onDone(r) }
                    Pill("Open", Modifier.weight(1f), color) { onOpen(r) }
                }
                else -> Pill("Got it", Modifier.weight(1f), color) { onDone(r) }
            }
        }
        if (r.kind == Reminder.Kind.REMINDER) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill("In 10 min", Modifier.weight(1f)) { onSnooze(r, 10) }
            Pill("In 1 hour", Modifier.weight(1f)) { onSnooze(r, 60) }
        }
    }
}

@Composable
private fun Many(
    messages: List<Reminder>, senders: Senders, time: (Long) -> String,
    onDone: (Reminder) -> Unit, onOpen: (Reminder) -> Unit, onSnooze: (Reminder, Int) -> Unit, onClear: () -> Unit, close: () -> Unit,
) {
    Column(Modifier.padding(12.dp)) {
        Row(Modifier.height(48.dp).padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${messages.size} messages", Modifier.weight(1f), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Close(close)
        }
        Column(
            Modifier.padding(top = 6.dp).weight(1f, fill = false).clip(RoundedCornerShape(20.dp)).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            messages.forEach { r ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                        // A reminder has buttons of its own; a tap on it by accident shouldn't end it.
                        .clickable(enabled = r.kind != Reminder.Kind.REMINDER) { if (r.link != null) onOpen(r) else onDone(r) }
                        .padding(12.dp),
                ) {
                    Face(r, senders, 38.dp, MaterialTheme.colorScheme.surfaceContainer)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (r.kind == Reminder.Kind.REMINDER) r.kind.label else senders.name(r), Modifier.weight(1f), fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold, color = r.kind.color(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Text(time(r.at), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(r.title, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 2.dp))
                        if (r.detail != null) Text(
                            r.detail, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp),
                        )
                        if (r.kind == Reminder.Kind.REMINDER) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Pill("Done", Modifier.weight(1f), r.kind.color(), height = 40.dp) { onDone(r) }
                            Pill("10 min", Modifier.weight(1f), height = 40.dp) { onSnooze(r, 10) }
                            Pill("1 hour", Modifier.weight(1f), height = 40.dp) { onSnooze(r, 60) }
                        }
                    }
                }
            }
        }
        if (messages.any { it.kind != Reminder.Kind.REMINDER }) Pill("Clear messages", Modifier.fillMaxWidth().padding(top = 12.dp), onTap = onClear)
    }
}

/** Who it's from: the user's own picture, or a letter; with a small mark of its kind at the edge. */
@Composable
private fun Face(r: Reminder, senders: Senders, size: Dp, behind: Color) {
    val context = LocalContext.current
    val icon = senders.icon(r)
    val image = remember(icon) { ChannelImages.load(context, icon) }
    val name = senders.name(r)
    Box(Modifier.size(size + 6.dp)) {
        when {
            image != null -> Image(image.asImageBitmap(), contentDescription = null, modifier = Modifier.size(size))
            r.kind == Reminder.Kind.REMINDER && r.from == null -> Box(Modifier.size(size).background(Color(0xFFD97757), CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_usage), null, Modifier.size(size * 0.55f), tint = Color.White)
            }
            else -> Box(Modifier.size(size).background(Senders.color(name), CircleShape), contentAlignment = Alignment.Center) {
                val text = icon?.takeUnless(ChannelImages::isImage) ?: ChannelLinks.letters(name).firstOrNull().orEmpty().uppercase()
                Text(text, fontSize = (size.value * 0.46f).sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
        val mark = size * 0.46f
        Box(
            Modifier.align(Alignment.BottomEnd).size(mark + 5.dp).background(behind, CircleShape).padding(2.5.dp).background(r.kind.color(), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            val tint = MaterialTheme.colorScheme.onPrimary
            val drawing = when (r.kind) {
                Reminder.Kind.DONE -> R.drawable.ic_check
                Reminder.Kind.WAITING -> R.drawable.ic_hourglass
                Reminder.Kind.REMINDER -> R.drawable.ic_bell
                Reminder.Kind.NOTE -> R.drawable.ic_note
                Reminder.Kind.QUESTION -> null
            }
            if (drawing != null) Icon(painterResource(drawing), null, Modifier.size(mark * 0.66f), tint = tint)
            else Text("?", fontSize = (mark.value * 0.62f).sp, lineHeight = (mark.value * 0.7f).sp, fontWeight = FontWeight.ExtraBold, color = tint)
        }
    }
}

@Composable
internal fun Close(close: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = close), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_close), "Close", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun Pill(text: String, modifier: Modifier, color: Color? = null, height: Dp = 50.dp, onTap: () -> Unit) {
    Box(
        modifier.height(height).clip(CircleShape).background(color ?: MaterialTheme.colorScheme.surfaceContainerHighest).clickable(onClick = onTap),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text, fontSize = 15.sp, fontWeight = if (color != null) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1,
            color = if (color != null) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        )
    }
}
