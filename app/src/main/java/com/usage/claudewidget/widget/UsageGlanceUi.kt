package com.usage.claudewidget.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.glance.LocalContext
import android.content.Intent
import android.graphics.Bitmap
import com.usage.claudewidget.R
import com.usage.claudewidget.lock.LockAction
import com.usage.claudewidget.ui.ChannelsActivity
import com.usage.claudewidget.ui.MainActivity
import com.usage.claudewidget.ui.SearchActivity
import com.usage.claudewidget.ui.SessionsActivity
import com.usage.claudewidget.ui.TodoActivity
import com.usage.claudewidget.ui.UpdateActivity
import com.usage.claudewidget.update.updateText

/** Immutable view state handed to the composable; assembled from Storage on each render. */
data class WidgetState(
    val needsLogin: Boolean,
    val hasData: Boolean,
    /** Null on plans without a 5-hour limit. */
    val fiveHourPct: Int?,
    val fiveHourResets: ResetTime?,
    val sevenDayPct: Int,
    val sevenDayResets: ResetTime?,
    val extras: List<ExtraMeter>,
    val stale: Boolean,
    val services: List<ServiceRows> = emptyList(),
    /** There's more to show than Claude: another service is connected, or Claude is switched off. */
    val anyService: Boolean = false,
    /** The service whose details are open, so that only its rows show; see [openedRow]. */
    val opened: String? = null,
    val showClaude: Boolean = true,
    /** Stands for the rows while none is chosen. */
    val appName: String = "",
    val claudeName: String = "Claude",
    val mode: DisplayMode = DisplayMode.USAGE,
    /** When the figures were fetched, ready to show; null before the first fetch. */
    val updated: String? = null,
    /** Like [ServiceRows.oldAsOf], for Claude's rows. */
    val claudeOldAsOf: String? = null,
    val bottomBar: Boolean = true,
    val editButton: Boolean = true,
    val todoButton: Boolean = true,
    /** Address of the chat that the pencil opens; null until the user picked one. */
    val editChat: String? = null,
    /** Null while its bar is switched off. */
    val battery: Battery? = null,
    /** Null while its line is switched off. */
    val ring: RingVolume? = null,
    /** Percents below which those two lines change color. */
    val batteryLow: Int = Battery.DEFAULT_LOW,
    val ringLow: Int = RingVolume.DEFAULT_LOW,
    /** The last percent of a period in which its time bar is red. */
    val timeRed: Int = TimeFmt.DEFAULT_RED,
    /** How the days show on the time line of [DisplayMode.BOTH]. */
    val dayMarks: DayMarks = DayMarks.STROKES,
    /** Icon of each service by its id; one without an icon shows a letter. */
    val icons: Map<String, Bitmap> = emptyMap(),
    /** The names of the apps that have a newer version ready to install. */
    val updates: List<String> = emptyList(),
)

/** One other service (ChatGPT, Manus, ...): its rows, or a [message] in their place. */
data class ServiceRows(
    val id: String,
    val title: String,
    val barColorRes: Int,
    val url: String,
    val message: String?,
    val meters: List<ServiceMeter>,
    /** Rows that only show while the service is open; without any it has no arrow. */
    val details: List<ServiceMeter> = emptyList(),
    /** Set when the figures are old: when they were fetched, ready to show. */
    val oldAsOf: String? = null,
)

data class ServiceMeter(
    val label: String,
    val value: String,
    val barPct: Int?,
    val resets: ResetTime?,
)

/** Extra usage window (e.g. a model-specific weekly limit) shown in the Full layout. */
data class ExtraMeter(
    val label: String,
    val pct: Int,
    val resets: ResetTime?,
)

private val EDGE = 14.dp
private val COMPACT_MAX_WIDTH = 130.dp
private val WIDE_MIN_WIDTH = 280.dp
private val FULL_TEXT_MIN_WIDTH = 340.dp

/** From here on the list keeps room above the phone's lines and two rows of buttons. */
internal val TALL_MIN_HEIGHT = 250.dp

/** From here on the rows can share the height that is there, instead of leaving a gap below them. */
internal val ROOMY_MIN_HEIGHT = 440.dp
private val LOW_ROW = 40.dp
/** What a row of icons takes in a list, with the gap below it. */
private val LIST_ROW = 44.dp
private val HIGH_ROW = 84.dp
private val PANEL_PADDING = 8.dp
private val TILE_HEIGHT = 64.dp
private val TWO_TILES_MIN_WIDTH = 240.dp

/** Just enough for "100%" beside a tile that warns. */
private val CALM_TILE = 122.dp
private val ICON_CELL = 40.dp
private val DAYS_WIDTH = 34.dp
private val ROW_GAP = 6.dp

/**
 * Shortcut chips at the bottom of the Full layout.
 * url == null launches the Claude app; refresh == true refetches usage.
 */
private data class Shortcut(
    val iconRes: Int,
    val contentDescription: String,
    val url: String? = null,
    val refresh: Boolean = false,
    val tint: Boolean = true,
)

private val SHORTCUTS = listOf(
    Shortcut(R.drawable.ic_lobster, "Claude", tint = false),
    // claude://code opens the Code session list (claude.ai/code starts a new session).
    Shortcut(R.drawable.ic_code, "Claude Code", url = "claude://code"),
    Shortcut(R.drawable.ic_usage, "Usage", url = "https://claude.ai/settings/usage"),
    Shortcut(R.drawable.ic_refresh, "Refresh", refresh = true),
)

