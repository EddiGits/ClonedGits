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
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.background
import androidx.glance.layout.Alignment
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
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import com.usage.claudewidget.R
import com.usage.claudewidget.data.ChannelLinks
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
    val channels: List<ChannelChip> = emptyList(),
    /** The service whose details are open, so that only its rows show; see [openedRow]. */
    val opened: String? = null,
    val showClaude: Boolean = true,
    val claudeName: String = "Claude",
    val mode: DisplayMode = DisplayMode.USAGE,
    /** When the figures were fetched, ready to show; null before the first fetch. */
    val updated: String? = null,
    /** Like [ServiceRows.oldAsOf], for Claude's rows. */
    val claudeOldAsOf: String? = null,
    val bottomBar: Boolean = true,
    /** Null while its bar is switched off. */
    val battery: Battery? = null,
    /** Null while its line is switched off. */
    val ring: RingVolume? = null,
    /** Percents below which those two lines change color. */
    val batteryLow: Int = Battery.DEFAULT_LOW,
    val ringLow: Int = RingVolume.DEFAULT_LOW,
    /** The names of the apps that have a newer version ready to install. */
    val updates: List<String> = emptyList(),
)

/** One channel button. An [image] or [emoji] takes the place of the name. */
data class ChannelChip(
    val name: String,
    val url: String,
    val emoji: String? = null,
    val image: Bitmap? = null,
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
private val CHANNEL_HEIGHT = ChannelLinks.PLUS_DP.dp
private const val GLANCE_CHILDREN = 10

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
    // On a short widget the channels go to the end of the list, so the figures keep their room.
    val pinned = height >= 170.dp
    val inner = width - EDGE * 2
    val phone = s.battery != null || s.ring != null
    val openApp = actionStartActivity(Intent(LocalContext.current, MainActivity::class.java))
    Column(modifier = GlanceModifier.fillMaxSize()) {
        val rows = buildList {
            addAll(usageRows(s, width, openApp))
            if (phone && !pinned) add { PhoneLines(s) }
            if (s.channels.isNotEmpty() && !pinned) add { ChannelRow(s.channels, inner) }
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
        if (phone && pinned) PhoneLines(s)
        if (s.channels.isNotEmpty() && pinned) {
            Box(modifier = GlanceModifier.fillMaxWidth().padding(top = 6.dp)) { ChannelRow(s.channels, inner) }
        }
        if (s.bottomBar) {
            Spacer(GlanceModifier.height(8.dp))
            BottomBar()
        }
        if (s.updates.isNotEmpty()) UpdateButton(updateText(s.updates, inner.value - 24f))
        Spacer(GlanceModifier.height(4.dp))
        Strip(s.updated, openApp, roomy = width >= WIDE_MIN_WIDTH)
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
    val color: ColorProvider = accent,
    /** Adds the arrow that opens or closes the row's details; null when it has none. */
    val opened: Boolean? = null,
    /** What the arrow opens, for [ToggleRowAction]. */
    val id: String = "",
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
            listOf(UsageRow(service.title, openApp, message = service.message))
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
                    color = ColorProvider(service.barColorRes),
                    opened = (opened != null).takeIf { i == 0 && service.details.isNotEmpty() },
                    id = service.id,
                )
            }
        }
    }
    val room = width.value - EDGE.value * 2
    // The same wording in every row: the long one only where all of them have the space.
    val long = rows.all { it.message != null || textWidth(it, "Resets in ") <= room }
    return rows.map { row ->
        @Composable {
            ListRow(row.onTap) {
                if (row.message != null) MessageRow(row.name, row.message) else MeterRow(row, s.mode, room, long)
            }
        }
    }
}

