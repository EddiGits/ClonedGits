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
import android.net.Uri
import com.usage.claudewidget.R
import com.usage.claudewidget.data.ChannelLink
import com.usage.claudewidget.data.ChannelLinks
import com.usage.claudewidget.ui.MainActivity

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
    /** At least one of [services] is connected, so there's more to show than Claude. */
    val anyService: Boolean = false,
    val channels: List<ChannelLink> = emptyList(),
    /** When the figures were fetched, ready to show; null before the first fetch. */
    val updated: String? = null,
    /** Like [ServiceRows.oldAsOf], for Claude's rows. */
    val claudeOldAsOf: String? = null,
    val bottomBar: Boolean = true,
)

/** One other service (ChatGPT, Manus, ...): its rows, or a [message] in their place. */
data class ServiceRows(
    val title: String,
    val barColorRes: Int,
    val url: String,
    val message: String?,
    val meters: List<ServiceMeter>,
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
    val signInOnly = state.needsLogin && (compact || !state.anyService)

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
            compact -> if (state.hasData) CompactLayout(state) else Loading(compact)
            else -> FullLayout(state, size.width, size.height, scrolls)
        }
        // In the Full layout each row with old figures says so itself.
        if (state.stale && compact && !signInOnly) StaleDot()
    }
}

@Composable
private fun FullLayout(s: WidgetState, width: Dp, height: Dp, scrolls: Boolean) {
    val channelRows = ChannelLinks.rows(s.channels, width.value - EDGE.value * 2)
    // Rows that don't fit above the buttons go to the end of the list, so none is lost.
    val pinned = when {
        height >= 360.dp -> 3
        height >= 260.dp -> 2
        height >= 170.dp -> 1
        else -> 0
    }
    val refresh = actionRunCallback<RefreshAction>()
    val openApp = actionStartActivity(Intent(LocalContext.current, MainActivity::class.java))
    Column(modifier = GlanceModifier.fillMaxSize()) {
        val rows = usageRows(s, width, refresh, openApp) +
            channelRows.drop(pinned).map { row -> @Composable { ChannelListItem(row) } }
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
        // Padding, not spacers: Glance drops everything after a column's tenth child.
        channelRows.take(pinned).forEach {
            Box(modifier = GlanceModifier.fillMaxWidth().padding(top = 6.dp)) { ChannelRow(it) }
        }
        if (s.bottomBar) {
            Spacer(GlanceModifier.height(8.dp))
            BottomBar(s.updated.takeIf { width >= WIDE_MIN_WIDTH }, openApp)
        }
    }
}

