package com.usage.claudewidget.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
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

private val EDGE = 16.dp
private val COMPACT_MAX_WIDTH = 130.dp
private val WIDE_MIN_WIDTH = 280.dp
private val FULL_TEXT_MIN_WIDTH = 340.dp
private val STRIP_HEIGHT = 30.dp

/** From here on the list keeps room above the phone's lines and two rows of buttons. */
internal val TALL_MIN_HEIGHT = 230.dp
private val TWO_TILES_MIN_WIDTH = 240.dp

/** Just enough for "100%" beside a tile that warns. */
private val CALM_TILE = 118.dp
private val ICON_CELL = 38.dp
private val DAYS_WIDTH = 34.dp
private val ROW_GAP = 8.dp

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
private val background = ColorProvider(R.color.widget_background)
private val strong = ColorProvider(R.color.widget_text)
private val quiet = ColorProvider(R.color.widget_text_quiet)

/** [scrolls] is false only for drawing pictures in tests, where Android leaves widget lists empty. */
@Composable
fun UsageWidgetContent(state: WidgetState, scrolls: Boolean = true) {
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

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(background)
            .cornerRadius(20.dp)
            .padding(if (compact) 8.dp else EDGE)
            .clickable(tap),
    ) {
        when {
            signInOnly -> SignInPrompt(compact)
            !state.hasData && !state.anyService -> Loading(compact)
            compact -> if (state.hasData || !state.showClaude) CompactLayout(state) else Loading(compact)
            else -> FullLayout(state, size.width, size.height, scrolls)
        }
        // In the Full layout each row with old figures says so itself.
        if (state.stale && compact && !signInOnly) StaleDot()
    }
}