private fun claudeRows(s: WidgetState, width: Dp, openApp: Action, open: Boolean): List<UsageRow> = buildList {
    val claude = s.claudeName
    when {
        !s.showClaude -> if (s.services.isEmpty()) {
            add(UsageRow("Total Widget", openApp, message = "Tap to choose what to show"))
        }
        s.needsLogin -> add(UsageRow(claude, openApp, message = "Tap to sign in"))
        !s.hasData -> add(UsageRow(claude, actionRunCallback<RefreshAction>(), message = "Waiting for first update"))
        else -> {
            // Tapping a row opens Claude's usage page, except on the arrow and the name beside it.
            val usagePage = actionRunCallback<OpenClaudeUsageAction>()
            s.fiveHourPct?.let {
                add(
                    UsageRow(
                        "$claude 5-hour", usagePage, value = "$it%", barPct = it,
                        resets = s.fiveHourResets, oldAsOf = s.claudeOldAsOf,
                    )
                )
            }
            val prefix = if (width >= FULL_TEXT_MIN_WIDTH) "$claude · " else ""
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
                )
            )
            if (open) s.extras.forEach { e ->
                add(
                    UsageRow(
                        "$prefix${e.label}", usagePage, value = "${e.pct}%", barPct = e.pct,
                        resets = e.resets, oldAsOf = s.claudeOldAsOf,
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

/** Every channel in one row of equal buttons, then the plus that adds more. */
@Composable
private fun ChannelRow(channels: List<ChannelChip>, width: Dp) {
    val cell = ChannelLinks.cellWidth(width.value, channels.size)
    val add = actionStartActivity(
        Intent(LocalContext.current, MainActivity::class.java).setAction(MainActivity.ACTION_CHANNELS)
    )
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (channels.size < GLANCE_CHILDREN) {
            channels.forEach { Box(modifier = GlanceModifier.defaultWeight()) { ChannelButton(it, cell) } }
        } else {
            // A Glance row drops everything after its tenth child, so long lists go in two halves.
            channels.chunked((channels.size + 1) / 2).forEach { half ->
                Row(modifier = GlanceModifier.defaultWeight()) {
                    half.forEach { Box(modifier = GlanceModifier.defaultWeight()) { ChannelButton(it, cell) } }
                }
            }
        }
        Box(
            modifier = GlanceModifier.size(CHANNEL_HEIGHT).background(barTrack()).cornerRadius(15.dp).clickable(add),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_add),
                contentDescription = "Add channels",
                modifier = GlanceModifier.size(18.dp),
                colorFilter = ColorFilter.tint(strong),
            )
        }
    }
}

/** Opens a channel in the app that handles its address, or else the browser. */
@Composable
private fun ChannelButton(channel: ChannelChip, cell: Float) {
    val open = actionStartActivity(
        Intent(Intent.ACTION_VIEW, Uri.parse(channel.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
    Box(modifier = GlanceModifier.fillMaxWidth().padding(end = ChannelLinks.GAP_DP.dp)) {
        val button = GlanceModifier.fillMaxWidth().height(CHANNEL_HEIGHT).clickable(open)
        if (channel.image != null) {
            Box(modifier = button, contentAlignment = Alignment.Center) {
                Image(
                    provider = ImageProvider(channel.image),
                    contentDescription = channel.name,
                    modifier = GlanceModifier.size((cell - ChannelLinks.GAP_DP).coerceIn(14f, 28f).dp),
                )
            }
        } else {
            val text = ChannelLinks.fit(channel.emoji ?: channel.name, cell)
            Box(modifier = button.background(barTrack()).cornerRadius(13.dp), contentAlignment = Alignment.Center) {
                Text(
                    text,
                    // A letter or an emoji stands in for an icon, so it can be larger.
                    style = TextStyle(color = strong, fontSize = if (ChannelLinks.letters(text).size == 1) 15.sp else 12.sp),
                    maxLines = 1,
                )
            }
        }
    }
}

/** List entries need their own tap action; a tap on one doesn't reach the widget behind it. */
@Composable
private fun ListRow(onTap: Action, content: @Composable () -> Unit) {
    Box(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 16.dp).clickable(onTap)) {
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

/** The phone itself: the battery, and under it how loud it rings, which a tap sets to 80%. */
@Composable
private fun PhoneLines(s: WidgetState) {
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        if (s.battery != null) {
            val low = s.battery.isLow(s.batteryLow)
            PhoneBar(
                if (low) R.id.pill_red else R.id.pill_green, s.battery.pct, "${s.battery.pct}%",
                icon = if (s.battery.charging) "\u26A1" else "\uD83D\uDD0B",
                description = if (s.battery.charging) "Battery, charging" else "Battery",
            )
        }
        if (s.ring != null) {
            val muted = s.ring.mode != RingVolume.Mode.RINGS
            PhoneBar(
                when (s.ring.warning(s.ringLow)) {
                    RingVolume.Warning.VERY_LOW -> R.id.pill_red
                    RingVolume.Warning.LOW -> R.id.pill_orange
                    RingVolume.Warning.NONE -> R.id.pill_blue
                },
                // An empty bar would show no red, so a muted phone fills it.
                if (muted) 100 else s.ring.pct, s.ring.text,
                icon = when (s.ring.mode) {
                    RingVolume.Mode.RINGS -> "\uD83D\uDD14"
                    RingVolume.Mode.VIBRATES -> "\uD83D\uDCF3"
                    RingVolume.Mode.SILENT -> "\uD83D\uDD15"
                },
                description = "Ring volume. Tap for ${RingVolume.TAP_PCT}%",
                GlanceModifier.clickable(actionRunCallback<SetRingAction>()),
            )
        }
    }
}

/** A thick bar with round ends, which Glance's own bar can't have. [barId] is the bar of the right color. */
@Composable
private fun PhoneBar(
    barId: Int,
    pct: Int,
    text: String,
    icon: String,
    description: String,
    modifier: GlanceModifier = GlanceModifier,
) {
    val bar = RemoteViews(LocalContext.current.packageName, R.layout.phone_bar).apply {
        setViewVisibility(barId, View.VISIBLE)
        setProgressBar(barId, 100, pct, false)
        setTextViewText(R.id.pill_text, text)
        setTextViewText(R.id.pill_icon, icon)
        setContentDescription(R.id.pill_icon, description)
    }
    Box(modifier = modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        AndroidRemoteViews(bar, GlanceModifier.fillMaxWidth().height(28.dp))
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

/** Slim last line, there with or without the rows above it: last check, search, sessions pop-up, settings. */
@Composable
private fun Strip(updated: String?, openApp: Action, roomy: Boolean) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().height(22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A narrow widget drops the word, so that the button beside the time always has its room.
        Row(modifier = GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
            if (updated != null) Text(
                if (roomy) "Checked $updated" else updated,
                style = TextStyle(color = quiet, fontSize = 11.sp),
                maxLines = 1,
            )
            StripIcon(
                R.drawable.ic_refresh, "Refresh and look for an app update", actionRunCallback<RefreshAction>(),
                size = 15.dp, width = if (roomy) 34.dp else 26.dp, centered = true,
            )
        }
        val side = if (roomy) 40.dp else 26.dp
        val search = Intent(LocalContext.current, SearchActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        StripIcon(R.drawable.ic_search, "Search in Nova", actionStartActivity(search), width = side)
        val sessions = Intent(LocalContext.current, SessionsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        StripIcon(R.drawable.ic_menu, "Claude Code sessions", actionStartActivity(sessions), width = side)
        StripIcon(R.drawable.ic_settings, "Open Total Widget", openApp, width = side)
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
        modifier = GlanceModifier.size(width = width, height = 22.dp).clickable(onTap),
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
 * Name on the left, quiet reset time and bold figure on the right, slim bar underneath. In the
 * time mode the time left is the figure, and the bar fills as the time runs out; both modes together
 * put that bar close under the usage bar.
 */
@Composable
private fun MeterRow(row: UsageRow, mode: DisplayMode, room: Float, longReset: Boolean) {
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
            if (mode == DisplayMode.TIME) {
                Text(
                    when {
                        // A word in place of a figure, like "No credit yet", says more.
                        resets == null -> if (row.barPct == null) row.value else "No reset date"
                        resets.text == "now" -> "Resets now"
                        else -> "${resets.left} left"
                    },
                    style = TextStyle(color = soonColor ?: strong, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                    maxLines = 1,
                )
            } else {
                val reset = when {
                    // An old figure matters more than when it resets.
                    row.oldAsOf != null -> "as of ${row.oldAsOf} · "
                    resets == null -> null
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
        }
        val gap = if (row.opened == null) 8.dp else 4.dp
        val usage = row.barPct.takeIf { mode != DisplayMode.TIME }
        val time = resets?.gonePct.takeIf { mode != DisplayMode.USAGE }
        if (usage != null) {
            Spacer(GlanceModifier.height(gap))
            Bar(usage, row.color)
        }
        if (time != null) {
            Spacer(GlanceModifier.height(if (usage != null) 3.dp else gap))
            // In the color of its service, like the usage bar above it, and red near the end.
            val nearEnd = resets?.leftPct?.let(TimeFmt::isNearEnd) == true
            PlainBar(time, if (nearEnd) ColorProvider(R.color.bar_nearly_out) else row.color)
        }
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
private fun Bar(pct: Int, color: ColorProvider = accent) {
    PlainBar(
        pct,
        when (UsageLevel.of(pct)) {
            UsageLevel.NORMAL -> color
            UsageLevel.HIGH -> ColorProvider(R.color.bar_high)
            UsageLevel.NEARLY_OUT -> ColorProvider(R.color.bar_nearly_out)
        },
    )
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
