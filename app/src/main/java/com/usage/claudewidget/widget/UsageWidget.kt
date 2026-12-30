package com.usage.claudewidget.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.text.format.DateUtils
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import com.usage.claudewidget.R
import com.usage.claudewidget.data.AuthState
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.data.UsageSnapshot
import com.usage.claudewidget.services.Meter
import com.usage.claudewidget.services.Services
import com.usage.claudewidget.update.Updates
import java.text.DateFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class UsageWidget : GlanceAppWidget() {

    // Reusable buckets; Glance maps any real size to the nearest one that fits. Every drawing makes
    // one picture of the widget for each of them, so a size that looks like another only costs time.
    override val sizeMode = SizeMode.Responsive(
        setOf(
            DpSize(60.dp, 60.dp),    // Compact (~1x1)
        ) + FULL_WIDTHS.flatMap { w -> FULL_HEIGHTS.map { h -> DpSize(w.dp, h.dp) } } +
            // High enough for all rows; wider ones look the same there, so one is enough.
            DpSize(280.dp, ROOMY_MIN_HEIGHT)
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val known = shown.value
        val first = known ?: read(context)
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        coroutineScope {
            // What is known shows at once; whatever changed since then follows.
            if (known != null) launch { read(context) }
            provideContent {
                // Collected here, so that a change shows at once while the widget's session is still
                // open; Glance alone would keep the content it drew when that session started.
                val state = shown.collectAsState().value ?: first
                val resizes = resized.collectAsState().value
                val real = remember(resizes) { realSize(context, widgetId) }
                GlanceTheme { UsageWidgetContent(state, real = real) }
            }
        }
    }

    companion object {
        // Wider: room for "Updated" and "Resets in" (a phone's full width), then for full names.
        private val FULL_WIDTHS = listOf(180, 280, 340)
        // Taller: room for the phone's lines under the list, and for a last row of its own.
        private val FULL_HEIGHTS = listOf(110, TALL_MIN_HEIGHT.value.toInt())

        /** Key of Claude's own rows among the choices of what to show. */
        const val CLAUDE = "claude"

        /** What the widget shows, shared by all its sizes and kept while the app runs. */
        private val shown = MutableStateFlow<WidgetState?>(null)

        /** Goes up with each widget that gets another size. */
        private val resized = MutableStateFlow(0)

        fun onResized() = resized.update { it + 1 }

        /** What the home screen says it gives the widget upright, or null when it doesn't. */
        private fun realSize(context: Context, widgetId: Int): DpSize? {
            val options = AppWidgetManager.getInstance(context)?.getAppWidgetOptions(widgetId) ?: return null
            // Upright, a widget has its smallest width and its largest height.
            val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
            return if (width > 0 && height > 0) DpSize(width.dp, height.dp) else null
        }

        private suspend fun read(context: Context): WidgetState = withContext(Dispatchers.IO) {
            val fresh = StateReader.readState(context)
            // An arrow tapped while this was reading wins.
            fresh.copy(opened = Storage.get(context).opened).also { shown.value = it }
        }

        /** Reads everything again and draws it. */
        suspend fun updateAll(context: Context) {
            read(context)
            UsageWidget().updateAll(context)
        }

        /** Draws only what [change] makes different, without reading the rest again. */
        suspend fun change(context: Context, change: (WidgetState) -> WidgetState) {
            if (shown.value == null) read(context)
            shown.update { it?.let(change) }
            UsageWidget().updateAll(context)
        }
    }
}

/** Everything the widget shows, from what is stored. Slow enough that one drawing should do it once. */
private object StateReader {

