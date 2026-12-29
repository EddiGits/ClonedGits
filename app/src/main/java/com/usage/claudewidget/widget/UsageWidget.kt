package com.usage.claudewidget.widget

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import com.usage.claudewidget.data.AuthState
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.data.UsageSnapshot
import com.usage.claudewidget.services.Services
import java.text.DateFormat
import kotlin.math.roundToInt

class UsageWidget : GlanceAppWidget() {

    // Reusable buckets; Glance maps any real size to the nearest one that fits.
    override val sizeMode = SizeMode.Responsive(
        setOf(
            DpSize(60.dp, 60.dp),    // Compact (~1x1)
        ) + FULL_WIDTHS.flatMap { w -> FULL_HEIGHTS.map { h -> DpSize(w.dp, h.dp) } }
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            GlanceTheme {
                UsageWidgetContent(readState(context))
            }
        }
    }

    private fun readState(context: Context): WidgetState {
        val s = Storage.get(context)
        val now = System.currentTimeMillis()
        val services = Services.ALL.map { service ->
            val snap = s.serviceSnapshot(service.id)
            ServiceRows(
                title = service.title,
                barColorRes = service.barColorRes,
                url = service.usageUrl,
                message = when {
                    !service.isConnected(s) -> "Tap to connect"
                    s.serviceNeedsAuth(service.id) -> "Tap to reconnect"
                    snap == null -> "Waiting for first update"
                    else -> null
                },
                meters = snap?.meters.orEmpty().map {
                    ServiceMeter(
                        label = it.label,
                        value = it.value ?: "${(it.usedPct ?: 0f).roundToInt()}%",
                        barPct = it.usedPct?.roundToInt(),
                        resets = TimeFmt.resetTime(it.resetsAtEpochMs, now, TimeFmt.isShortLimit(it.label)),
                    )
                },
                oldAsOf = snap?.fetchedAtEpochMs?.takeIf { service.isConnected(s) && TimeFmt.isStale(it, now) }
                    ?.let { clock(it, now) },
            )
        }
        // The oldest figure on show, so the time never claims more than is true.
        val updatedAt = (
            listOf(if (s.isLoggedIn) s.fetchedAt else 0L) +
                Services.ALL.filter { it.isConnected(s) }
                    .map { s.serviceSnapshot(it.id)?.fetchedAtEpochMs ?: 0L }
            ).filter { it > 0L }.minOrNull()
        return WidgetState(
            updated = updatedAt?.let { clock(it, now) },
            claudeOldAsOf = s.fetchedAt.takeIf { it > 0L && TimeFmt.isStale(it, now) }?.let { clock(it, now) },
            bottomBar = s.bottomBar,
            channels = s.channels,
            services = services,
            anyService = Services.ALL.any { it.isConnected(s) },
            needsLogin = !s.isLoggedIn || s.authState == AuthState.NEEDS_LOGIN,
            hasData = s.hasSnapshot,
            fiveHourPct = s.fiveHourUtil
                .takeIf { UsageSnapshot.fiveHourIsCurrent(it, s.fiveHourReset, now) }?.roundToInt(),
            fiveHourResets = TimeFmt.resetTime(s.fiveHourReset, now, shortLimit = true),
            sevenDayPct = s.sevenDayUtil.coerceAtLeast(0f).roundToInt(),
            sevenDayResets = TimeFmt.resetTime(s.sevenDayReset, now),
            extras = s.extras.map {
                ExtraMeter(
                    label = it.label,
                    pct = it.window.utilization.coerceAtLeast(0f).roundToInt(),
                    resets = TimeFmt.resetTime(it.window.resetsAtEpochMs, now),
                )
            },
            stale = (s.isLoggedIn && TimeFmt.isStale(s.fetchedAt, now)) || services.any { it.oldAsOf != null },
        )
    }

    /** "6:32 PM", or the date once it's another day. */
    private fun clock(at: Long, now: Long): String =
        DateUtils.formatSameDayTime(at, now, DateFormat.SHORT, DateFormat.SHORT).toString()

    companion object {
        // Wider: room for "Updated" and "Resets in" (a phone's full width), then for full names.
        private val FULL_WIDTHS = listOf(180, 280, 340)
        // Taller: room to keep more channel rows in view.
        private val FULL_HEIGHTS = listOf(110, 170, 260, 360)

        suspend fun updateAll(context: Context) = UsageWidget().updateAll(context)
    }
}