// Colors come from resources so they auto-adapt to light/dark via values-night.
private val accent = ColorProvider(R.color.accent)
private fun barTrack() = ColorProvider(R.color.bar_track)
private val strong = ColorProvider(R.color.widget_text)
private val quiet = ColorProvider(R.color.widget_text_quiet)

/**
 * [scrolls] is false only for drawing pictures in tests, where Android leaves widget lists empty.
 * [real] is the size that the home screen gives the widget, as [LocalSize] is only the nearest of the
 * sizes that are drawn.
 */
@Composable
fun UsageWidgetContent(state: WidgetState, scrolls: Boolean = true, real: DpSize? = null) {
    val size = LocalSize.current
    val compact = size.width < COMPACT_MAX_WIDTH
    val context = LocalContext.current

    // Without a Claude sign-in, the Full layout still has the other services to show.
    val signInOnly = state.showClaude && state.needsLogin && (compact || !state.anyService)

    val tap = if (signInOnly) {
        actionStartActivity(Intent(context, MainActivity::class.java))
    } else {
        actionRunCallback<RefreshAction>()
    }

    Box(modifier = GlanceModifier.fillMaxSize().cornerRadius(28.dp)) {
        Backdrop(R.drawable.widget_backdrop)
        Box(modifier = GlanceModifier.fillMaxSize().padding(if (compact) 8.dp else EDGE).clickable(tap)) {
            when {
                signInOnly -> SignInPrompt(compact)
                !state.hasData && !state.anyService -> Loading(compact)
                compact -> if (state.hasData || !state.showClaude) CompactLayout(state) else Loading(compact)
                else -> FullLayout(state, size, real?.takeIf { it.isLike(size) } ?: size, scrolls)
            }
            // In the Full layout each row with old figures says so itself.
            if (state.stale && compact && !signInOnly) StaleDot()
        }
    }
}

/** Whether a home screen that says this shows the picture drawn for [drawn]; some say nonsense, or nothing. */
internal fun DpSize.isLike(drawn: DpSize): Boolean =
    width >= drawn.width && width <= drawn.width * 1.8f && height >= drawn.height && height <= drawn.height * 1.8f

/** Fills the box it is in, from edge to edge. */
@Composable
private fun Backdrop(res: Int) = Image(
    provider = ImageProvider(res),
    contentDescription = null,
    modifier = GlanceModifier.fillMaxSize(),
    contentScale = ContentScale.FillBounds,
)

/** [size] decides what is shown, and [real] how it is laid out. */
@Composable
private fun FullLayout(s: WidgetState, size: DpSize, real: DpSize, scrolls: Boolean) {
    val width = size.width
    // On a short widget the phone's own lines go to the end of the list, so the figures keep their room.
    val tall = size.height >= TALL_MIN_HEIGHT
    val inner = width - EDGE * 2
    val phone = listOfNotNull(s.battery, s.ring).size
    val openApp = actionStartActivity(Intent(LocalContext.current, MainActivity::class.java))
    // The rows are on a card of their own where there's room for its edges.
    val panel = tall && width >= WIDE_MIN_WIDTH
    val room = real.width - EDGE * 2 - if (panel) PANEL_PADDING * 2 else 0.dp
    val usage = usageRows(s, width, room, openApp)
    val rows = usage + if (phone > 0 && !tall) listOf(@Composable { _: GlanceModifier -> PhoneLines(s, inner) }) else emptyList()

    // What the rows can share once all the rest has its place.
    val tileRows = if (phone == 2 && inner < TWO_TILES_MIN_WIDTH) 2 else minOf(phone, 1)
    val rest = EDGE * 2 + PANEL_PADDING * 2 + (TILE_HEIGHT + 8.dp) * tileRows + (if (s.bottomBar) 40.dp else 0.dp) +
        (if (s.updates.isNotEmpty()) 44.dp else 0.dp) + 8.dp + stripHeight(width) * 2 + 6.dp
    val forRows = real.height - rest
    val each = forRows / rows.size.coerceAtLeast(1)
    val shares = panel && size.height >= ROOMY_MIN_HEIGHT && s.mode == DisplayMode.BOTH && rows.size <= 10 && each >= LOW_ROW && each <= HIGH_ROW
    // With more rows than fit, those that show are as high as makes the last of them a whole one.
    val fit = (forRows / LIST_ROW).toInt()
    val inList = if (panel && s.mode == DisplayMode.BOTH && fit in 1 until rows.size) GlanceModifier.height(forRows / fit) else GlanceModifier

    Column(modifier = GlanceModifier.fillMaxSize()) {
        Box(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
            if (panel) Backdrop(R.drawable.card)
            val inside = GlanceModifier.fillMaxSize().padding(if (panel) PANEL_PADDING else 0.dp)
            when {
                shares -> Column(modifier = inside) { rows.forEach { row -> row(GlanceModifier.defaultWeight()) } }
                // A list, so a small widget scrolls instead of cutting services off.
                scrolls -> LazyColumn(modifier = inside) { items(rows) { row -> row(inList) } }
                else -> Column(modifier = inside) { rows.forEach { row -> row(inList) } }
            }
        }
        if (phone > 0 && tall) {
            Spacer(GlanceModifier.height(8.dp))
            PhoneLines(s, inner)
        }
        if (s.bottomBar) {
            Spacer(GlanceModifier.height(8.dp))
            BottomBar()
        }
        if (s.updates.isNotEmpty()) UpdateButton(updateText(s.updates, inner.value - 24f))
        Spacer(GlanceModifier.height(8.dp))
        if (tall) {
            TimeRow(s, width)
            Spacer(GlanceModifier.height(6.dp))
            LastRow(s, openApp, width)
        } else OnlyRow(s, openApp, width)
    }
}