@Composable
private fun FullLayout(s: WidgetState, width: Dp, height: Dp, scrolls: Boolean) {
    // On a short widget the phone's own lines go to the end of the list, so the figures keep their room.
    val tall = height >= TALL_MIN_HEIGHT
    val inner = width - EDGE * 2
    val phone = s.battery != null || s.ring != null
    val openApp = actionStartActivity(Intent(LocalContext.current, MainActivity::class.java))
    Column(modifier = GlanceModifier.fillMaxSize()) {
        val rows = buildList {
            addAll(usageRows(s, width, openApp))
            if (phone && !tall) add { PhoneLines(s, inner) }
        }
        if (scrolls) {
            // A list, so a small widget scrolls instead of cutting services off.
            LazyColumn(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                items(rows) { row -> row() }
            }
        } else {
            Column(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                rows.forEach { row -> row() }
            }
        }
        if (phone && tall) PhoneLines(s, inner)
        if (s.bottomBar) {
            Spacer(GlanceModifier.height(8.dp))
            BottomBar()
        }
        if (s.updates.isNotEmpty()) UpdateButton(updateText(s.updates, inner.value - 24f))
        Spacer(GlanceModifier.height(6.dp))
        if (tall) {
            TimeRow(s.updated, width)
            Spacer(GlanceModifier.height(4.dp))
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
private fun usageRows(s: WidgetState, width: Dp, openApp: Action): List<@Composable () -> Unit> {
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
    val room = width.value - EDGE.value * 2
    // The same wording in every row: the long one only where all of them have the space.
    val long = rows.all { it.message != null || textWidth(it, "Resets in ") <= room }
    return rows.map { row ->
        @Composable {
            when {
                s.mode == DisplayMode.BOTH && row.id.isNotEmpty() -> ListRow(row.onTap, gap = ROW_GAP) { IconRow(row, s, room) }
                row.message != null -> ListRow(row.onTap) { MessageRow(row.name, row.message) }
                else -> ListRow(row.onTap) { MeterRow(row, s.mode, room, long, s.timeRed) }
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
private fun ListRow(onTap: Action, gap: Dp = 16.dp, content: @Composable () -> Unit) {
    Box(modifier = GlanceModifier.fillMaxWidth().padding(bottom = gap).clickable(onTap)) {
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
        Row(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 6.dp)) {
            tiles[0](part(batteryWarns, ringWarns, GlanceModifier.defaultWeight()))
            Spacer(GlanceModifier.width(10.dp))
            tiles[1](part(ringWarns, batteryWarns, GlanceModifier.defaultWeight()))
        }
    } else {
        Column(modifier = GlanceModifier.fillMaxWidth()) {
            tiles.forEach { tile -> Box(modifier = GlanceModifier.padding(bottom = 6.dp)) { tile(GlanceModifier.fillMaxWidth()) } }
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
    Row(
        modifier = modifier.background(ColorProvider(if (warns) R.color.warning else R.color.tile)).cornerRadius(20.dp).padding(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
                    color = if (warns) ColorProvider(R.color.on_warning) else strong, fontWeight = FontWeight.Bold,
                    fontSize = if (warns) (if (word) 18.sp else 23.sp) else if (word) 15.sp else 19.sp,
                ),
                maxLines = 1,
            )
            Text(
                label,
                style = TextStyle(color = if (warns) ColorProvider(R.color.on_warning) else quiet, fontSize = if (warns) 12.sp else 11.sp),
                maxLines = 1,
            )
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
        Box(
            modifier = GlanceModifier.fillMaxWidth().height(34.dp).background(accent).cornerRadius(17.dp)
                .clickable(actionStartActivity(open)),
            contentAlignment = Alignment.Center,
        ) {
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
private fun TimeRow(updated: String?, width: Dp) = Row(
    modifier = GlanceModifier.fillMaxWidth().height(STRIP_HEIGHT),
    verticalAlignment = Alignment.CenterVertically,
) {
    TimeAndRefresh(updated)
    Spacer(GlanceModifier.defaultWeight())
    Lists(sideWidth(width))
}

/** The end of the widget: the search bar, as wide as the buttons beside it leave it. */
@Composable
private fun LastRow(s: WidgetState, openApp: Action, width: Dp) = Row(
    modifier = GlanceModifier.fillMaxWidth().height(STRIP_HEIGHT),
    verticalAlignment = Alignment.CenterVertically,
) {
    Box(modifier = GlanceModifier.defaultWeight()) { SearchBar(labeled = width >= WIDE_MIN_WIDTH) }
    if (s.editButton) EditIcon(s.editChat, sideWidth(width))
    SettingsAndLock(openApp, sideWidth(width))
}

/** Both rows in one, on a widget too low for two; what doesn't fit beside the rest gives way. */
@Composable
private fun OnlyRow(s: WidgetState, openApp: Action, width: Dp) = Row(
    modifier = GlanceModifier.fillMaxWidth().height(STRIP_HEIGHT),
    verticalAlignment = Alignment.CenterVertically,
) {
    val side = if (width >= FULL_TEXT_MIN_WIDTH) 30.dp else sideWidth(width) - 4.dp
    TimeAndRefresh(s.updated.takeIf { width >= FULL_TEXT_MIN_WIDTH })
    Box(modifier = GlanceModifier.defaultWeight()) { SearchBar(labeled = false) }
    Lists(side)
    if (s.editButton && width >= WIDE_MIN_WIDTH) EditIcon(s.editChat, side)
    SettingsAndLock(openApp, side)
}

private fun sideWidth(width: Dp): Dp = if (width >= WIDE_MIN_WIDTH) 34.dp else 27.dp

/** Only the time, since the refresh button beside it says what it is. */
@Composable
private fun TimeAndRefresh(time: String?) {
    if (time != null) Text(time, style = TextStyle(color = quiet, fontSize = 11.sp), maxLines = 1)
    StripIcon(
        R.drawable.ic_refresh, "Refresh and look for an app update", actionRunCallback<RefreshAction>(),
        size = 15.dp, width = if (time != null) 32.dp else 26.dp, centered = true,
    )
}

@Composable
private fun Lists(side: Dp) {
    val channels = Intent(LocalContext.current, ChannelsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    StripIcon(R.drawable.ic_chat, "Claude Duet channels", actionStartActivity(channels), width = side)
    val sessions = Intent(LocalContext.current, SessionsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    StripIcon(R.drawable.ic_menu, "Claude Code sessions", actionStartActivity(sessions), width = side)
}

/** Opens the chat in which the user has this widget changed; the first tap asks which one that is. */
@Composable
private fun EditIcon(chat: String?, side: Dp) {
    val pick = Intent(LocalContext.current, ChannelsActivity::class.java).setAction(ChannelsActivity.ACTION_PICK)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    StripIcon(
        R.drawable.ic_edit, "Change this widget",
        if (chat == null) actionStartActivity(pick)
        else actionRunCallback<OpenServiceAction>(actionParametersOf(OpenServiceAction.URL to chat)),
        width = side,
    )
}

@Composable
private fun SettingsAndLock(openApp: Action, side: Dp) {
    StripIcon(R.drawable.ic_settings, "Open ${LocalContext.current.getString(R.string.app_name)}", openApp, width = side)
    StripIcon(R.drawable.ic_lock, "Lock the phone", actionRunCallback<LockAction>(), width = side)
}

/** Opens Nova's search; all of the bar takes the tap. */
@Composable
private fun SearchBar(labeled: Boolean) {
    val search = Intent(LocalContext.current, SearchActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    Row(
        modifier = GlanceModifier.fillMaxWidth().height(STRIP_HEIGHT).background(barTrack()).cornerRadius(STRIP_HEIGHT / 2)
            .padding(horizontal = if (labeled) 10.dp else 4.dp).clickable(actionStartActivity(search)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = if (labeled) Alignment.Start else Alignment.CenterHorizontally,
    ) {
        Image(
            provider = ImageProvider(R.drawable.ic_search),
            contentDescription = "Search in Nova",
            modifier = GlanceModifier.size(16.dp),
            colorFilter = ColorFilter.tint(quiet),
        )
        if (labeled) Text(
            "Search",
            style = TextStyle(color = quiet, fontSize = 13.sp),
            maxLines = 1,
            modifier = GlanceModifier.padding(start = 6.dp),
        )
    }
}

@Composable
private fun StripIcon(
    iconRes: Int,
    contentDescription: String,
    onTap: Action,
    size: Dp = 17.dp,
    width: Dp,
    centered: Boolean = false,
) {
    Box(
        modifier = GlanceModifier.size(width = width, height = STRIP_HEIGHT).clickable(onTap),
        contentAlignment = if (centered) Alignment.Center else Alignment.CenterEnd,
    ) {
        Image(
            provider = ImageProvider(iconRes),
            contentDescription = contentDescription,
            modifier = GlanceModifier.size(size),
            colorFilter = ColorFilter.tint(quiet),
        )
    }
}

@Composable
private fun BarButton(iconRes: Int, contentDescription: String, tint: Boolean, onTap: Action) {
    Box(modifier = GlanceModifier.padding(end = 6.dp)) {
        Box(
            modifier = GlanceModifier
                .background(barTrack())
                .cornerRadius(14.dp)
                .padding(horizontal = 9.dp, vertical = 7.dp)
                .clickable(onTap),
        ) {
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
            Text(left, style = TextStyle(color = leftColor, fontSize = 12.sp), maxLines = 1)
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
        modifier = GlanceModifier.width(ICON_CELL).height(36.dp).clickable(tap),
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
