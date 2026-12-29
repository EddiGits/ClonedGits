package com.usage.claudewidget.widget

import android.content.Context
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
import com.usage.claudewidget.services.Services
import kotlin.math.roundToInt

class UsageWidget : GlanceAppWidget() {

    // Reusable buckets; Glance maps any real size to the nearest one that fits.
    override val sizeMode = SizeMode.Responsive(
        setOf(
            DpSize(60.dp, 60.dp),    // Compact (~1x1)
            DpSize(180.dp, 110.dp),  // Full
            DpSize(260.dp, 110.dp),  // Full, room for "resets in" after a percentage
            DpSize(320.dp, 110.dp),  // Full, room for it after a credit figure too
        )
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
                    !service.isConnected(s) -> "tap to connect"
                    s.serviceNeedsAuth(service.id) -> "tap to reconnect"
                    snap == null -> "waiting for first update"
                    else -> null
                },
                meters = snap?.meters.orEmpty().map {
                    ServiceMeter(
                        label = it.label,
                        value = it.value ?: "${(it.usedPct ?: 0f).roundToInt()}%",
                        barPct = it.usedPct?.roundToInt(),
                        resets = if (it.resetsAtEpochMs > 0) TimeFmt.resetsIn(it.resetsAtEpochMs, now) else null,
                    )
                },
                stale = service.isConnected(s) && snap != null && TimeFmt.isStale(snap.fetchedAtEpochMs, now),
            )
        }
        return WidgetState(
            services = services,
            anyService = Services.ALL.any { it.isConnected(s) },
            needsLogin = !s.isLoggedIn || s.authState == AuthState.NEEDS_LOGIN,
            hasData = s.hasSnapshot,
            fiveHourPct = s.fiveHourUtil.coerceAtLeast(0f).roundToInt(),
            fiveHourResets = TimeFmt.resetsIn(s.fiveHourReset, now),
            sevenDayPct = s.sevenDayUtil.coerceAtLeast(0f).roundToInt(),
            sevenDayResets = TimeFmt.resetsIn(s.sevenDayReset, now),
            extras = s.extras.map {
                ExtraMeter(
                    label = it.label,
                    pct = it.window.utilization.coerceAtLeast(0f).roundToInt(),
                    resets = TimeFmt.resetsIn(it.window.resetsAtEpochMs, now),
                )
            },
            stale = (s.isLoggedIn && TimeFmt.isStale(s.fetchedAt, now)) || services.any { it.stale },
        )
    }

    companion object {
        suspend fun updateAll(context: Context) = UsageWidget().updateAll(context)
    }
}