    fun readState(context: Context): WidgetState {
        val s = Storage.get(context)
        val now = System.currentTimeMillis()
        val claude = s.shownChoice(CLAUDE) ?: true
        val shown = Services.ALL.filter { it.isShown(s) }
        val services = shown.map { service ->
            val snap = s.serviceSnapshot(service.id)
            fun row(it: Meter) = ServiceMeter(
                label = s.rowName(service.id)
                    ?.let { name -> if (it.label.startsWith(service.rowName)) name + it.label.removePrefix(service.rowName) else null }
                    ?: it.label,
                value = it.figure(preferNumber = s.showsNumber(service.id)),
                barPct = it.usedPct?.roundToInt(),
                resets = TimeFmt.resetTime(it.resetsAtEpochMs, now, TimeFmt.isShortLimit(it.label), it.periodMs),
            )
            ServiceRows(
                id = service.id,
                title = s.rowName(service.id) ?: service.title,
                barColorRes = service.barColorRes,
                url = service.usageUrl,
                message = when {
                    !service.isConnected(s) -> "Tap to connect"
                    s.serviceNeedsAuth(service.id) -> "Tap to reconnect"
                    snap == null && s.serviceTriedAt(service.id) > 0L -> "No figure yet"
                    snap == null -> "Waiting for first update"
                    else -> null
                },
                meters = snap?.meters.orEmpty().map(::row),
                details = snap?.details.orEmpty().map(::row),
                oldAsOf = snap?.fetchedAtEpochMs?.takeIf { service.isConnected(s) && TimeFmt.isStale(it, now, service.refreshEveryMs) }
                    ?.let { clock(it, now) },
            )
        }
        // The oldest figure on show, so the time never claims more than is true.
        val updatedAt = (
            listOf(if (claude && s.isLoggedIn) s.fetchedAt else 0L) +
                shown.filter { it.isConnected(s) && it.refreshEveryMs == 0L }
                    .map { s.serviceSnapshot(it.id)?.fetchedAtEpochMs ?: 0L }
            ).filter { it > 0L }.minOrNull()
        return WidgetState(
            updated = updatedAt?.let { clock(it, now) },
            claudeOldAsOf = s.fetchedAt.takeIf { it > 0L && TimeFmt.isStale(it, now) }?.let { clock(it, now) },
            bottomBar = s.bottomBar,
            editButton = s.editButton,
            editChat = s.editChat,
            battery = if (s.batteryBar) Battery.read(context) else null,
            ring = if (s.ringLine) RingVolume.read(context) else null,
            updates = Updates.offers(context).map { it.name },
            dayMarks = s.dayMarks,
            icons = if (s.displayMode != DisplayMode.BOTH) emptyMap()
            else (shown.map { it.id } + CLAUDE).mapNotNull { id -> ServiceIcons.load(context, id)?.let { id to it } }.toMap(),
            opened = s.opened,
            services = services,
            anyService = shown.any { it.isConnected(s) } || !claude,
            batteryLow = s.batteryLow,
            ringLow = s.ringLow,
            timeRed = s.timeRed,
            showClaude = claude,
            appName = context.getString(R.string.app_name),
            todoButton = s.todoButton,
            claudeName = s.rowName(CLAUDE) ?: "Claude",
            mode = s.displayMode,
            needsLogin = !s.isLoggedIn || s.authState == AuthState.NEEDS_LOGIN,
            hasData = s.hasSnapshot,
            fiveHourPct = s.fiveHourUtil
                .takeIf { UsageSnapshot.fiveHourIsCurrent(it, s.fiveHourReset, now) }?.roundToInt(),
            fiveHourResets = TimeFmt.resetTime(s.fiveHourReset, now, shortLimit = true, periodMs = 5 * HOUR_MS),
            sevenDayPct = s.sevenDayUtil.coerceAtLeast(0f).roundToInt(),
            sevenDayResets = TimeFmt.resetTime(s.sevenDayReset, now, periodMs = WEEK_MS),
            extras = s.extras.map {
                ExtraMeter(
                    label = it.label,
                    pct = it.window.utilization.coerceAtLeast(0f).roundToInt(),
                    resets = TimeFmt.resetTime(it.window.resetsAtEpochMs, now, periodMs = WEEK_MS),
                )
            },
            stale = (claude && s.isLoggedIn && TimeFmt.isStale(s.fetchedAt, now)) || services.any { it.oldAsOf != null },
        )
    }

    /** "6:32 PM", or the date once it's another day. */
    private fun clock(at: Long, now: Long): String =
        DateUtils.formatSameDayTime(at, now, DateFormat.SHORT, DateFormat.SHORT).toString()

    private const val CLAUDE = UsageWidget.CLAUDE
    private const val HOUR_MS = 3_600_000L
    private const val WEEK_MS = 7 * 24 * HOUR_MS
}
