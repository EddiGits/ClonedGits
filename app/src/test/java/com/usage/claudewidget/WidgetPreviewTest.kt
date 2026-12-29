package com.usage.claudewidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.provideContent
import androidx.test.core.app.ApplicationProvider
import com.usage.claudewidget.services.Services
import com.usage.claudewidget.widget.ExtraMeter
import com.usage.claudewidget.widget.ServiceMeter
import com.usage.claudewidget.widget.ServiceRows
import com.usage.claudewidget.widget.UsageWidgetContent
import com.usage.claudewidget.widget.WidgetState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws the real widget with sample figures into app/build/preview. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class WidgetPreviewTest {

    private class Preview(val state: WidgetState) : GlanceAppWidget() {
        override val sizeMode = SizeMode.Exact
        override suspend fun provideGlance(context: Context, id: GlanceId) =
            provideContent { GlanceTheme { UsageWidgetContent(state) } }
    }

    private fun rows(id: String, message: String?, vararg meters: ServiceMeter): ServiceRows {
        val s = Services.byId(id)!!
        return ServiceRows(s.title, s.barColorRes, s.usageUrl, message, meters.toList(), stale = false)
    }

    private val full = WidgetState(
        needsLogin = false, hasData = true,
        fiveHourPct = 31, fiveHourResets = "3h 12m",
        sevenDayPct = 58, sevenDayResets = "4d 2h",
        extras = listOf(ExtraMeter("Fable only", 74, "4d 2h")),
        stale = false,
        services = listOf(
            rows(
                "chatgpt", null,
                ServiceMeter("ChatGPT 5H", "12%", 12, "2h 40m"),
                ServiceMeter("ChatGPT 1W", "43%", 43, "5d 6h"),
            ),
            rows("manus", null, ServiceMeter("Manus", "2,869 left", 66, "12d 3h")),
            rows("elevenlabs", null, ServiceMeter("ElevenLabs", "84,200 left", 16, "12d 9h")),
        ),
        anyService = true,
    )

    private val notConnected = full.copy(
        services = listOf(
            rows("chatgpt", "tap to connect"),
            rows("manus", "tap to connect"),
            rows("elevenlabs", "tap to connect"),
        ),
        anyService = false,
    )

    private val mixed = full.copy(needsLogin = true, hasData = false, extras = emptyList())

    @Test fun drawWide() = draw("wide", full, 340, 400)
    @Test fun drawNarrow() = draw("narrow", full, 220, 380)
    @Test fun drawShort() = draw("short", full, 340, 200)
    @Test fun drawNotConnected() = draw("not-connected", notConnected, 340, 300)
    @Test fun drawWithoutClaude() = draw("without-claude", mixed, 340, 300)
    @Test fun drawTiny() = draw("tiny", full, 80, 80)
    @Test @Config(sdk = [34], qualifiers = "+night") fun drawNight() = draw("wide-night", full, 340, 400)

    private fun draw(name: String, state: WidgetState, w: Int, h: Int) = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.resources.displayMetrics.density = SCALE
        context.resources.displayMetrics.scaledDensity = SCALE
        val remote = Preview(state).compose(context, size = DpSize(w.dp, h.dp))
        val view = remote.apply(context, FrameLayout(context))
        val pw = (w * SCALE).toInt()
        val ph = (h * SCALE).toInt()
        repeat(2) { // the list fills itself in on the second pass
            view.measure(
                View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(ph, View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, pw, ph)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
        }
        val bitmap = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val out = File("build/preview").apply { mkdirs() }.resolve("$name.png")
        out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(out.length() > 0)
    }

    private companion object { const val SCALE = 3f }
}