/** Claude's rows, then those of every other service, each with its own tap action. */
private fun usageRows(
    s: WidgetState,
    width: Dp,
    refresh: Action,
    openApp: Action,
): List<@Composable () -> Unit> = buildList {
    // Without the bottom bar's gear, the rows are the way into the app.
    fun tap(own: Action) = if (s.bottomBar) own else openApp
    when {
        s.needsLogin -> add { ListRow(openApp) { MessageRow("Claude", "Tap to sign in") } }
        !s.hasData -> add { ListRow(tap(refresh)) { MessageRow("Claude", "Waiting for first update") } }
        else -> {
            val weekly = if (width >= FULL_TEXT_MIN_WIDTH) "Claude weekly" else "Claude"
            s.fiveHourPct?.let { pct ->
                add {
                    ListRow(tap(refresh)) {
                        MeterRow("Claude 5-hour", "$pct%", pct, s.fiveHourResets, s.claudeOldAsOf, width)
                    }
                }
            }
            add {
                ListRow(tap(refresh)) {
                    MeterRow(
                        "$weekly · All models", "${s.sevenDayPct}%", s.sevenDayPct, s.sevenDayResets,
                        s.claudeOldAsOf, width,
                    )
                }
            }
            // Model rows deep-link to the Claude app's Usage screen.
            s.extras.forEach { e ->
                add {
                    ListRow(tap(actionRunCallback<OpenClaudeUsageAction>())) {
                        MeterRow("$weekly · ${e.label}", "${e.pct}%", e.pct, e.resets, s.claudeOldAsOf, width)
                    }
                }
            }
        }
    }
    s.services.forEach { service ->
        if (service.message != null) {
            add { ListRow(openApp) { MessageRow(service.title, service.message) } }
        } else {
            service.meters.forEach { m ->
                add {
                    ListRow(
                        tap(
                            actionRunCallback<OpenServiceAction>(
                                actionParametersOf(OpenServiceAction.URL to service.url)
                            )
                        )
                    ) {
                        MeterRow(
                            m.label, m.value, m.barPct, m.resets, service.oldAsOf, width,
                            ColorProvider(service.barColorRes),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelListItem(row: List<ChannelLink>) {
    Box(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 6.dp)) { ChannelRow(row) }
}

/** Opens channels in the app that handles their address, or else the browser. */
@Composable
private fun ChannelRow(row: List<ChannelLink>) {
    // A Glance row holds ten children, so each chip carries its own gap.
    Row(modifier = GlanceModifier.fillMaxWidth()) {
        row.forEach { channel ->
            Box(modifier = GlanceModifier.padding(end = ChannelLinks.CHIP_GAP_DP.dp)) {
                Box(
                    modifier = GlanceModifier
                        .background(barTrack())
                        .cornerRadius(13.dp)
                        .padding(horizontal = ChannelLinks.CHIP_PADDING_DP.dp, vertical = 5.dp)
                        .clickable(
                            actionStartActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(channel.url))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        ),
                ) {
                    Text(
                        channel.name,
                        style = TextStyle(color = strong, fontSize = 12.sp),
                        maxLines = 1,
                    )
                }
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

/** The four shortcuts, the way into the app, and when the figures were last updated. */
@Composable
private fun BottomBar(updated: String?, openApp: Action) {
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
        BarButton(R.drawable.ic_settings, "Open AI Usage", tint = true, openApp)
        Spacer(GlanceModifier.defaultWeight())
        if (updated != null) {
            Text(updated, style = TextStyle(color = quiet, fontSize = 11.sp), maxLines = 1)
        }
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

/** Fits the reset time to the space a row has: "Resets in 3d · ", "3d · ", or nothing. */
private fun resetText(resets: ResetTime?, value: String, width: Dp): String? {
    val percent = value.length <= 4 // "12%" leaves more room than "84,200 left"
    return when {
        resets == null -> null
        width >= (if (percent) WIDE_MIN_WIDTH else FULL_TEXT_MIN_WIDTH) ->
            if (resets.text == "now") "Resets now · " else "Resets in ${resets.text} · "
        percent || width >= WIDE_MIN_WIDTH -> "${resets.text} · "
        else -> null
    }
}

/** Name on the left, quiet reset time and bold figure on the right, slim bar underneath. */
@Composable
private fun MeterRow(
    name: String,
    value: String,
    barPct: Int?,
    resets: ResetTime?,
    oldAsOf: String?,
    width: Dp,
    barColor: ColorProvider = accent,
) {
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The name gives way first, so the figure is never pushed off the edge.
            Text(
                name,
                style = TextStyle(color = quiet, fontSize = 14.sp),
                modifier = GlanceModifier.defaultWeight(),
                maxLines = 1,
            )
            if (oldAsOf != null) {
                // An old figure matters more than when it resets.
                Text("as of $oldAsOf · ", style = TextStyle(color = ColorProvider(R.color.stale), fontSize = 13.sp), maxLines = 1)
            } else {
                resetText(resets, value, width)?.let {
                    val color = if (resets?.soon == true) ColorProvider(R.color.reset_soon) else quiet
                    Text(it, style = TextStyle(color = color, fontSize = 13.sp), maxLines = 1)
                }
            }
            Text(
                value,
                style = TextStyle(color = strong, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                maxLines = 1,
            )
        }
        if (barPct != null) {
            Spacer(GlanceModifier.height(8.dp))
            Bar(barPct, barColor)
        }
    }
}

@Composable
private fun CompactLayout(s: WidgetState) {
    Column(modifier = GlanceModifier.fillMaxSize()) {
        Lobster(16.dp)
        Spacer(GlanceModifier.height(6.dp))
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
    LinearProgressIndicator(
        progress = (pct.coerceIn(0, 100)) / 100f,
        modifier = GlanceModifier.fillMaxWidth().height(4.dp).cornerRadius(2.dp),
        color = when (UsageLevel.of(pct)) {
            UsageLevel.NORMAL -> color
            UsageLevel.HIGH -> ColorProvider(R.color.bar_high)
            UsageLevel.NEARLY_OUT -> ColorProvider(R.color.bar_nearly_out)
        },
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