/** One row before it's drawn: a figure, or a [message] in its place. */
private class UsageRow(
    val name: String,
    val onTap: Action,
    val message: String? = null,
    val value: String = "",
    val barPct: Int? = null,
    val resets: ResetTime? = null,
    val oldAsOf: String? = null,
    val colorRes: Int = R.color.accent,
    /** Adds the arrow that opens or closes the row's details; null when it has none. */
    val opened: Boolean? = null,
    /** Whose row it is: for its icon, and what the arrow opens, for [ToggleRowAction]. */
    val id: String = "",
    /** One of several rows that share an icon, so that only its name tells it apart. */
    val named: Boolean = false,
    /** A limit of a day at most, beside the service's longer one. */
    val short: String? = null,
)

/**
 * The service that shows alone, or null for all of them. One that has nothing to open any more,
 * as after signing out, never keeps the others hidden, since its arrow is gone too.
 */
internal fun openedRow(s: WidgetState): String? = s.opened?.takeIf { id ->
    if (id == UsageWidget.CLAUDE) s.showClaude && !s.needsLogin && s.hasData && s.extras.isNotEmpty()
    else s.services.any { it.id == id && it.message == null && it.details.isNotEmpty() }
}

/** Claude's rows, then those of every other service, each with its own tap action. */
private fun usageRows(s: WidgetState, width: Dp, inner: Dp, openApp: Action): List<@Composable (GlanceModifier) -> Unit> {
    val opened = openedRow(s)
    val claude = if (opened == null || opened == UsageWidget.CLAUDE) claudeRows(s, width, openApp, opened != null) else emptyList()
    val rows = claude + s.services.filter { opened == null || it.id == opened }.flatMap { service ->
        if (service.message != null) {
            listOf(UsageRow(service.title, openApp, message = service.message, colorRes = service.barColorRes, id = service.id))
        } else {
            val open = actionRunCallback<OpenServiceAction>(
                actionParametersOf(OpenServiceAction.URL to service.url)
            )
            val shown = if (opened == null) service.meters else service.meters + service.details
            shown.mapIndexed { i, m ->
                UsageRow(
                    m.label, open, value = m.value, barPct = m.barPct, resets = m.resets,
                    // A plain line, like "Left in all", goes without the time its service has above it.
                    oldAsOf = service.oldAsOf.takeIf { m.barPct != null || i < service.meters.size },
                    colorRes = service.barColorRes,
                    opened = (opened != null).takeIf { i == 0 && service.details.isNotEmpty() },
                    id = service.id,
                    named = opened != null && i > 0,
                    short = shortMark(m.label),
                )
            }
        }
    }
    val room = inner.value
    // The same wording in every row: the long one only where all of them have the space.
    val long = rows.all { it.message != null || textWidth(it, "Resets in ") <= room }
    return rows.map { row ->
        @Composable { modifier: GlanceModifier ->
            when {
                // Without a height of its own to fill, a row keeps a gap to the next one.
                s.mode == DisplayMode.BOTH && row.id.isNotEmpty() ->
                    ListRow(row.onTap, modifier, gap = if (modifier == GlanceModifier) ROW_GAP else 0.dp) { IconRow(row, s, room) }
                row.message != null -> ListRow(row.onTap, modifier) { MessageRow(row.name, row.message) }
                else -> ListRow(row.onTap, modifier) { MeterRow(row, s.mode, room, long, s.timeRed) }
            }
        }
    }
}

private fun claudeRows(s: WidgetState, width: Dp, openApp: Action, open: Boolean): List<UsageRow> = buildList {
    val claude = s.claudeName
    when {
        !s.showClaude -> if (s.services.isEmpty()) {
            add(UsageRow(s.appName, openApp, message = "Tap to choose what to show"))
        }
        s.needsLogin -> add(UsageRow(claude, openApp, message = "Tap to sign in", id = UsageWidget.CLAUDE))
        !s.hasData -> add(UsageRow(claude, actionRunCallback<RefreshAction>(), message = "Waiting for first update", id = UsageWidget.CLAUDE))
        else -> {
            // Tapping a row opens Claude's usage page, except on the arrow and the name beside it.
            val usagePage = actionRunCallback<OpenClaudeUsageAction>()
            s.fiveHourPct?.let {
                add(
                    UsageRow(
                        "$claude 5-hour", usagePage, value = "$it%", barPct = it,
                        resets = s.fiveHourResets, oldAsOf = s.claudeOldAsOf, id = UsageWidget.CLAUDE, short = "5h",
                    )
                )
            }
            val prefix = if (width >= FULL_TEXT_MIN_WIDTH && s.mode != DisplayMode.BOTH) "$claude · " else ""
            add(
                UsageRow(
                    name = when {
                        open -> "${prefix}All models"
                        width >= WIDE_MIN_WIDTH -> "$claude weekly"
                        else -> claude
                    },
                    onTap = usagePage, value = "${s.sevenDayPct}%", barPct = s.sevenDayPct,
                    resets = s.sevenDayResets, oldAsOf = s.claudeOldAsOf,
                    opened = open.takeIf { s.extras.isNotEmpty() },
                    id = UsageWidget.CLAUDE,
                    named = open,
                )
            )
            if (open) s.extras.forEach { e ->
                add(
                    UsageRow(
                        "$prefix${e.label}", usagePage, value = "${e.pct}%", barPct = e.pct,
                        resets = e.resets, oldAsOf = s.claudeOldAsOf, id = UsageWidget.CLAUDE, named = true,
                    )
                )
            }
        }
    }
}

/** Estimated width of a row's texts, as a widget can't measure them. */
private fun textWidth(row: UsageRow, before: String): Float {
    val reset = row.resets?.let { (before + it.text + " · ").length * 6.3f } ?: 0f
    return row.name.length * 7.2f + reset + row.value.length * 8.2f + if (row.opened != null) 20f else 0f
}

/** List entries need their own tap action; a tap on one doesn't reach the widget behind it. */
@Composable
private fun ListRow(onTap: Action, modifier: GlanceModifier, gap: Dp = 16.dp, content: @Composable () -> Unit) {
    Box(modifier = modifier.fillMaxWidth().padding(bottom = gap).clickable(onTap), contentAlignment = Alignment.CenterStart) {
        content()
    }
}

@Composable
private fun MessageRow(title: String, message: String) {
    Row(modifier = GlanceModifier.fillMaxWidth()) {
        Text(
            title,
            style = TextStyle(color = quiet, fontSize = 14.sp),
            modifier = GlanceModifier.defaultWeight(),
            maxLines = 1,
        )
        Text(message, style = TextStyle(color = strong, fontSize = 13.sp), maxLines = 1)
    }
}

/**
 * Battery and ring volume, as a tile each: beside one another, or one below the other on a narrow
 * widget. One that warns is all red, and takes room from the other.
 */
@Composable
private fun PhoneLines(s: WidgetState, inner: Dp) {
    val batteryWarns = s.battery?.isLow(s.batteryLow) == true
    val ringWarns = s.ring != null && s.ring.warning(s.ringLow) != RingVolume.Warning.NONE
    val tiles = buildList<@Composable (GlanceModifier) -> Unit> {
        s.battery?.let { battery -> add { BatteryTile(battery, batteryWarns, it) } }
        s.ring?.let { ring -> add { RingTile(ring, ringWarns, it) } }
    }
    if (tiles.size == 2 && inner >= TWO_TILES_MIN_WIDTH) {
        fun part(warns: Boolean, other: Boolean, rest: GlanceModifier) = if (other && !warns) GlanceModifier.width(CALM_TILE) else rest
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            tiles[0](part(batteryWarns, ringWarns, GlanceModifier.defaultWeight()))
            Spacer(GlanceModifier.width(10.dp))
            tiles[1](part(ringWarns, batteryWarns, GlanceModifier.defaultWeight()))
        }
    } else {
        Column(modifier = GlanceModifier.fillMaxWidth()) {
            tiles.forEachIndexed { i, tile ->
                if (i > 0) Spacer(GlanceModifier.height(8.dp))
                tile(GlanceModifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun BatteryTile(battery: Battery, warns: Boolean, modifier: GlanceModifier) = PhoneTile(
    battery.pct,
    Gauge.Tone.GREEN,
    if (battery.charging) R.drawable.ic_bolt else R.drawable.ic_battery,
    "${battery.pct}%",
    if (battery.charging) "Charging" else if (warns) "Battery low" else "Battery",
    warns,
    modifier.clickable(actionStartActivity(Battery.settings(LocalContext.current))),
    description = "Open battery settings",
)

@Composable
private fun RingTile(ring: RingVolume, warns: Boolean, modifier: GlanceModifier) = PhoneTile(
    ring.pct,
    Gauge.Tone.BLUE,
    when (ring.mode) {
        RingVolume.Mode.RINGS -> R.drawable.ic_bell
        RingVolume.Mode.VIBRATES -> R.drawable.ic_vibrate
        RingVolume.Mode.SILENT -> R.drawable.ic_bell_off
    },
    ring.text,
    "Ringer", // short enough for a tile on a narrow widget
    warns,
    modifier.clickable(actionRunCallback<SetRingAction>()),
    description = "Tap for ${RingVolume.TAP_PCT}%",
)

@Composable
private fun PhoneTile(
    pct: Int,
    tone: Gauge.Tone,
    iconRes: Int,
    figure: String,
    label: String,
    warns: Boolean,
    modifier: GlanceModifier,
    description: String? = null,
) {
    // A word such as Vibrate is wider than a figure.
    val word = figure.length > 4
    val words = if (warns) ColorProvider(R.color.on_warning) else null
    Box(modifier = modifier.height(TILE_HEIGHT)) {
        Backdrop(if (warns) R.drawable.tile_warning else if (tone == Gauge.Tone.GREEN) R.drawable.tile_green else R.drawable.tile_blue)
        Row(modifier = GlanceModifier.fillMaxSize().padding(start = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(
                // A full ring when it warns, as the little that is left would hardly show.
                provider = ImageProvider(Gauge.draw(LocalContext.current, if (warns) 100 else pct, if (warns) Gauge.Tone.WHITE else tone, iconRes)),
                contentDescription = description,
                modifier = GlanceModifier.size(Gauge.SIZE_DP.dp),
            )
            Column(modifier = GlanceModifier.padding(start = 9.dp)) {
                Text(
                    figure,
                    // As high as the bigger figure beside it, so that two red tiles are level.
                    modifier = GlanceModifier.padding(vertical = if (warns && word) 3.3.dp else 0.dp),
                    style = TextStyle(
                        color = words ?: strong, fontWeight = FontWeight.Bold,
                        fontSize = if (warns) (if (word) 18.sp else 23.sp) else if (word) 15.sp else 20.sp,
                    ),
                    maxLines = 1,
                )
                Text(label, style = TextStyle(color = words ?: quiet, fontSize = if (warns) 12.sp else 11.sp), maxLines = 1)
            }
        }
    }
}

/** The four shortcuts. */
@Composable
private fun BottomBar() {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Each part carries its own gap: a Glance row holds ten children at most.
        SHORTCUTS.forEach { shortcut ->
            val action = when {
                shortcut.refresh -> actionRunCallback<RefreshAction>()
                shortcut.url == null -> actionRunCallback<OpenClaudeAppAction>()
                else -> actionRunCallback<OpenLinkAction>(
                    actionParametersOf(OpenLinkAction.URL to shortcut.url)
                )
            }
            BarButton(shortcut.iconRes, shortcut.contentDescription, shortcut.tint, action)
        }
    }
}

/** Only there while a newer version of an app waits, and filled so that it can't be missed. */
@Composable
private fun UpdateButton(text: String) {
    val open = Intent(LocalContext.current, UpdateActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    Box(modifier = GlanceModifier.fillMaxWidth().padding(top = 8.dp)) {
        Box(modifier = GlanceModifier.fillMaxWidth().height(36.dp).clickable(actionStartActivity(open)), contentAlignment = Alignment.Center) {
            Backdrop(R.drawable.pill_accent)
            Text(
                text,
                style = TextStyle(color = ColorProvider(R.color.on_accent), fontWeight = FontWeight.Bold, fontSize = 14.sp),
                maxLines = 1,
            )
        }
    }
}

/** Last check and refresh on the left, the two lists on the right. */
@Composable
private fun TimeRow(s: WidgetState, width: Dp) {
    val height = stripHeight(width)
    val side = sideWidth(width)
    Row(modifier = GlanceModifier.fillMaxWidth().height(height), verticalAlignment = Alignment.CenterVertically) {
        TimeAndRefresh(s.updated, height, small = width < WIDE_MIN_WIDTH)
        Spacer(GlanceModifier.defaultWeight())
        // A narrow widget has its place for it in the last row.
        if (s.todoButton && width >= WIDE_MIN_WIDTH) TodoButton(side, height)
        Lists(side, height)
    }
}

/** The end of the widget: the search bar, as wide as the buttons beside it leave it. */
@Composable
private fun LastRow(s: WidgetState, openApp: Action, width: Dp) {
    val height = stripHeight(width)
    val side = sideWidth(width)
    Row(modifier = GlanceModifier.fillMaxWidth().height(height), verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = GlanceModifier.defaultWeight()) { SearchBar(labeled = width >= WIDE_MIN_WIDTH, height) }
        if (s.todoButton && width < WIDE_MIN_WIDTH) TodoButton(side, height)
        if (s.editButton) EditIcon(s.editChat, side, height)
        SettingsAndLock(openApp, side, height)
    }
}

/** Both rows in one, on a widget too low for two; what doesn't fit beside the rest gives way. */
@Composable
private fun OnlyRow(s: WidgetState, openApp: Action, width: Dp) {
    val height = stripHeight(width)
    val side = if (width >= FULL_TEXT_MIN_WIDTH) 32.dp else sideWidth(width) - if (width >= WIDE_MIN_WIDTH) 10.dp else 4.dp
    Row(modifier = GlanceModifier.fillMaxWidth().height(height), verticalAlignment = Alignment.CenterVertically) {
        TimeAndRefresh(s.updated.takeIf { width >= FULL_TEXT_MIN_WIDTH }, height, small = true)
        Spacer(GlanceModifier.width(4.dp))
        Box(modifier = GlanceModifier.defaultWeight()) { SearchBar(labeled = false, height) }
        if (s.todoButton && width >= WIDE_MIN_WIDTH) TodoButton(side, height)
        Lists(side, height)
        if (s.editButton && width >= WIDE_MIN_WIDTH) EditIcon(s.editChat, side, height)
        SettingsAndLock(openApp, side, height)
    }
}

/** One round button with the gap before it. */
private fun sideWidth(width: Dp): Dp = if (width >= WIDE_MIN_WIDTH) 40.dp else 28.dp

private fun stripHeight(width: Dp): Dp = if (width >= WIDE_MIN_WIDTH) 36.dp else 28.dp

/** Only the time, since the refresh sign beside it says what it is; a tap on either refreshes. */
@Composable
private fun TimeAndRefresh(time: String?, height: Dp, small: Boolean) {
    val refresh = actionRunCallback<RefreshAction>()
    val says = "Refresh and look for an app update"
    if (time == null) return RoundButton(R.drawable.ic_refresh, says, refresh, width = if (height < 30.dp) 24.dp else 30.dp, height = height, gap = 0.dp)
    // A widget can't size a backdrop to a text, so the text's width is estimated.
    val width = ((if (small) 42 else 50) + time.length * (if (small) 6.4f else 7f)).coerceIn(if (small) 88f else 96f, 170f).dp
    Box(modifier = GlanceModifier.size(width = width, height = height).clickable(refresh)) {
        Backdrop(R.drawable.pill_tone)
        Row(modifier = GlanceModifier.fillMaxSize().padding(horizontal = if (small) 10.dp else 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(time, style = TextStyle(color = quiet, fontSize = if (small) 11.sp else 12.sp), maxLines = 1, modifier = GlanceModifier.defaultWeight())
            Image(
                provider = ImageProvider(R.drawable.ic_refresh),
                contentDescription = says,
                modifier = GlanceModifier.size(16.dp),
                colorFilter = ColorFilter.tint(strong),
            )
        }
    }
}

@Composable
private fun TodoButton(side: Dp, height: Dp) {
    val open = Intent(LocalContext.current, TodoActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    RoundButton(
        R.drawable.ic_todo, "Reminders and to-do list", actionStartActivity(open), side, height,
        color = ColorProvider(R.color.button_todo), behind = R.drawable.pill_todo,
    )
}

@Composable
private fun Lists(side: Dp, height: Dp) {
    val channels = Intent(LocalContext.current, ChannelsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    RoundButton(
        R.drawable.ic_chat, "Claude Duet channels", actionStartActivity(channels), side, height,
        color = ColorProvider(R.color.button_chat), behind = R.drawable.pill_chat,
    )
    val sessions = Intent(LocalContext.current, SessionsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    RoundButton(
        R.drawable.ic_menu, "Claude Code sessions", actionStartActivity(sessions), side, height,
        color = ColorProvider(R.color.button_menu), behind = R.drawable.pill_menu,
    )
}

/** Opens the chat in which the user has this widget changed; the first tap asks which one that is. */
@Composable
private fun EditIcon(chat: String?, side: Dp, height: Dp) {
    val pick = Intent(LocalContext.current, ChannelsActivity::class.java).setAction(ChannelsActivity.ACTION_PICK)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    RoundButton(
        R.drawable.ic_edit, "Change this widget",
        if (chat == null) actionStartActivity(pick)
        else actionRunCallback<OpenServiceAction>(actionParametersOf(OpenServiceAction.URL to chat)),
        side, height,
    )
}

@Composable
private fun SettingsAndLock(openApp: Action, side: Dp, height: Dp) {
    RoundButton(R.drawable.ic_settings, "Open ${LocalContext.current.getString(R.string.app_name)}", openApp, side, height)
    RoundButton(R.drawable.ic_lock, "Lock the phone", actionRunCallback<LockAction>(), side, height)
}

/** Opens Nova's search; all of the bar takes the tap. */
@Composable
private fun SearchBar(labeled: Boolean, height: Dp) {
    val search = Intent(LocalContext.current, SearchActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    Box(modifier = GlanceModifier.fillMaxWidth().height(height).clickable(actionStartActivity(search))) {
        Backdrop(R.drawable.pill_tone)
        Row(
            modifier = GlanceModifier.fillMaxSize().padding(horizontal = if (labeled) 13.dp else 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = if (labeled) Alignment.Start else Alignment.CenterHorizontally,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_search),
                contentDescription = "Search in Nova",
                modifier = GlanceModifier.size(17.dp),
                colorFilter = ColorFilter.tint(quiet),
            )
            if (labeled) Text(
                "Search",
                style = TextStyle(color = quiet, fontSize = 14.sp),
                maxLines = 1,
                modifier = GlanceModifier.padding(start = 8.dp),
            )
        }
    }
}

/** An icon on a round spot. The tap reaches over the gap before it too. */
@Composable
private fun RoundButton(
    iconRes: Int,
    contentDescription: String,
    onTap: Action,
    width: Dp,
    height: Dp,
    color: ColorProvider = quiet,
    behind: Int = R.drawable.pill_tone,
    gap: Dp = 4.dp,
) {
    val spot = if (width - gap < height) width - gap else height
    Box(modifier = GlanceModifier.size(width = width, height = height).clickable(onTap), contentAlignment = Alignment.CenterEnd) {
        Box(modifier = GlanceModifier.size(spot), contentAlignment = Alignment.Center) {
            Backdrop(behind)
            Image(
                provider = ImageProvider(iconRes),
                contentDescription = contentDescription,
                modifier = GlanceModifier.size(if (spot < 30.dp) 14.dp else 18.dp),
                colorFilter = ColorFilter.tint(color),
            )
        }
    }
}

@Composable
private fun BarButton(iconRes: Int, contentDescription: String, tint: Boolean, onTap: Action) {
    Box(modifier = GlanceModifier.padding(end = 6.dp)) {
        Box(modifier = GlanceModifier.size(width = 38.dp, height = 32.dp).clickable(onTap), contentAlignment = Alignment.Center) {
            Backdrop(R.drawable.pill_tone)
            Image(
                provider = ImageProvider(iconRes),
                contentDescription = contentDescription,
                modifier = GlanceModifier.size(18.dp),
                colorFilter = if (tint) ColorFilter.tint(strong) else null,
            )
        }
    }
}

/**
 * Name on the left, quiet reset time and bold figure on the right, slim bar underneath. The mode
 * picks the bar: how much is used, or how much of the time is gone. [IconRow] shows both.
 */
@Composable
private fun MeterRow(row: UsageRow, mode: DisplayMode, room: Float, longReset: Boolean, timeRed: Int) {
    val resets = row.resets
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The name gives way first, so the figure is never pushed off the edge.
            if (row.opened == null) {
                Text(
                    row.name,
                    style = TextStyle(color = quiet, fontSize = 14.sp),
                    modifier = GlanceModifier.defaultWeight(),
                    maxLines = 1,
                )
            } else {
                // The name takes the tap too, as the arrow alone is small for a finger.
                Row(
                    modifier = GlanceModifier.defaultWeight().padding(vertical = 4.dp)
                        .clickable(
                            actionRunCallback<ToggleRowAction>(
                                actionParametersOf(ToggleRowAction.ID to row.id, ToggleRowAction.OPENED to row.opened)
                            )
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(row.name, style = TextStyle(color = quiet, fontSize = 14.sp), maxLines = 1)
                    Image(
                        provider = ImageProvider(if (row.opened) R.drawable.ic_collapse else R.drawable.ic_expand),
                        contentDescription = if (row.opened) "Show all services" else "Show only ${row.name}, with details",
                        modifier = GlanceModifier.size(20.dp),
                        colorFilter = ColorFilter.tint(strong),
                    )
                }
            }
            val soonColor = if (resets?.soon == true) ColorProvider(R.color.reset_soon) else null
            val reset = when {
                // An old figure matters more than when it resets.
                row.oldAsOf != null -> "as of ${row.oldAsOf} · "
                // The time bar is missing then, and this says why.
                resets == null -> if (mode == DisplayMode.TIME && row.barPct != null) "No reset date · " else null
                longReset -> if (resets.text == "now") "Resets now · " else "Resets in ${resets.text} · "
                textWidth(row, "") <= room -> "${resets.text} · "
                else -> null
            }
            if (reset != null) {
                val color = if (row.oldAsOf != null) ColorProvider(R.color.stale) else soonColor ?: quiet
                Text(reset, style = TextStyle(color = color, fontSize = 13.sp), maxLines = 1)
            }
            Text(
                row.value,
                style = TextStyle(color = strong, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                maxLines = 1,
            )
        }
        val gap = if (row.opened == null) 8.dp else 4.dp
        val time = resets?.gonePct
        if (mode == DisplayMode.TIME && time != null) {
            Spacer(GlanceModifier.height(gap))
            PlainBar(time, ColorProvider(timeColor(resets, row.colorRes, timeRed)))
        } else if (mode != DisplayMode.TIME && row.barPct != null) {
            Spacer(GlanceModifier.height(gap))
            Bar(row.barPct, row.colorRes)
        }
    }
}

/** In the color of its service, and red near the end. */
private fun timeColor(resets: ResetTime?, own: Int, timeRed: Int): Int =
    if (resets?.leftPct?.let { TimeFmt.isNearEnd(it, timeRed) } == true) R.color.bar_nearly_out else own

/** "5h" or "1d" for a limit that resets within a day, as its service's icon also stands for a longer one. */
internal fun shortMark(label: String): String? = when {
    label.endsWith("-hour") -> label.removeSuffix("-hour").takeLastWhile { it.isDigit() } + "h"
    label.endsWith("daily") -> "1d"
    else -> null
}

/**
 * A row without words: the service's icon, one line for the time with a stroke between its days, how
 * long is left, and a ring with the percent used. The icon opens the details where there are any.
 */
@Composable
private fun IconRow(row: UsageRow, s: WidgetState, room: Float) {
    val context = LocalContext.current
    val resets = row.resets
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        ServiceIcon(row, s)
        if (row.barPct == null) {
            // Nothing to fill a ring with: a message, or a credit in words.
            Text(
                if (row.named) row.name else row.message ?: row.value,
                style = TextStyle(color = quiet, fontSize = 13.sp), modifier = GlanceModifier.defaultWeight(), maxLines = 1,
            )
            if (row.named) Text(row.value, style = TextStyle(color = strong, fontWeight = FontWeight.Bold, fontSize = 13.sp), maxLines = 1)
            return@Row
        }
        // The number left, for a service that the user set to show it.
        val number = row.value.takeUnless { it.endsWith("%") }
        val words = listOfNotNull(row.name.takeIf { row.named }, number).joinToString(" · ")
        val left = when {
            // An old figure matters more than when it resets.
            row.oldAsOf != null -> "as of ${row.oldAsOf}"
            else -> resets?.text ?: "no date"
        }
        Column(modifier = GlanceModifier.defaultWeight()) {
            if (words.isNotEmpty()) {
                Text(words, style = TextStyle(color = quiet, fontSize = 11.sp), maxLines = 1)
                Spacer(GlanceModifier.height(3.dp))
            }
            val color = context.getColor(timeColor(resets, row.colorRes, s.timeRed))
            val width = room - ICON_CELL.value - DAYS_WIDTH.value - 6 - RowArt.RING_DP
            Image(
                provider = ImageProvider(RowArt.line(context, resets?.gonePct, resets?.parts, s.dayMarks, color, width.coerceAtLeast(20f))),
                contentDescription = resets?.gonePct?.let { "$it% of the time gone" },
                modifier = GlanceModifier.fillMaxWidth().height(RowArt.LINE_HEIGHT_DP.dp),
                contentScale = ContentScale.FillBounds,
            )
        }
        val leftColor = when {
            row.oldAsOf != null -> ColorProvider(R.color.stale)
            resets?.soon == true -> ColorProvider(R.color.reset_soon)
            else -> quiet
        }
        // As wide in every row, so that all lines end in the same place.
        val leftBox = if (left.length <= 4) GlanceModifier.width(DAYS_WIDTH) else GlanceModifier.padding(start = 6.dp)
        Box(modifier = leftBox, contentAlignment = Alignment.CenterEnd) {
            Text(left, style = TextStyle(color = leftColor, fontWeight = FontWeight.Medium, fontSize = 13.sp), maxLines = 1)
        }
        Spacer(GlanceModifier.width(6.dp))
        Image(
            provider = ImageProvider(RowArt.ring(context, row.barPct, context.getColor(usageColor(row.barPct, row.colorRes)))),
            contentDescription = "${row.barPct}% used",
            modifier = GlanceModifier.size(RowArt.RING_DP.dp),
        )
    }
}

@Composable
private fun ServiceIcon(row: UsageRow, s: WidgetState) {
    val context = LocalContext.current
    val icon = s.icons[row.id] ?: RowArt.letter(row.name, context.getColor(row.colorRes))
    val mark = when {
        row.opened != null -> if (row.opened) RowArt.CLOSE else RowArt.OPEN
        ServiceIcons.isApi(row.id) -> RowArt.API
        else -> row.short
    }
    val tap = if (row.opened == null) row.onTap else actionRunCallback<ToggleRowAction>(
        actionParametersOf(ToggleRowAction.ID to row.id, ToggleRowAction.OPENED to row.opened)
    )
    Box(
        // Higher and wider than the icon, as a finger is.
        modifier = GlanceModifier.width(ICON_CELL).height(38.dp).clickable(tap),
        contentAlignment = Alignment.CenterStart,
    ) {
        Image(
            provider = ImageProvider(RowArt.icon(context, icon, mark)),
            contentDescription = when (row.opened) {
                null -> row.name
                true -> "Show all services"
                false -> "Show only ${row.name}, with details"
            },
            modifier = GlanceModifier.size(RowArt.ICON_DP.dp),
        )
    }
}

@Composable
private fun CompactLayout(s: WidgetState) {
    Column(modifier = GlanceModifier.fillMaxSize()) {
        Lobster(16.dp)
        Spacer(GlanceModifier.height(6.dp))
        if (!s.showClaude) {
            s.services.filter { it.message == null }.flatMap { it.meters }.filter { it.barPct != null }.take(2)
                .forEach {
                    CompactMeter(it.label.substringBefore(' '), it.barPct ?: 0)
                    Spacer(GlanceModifier.height(6.dp))
                }
            return@Column
        }
        if (s.fiveHourPct != null) {
            CompactMeter("5h", s.fiveHourPct)
            Spacer(GlanceModifier.height(6.dp))
        }
        CompactMeter("Week", s.sevenDayPct)
    }
}

@Composable
private fun CompactMeter(label: String, pct: Int) {
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            Text(
                label,
                style = TextStyle(color = quiet, fontWeight = FontWeight.Bold),
            )
            Spacer(GlanceModifier.defaultWeight())
            Text(
                "$pct%",
                style = TextStyle(color = strong, fontWeight = FontWeight.Bold),
            )
        }
        Spacer(GlanceModifier.height(3.dp))
        Bar(pct)
    }
}

@Composable
private fun Bar(pct: Int, colorRes: Int = R.color.accent) = PlainBar(pct, ColorProvider(usageColor(pct, colorRes)))

/** A service's own color until its limit comes close. */
private fun usageColor(pct: Int, own: Int): Int = when (UsageLevel.of(pct)) {
    UsageLevel.NORMAL -> own
    UsageLevel.HIGH -> R.color.bar_high
    UsageLevel.NEARLY_OUT -> R.color.bar_nearly_out
}

@Composable
private fun PlainBar(pct: Int, color: ColorProvider) {
    LinearProgressIndicator(
        progress = (pct.coerceIn(0, 100)) / 100f,
        modifier = GlanceModifier.fillMaxWidth().height(4.dp).cornerRadius(2.dp),
        color = color,
        backgroundColor = barTrack(),
    )
}

@Composable
private fun Lobster(s: androidx.compose.ui.unit.Dp) {
    Image(
        provider = ImageProvider(R.drawable.ic_lobster),
        contentDescription = "Claude",
        modifier = GlanceModifier.size(s),
    )
}

@Composable
private fun SignInPrompt(compact: Boolean) {
    Column(
        modifier = GlanceModifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Lobster(if (compact) 18.dp else 24.dp)
        Spacer(GlanceModifier.height(6.dp))
        Text(
            if (compact) "Sign in" else "Tap to sign in",
            style = TextStyle(color = strong, fontWeight = FontWeight.Medium),
        )
    }
}

@Composable
private fun Loading(compact: Boolean) {
    Column(
        modifier = GlanceModifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("…", style = TextStyle(color = quiet))
    }
}

@Composable
private fun StaleDot() {
    Box(
        modifier = GlanceModifier.fillMaxSize().padding(2.dp),
        contentAlignment = Alignment.TopEnd,
    ) {
        Box(
            modifier = GlanceModifier
                .size(8.dp)
                .cornerRadius(4.dp)
                .background(ColorProvider(R.color.stale)),
        ) {}
    }
}
