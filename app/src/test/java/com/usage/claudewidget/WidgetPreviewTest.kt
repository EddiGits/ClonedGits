package com.usage.claudewidget

import android.app.Activity
import android.appwidget.AppWidgetHostView
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.provideContent
import androidx.test.core.app.ApplicationProvider
import com.usage.claudewidget.data.ChannelLink
import com.usage.claudewidget.services.Services
import com.usage.claudewidget.widget.ExtraMeter
import com.usage.claudewidget.widget.ResetTime
import com.usage.claudewidget.widget.ServiceMeter
import com.usage.claudewidget.widget.ServiceRows
import com.usage.claudewidget.widget.UsageWidgetContent
import com.usage.claudewidget.widget.WidgetState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog
import java.io.File

/**
 * Draws the real widget with sample figures into app/build/preview, and checks that its rows are
 * there. The rows are drawn in a plain column: Android leaves a widget's list empty in this test,
 * though a home screen fills it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class WidgetPreviewTest {

    private class Preview(val state: WidgetState) : GlanceAppWidget() {
        override val sizeMode = SizeMode.Exact
        override suspend fun provideGlance(context: Context, id: GlanceId) =
            provideContent { GlanceTheme { UsageWidgetContent(state, scrolls = false) } }
    }

    private fun rows(id: String, message: String?, vararg meters: ServiceMeter): ServiceRows {
        val s = Services.byId(id)!!
        return ServiceRows(s.title, s.barColorRes, s.usageUrl, message, meters.toList())
    }

    private val full = WidgetState(
        needsLogin = false, hasData = true,
        fiveHourPct = 31, fiveHourResets = ResetTime("3h"),
        sevenDayPct = 58, sevenDayResets = ResetTime("4d"), updated = "6:06 PM",
        extras = listOf(ExtraMeter("Fable", 75, ResetTime("4d"))),
        stale = false,
        services = listOf(
            rows(
                "chatgpt", null,
                ServiceMeter("ChatGPT 5-hour", "12%", 12, ResetTime("2h")),
                ServiceMeter("ChatGPT weekly", "93%", 93, ResetTime("5d")),
            ),
            rows("manus", null, ServiceMeter("Manus credits", "2,869 left", 66, ResetTime("12d"))),
            rows("elevenlabs", null, ServiceMeter("ElevenLabs credits", "84,200 left", 16, ResetTime("12d"))),
        ),
        anyService = true,
    )

    private val notConnected = full.copy(
        services = listOf(
            rows("chatgpt", "Tap to connect"),
            rows("manus", "Tap to connect"),
            rows("elevenlabs", "Tap to connect"),
        ),
        anyService = false,
    )

    private val channels = full.copy(
        fiveHourPct = null,
        channels = listOf("Home", "Projects", "Research", "Website", "Budget").map {
            ChannelLink(it, "https://claude.ai/messages/example")
        },
    )

    private val mixed = full.copy(needsLogin = true, hasData = false, extras = emptyList())

    @Test fun drawWide() = draw(
        "wide", full, 370, 480,
        "6:06 PM", "Claude 5-hour", "Claude weekly · All models", "Claude weekly · Fable",
        "ChatGPT weekly", "Resets in 5d · ", "93%", "Manus credits", "ElevenLabs credits", "84,200 left",
    )
    @Test fun drawWithoutBar() =
        draw("no-bar", channels.copy(bottomBar = false), 300, 420, "Claude · All models", "ElevenLabs credits", "Home")
    @Test fun drawOldFigures() = draw(
        "old-figures",
        full.copy(claudeOldAsOf = "2:10 PM", services = full.services.map { it.copy(oldAsOf = "1:55 PM") }),
        300, 480, "as of 2:10 PM · ", "as of 1:55 PM · ", "84,200 left",
    )
    @Test fun drawResetSoon() = draw(
        "reset-soon", full.copy(fiveHourPct = null, sevenDayResets = ResetTime("9h", soon = true)),
        300, 420, "Resets in 9h · ", "Resets in 4d · ",
    )
    @Test fun drawPhoneWidth() =
        draw("phone-width", full, 300, 480, "Claude · Fable", "Resets in 4d · ", "75%", "12d · ", "84,200 left")
    @Test fun drawChannels() =
        draw("channels", channels, 370, 480, "Claude weekly · Fable", "ElevenLabs credits", "Home", "Budget")
    @Test fun drawChannelsSmall() = draw("channels-small", channels, 370, 220, "Claude weekly · All models", "Home")
    @Test fun drawNarrow() = draw("narrow", full, 220, 480, "Claude · All models", "58%", "ElevenLabs credits")
    @Test fun drawShort() = draw("short", full, 370, 200, "Claude 5-hour", "31%")
    @Test fun drawNotConnected() =
        draw("not-connected", notConnected, 370, 380, "Claude weekly · Fable", "Manus", "Tap to connect")
    @Test fun drawWithoutClaude() = draw("without-claude", mixed, 370, 340, "Claude", "Tap to sign in", "ChatGPT weekly")
    @Test fun drawTiny() = draw("tiny", full, 80, 80, "Week", "58%")
    @Test @Config(sdk = [34], qualifiers = "+night") fun drawNight() =
        draw("channels-night", channels, 370, 480, "ElevenLabs credits")

    private fun draw(name: String, state: WidgetState, w: Int, h: Int, vararg expected: String) = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.resources.displayMetrics.density = SCALE
        context.resources.displayMetrics.scaledDensity = SCALE
        val remote = Preview(state).compose(context, size = DpSize(w.dp, h.dp))
        val pw = (w * SCALE).toInt()
        val ph = (h * SCALE).toInt()
        // On a real screen from the start, as a launcher has it.
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val view = AppWidgetHostView(context)
        activity.setContentView(view, FrameLayout.LayoutParams(pw, ph))
        view.updateAppWidget(remote)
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
        val shown = texts(view)
        val missing = expected.filter { it !in shown }
        assertTrue("$name: $missing missing from $shown\n${lists(view)}\n${widgetLog()}", missing.isEmpty())
    }

    /** What became of the list, for when its rows are missing. */
    private fun lists(view: View): List<String> = when (view) {
        is AdapterView<*> -> listOf(
            "${view.javaClass.simpleName} ${view.width}x${view.height} adapter=${view.adapter?.javaClass?.name} " +
                "count=${view.adapter?.count} children=${view.childCount}"
        )
        is ViewGroup -> (0 until view.childCount).flatMap { lists(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun widgetLog(): String = ShadowLog.getLogs()
        .filter { it.type >= Log.WARN }
        .takeLast(12)
        .joinToString("\n") { "${it.tag}: ${it.msg} ${it.throwable ?: ""}" }

    private fun texts(view: View): List<String> = when (view) {
        is TextView -> listOf(view.text.toString())
        is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    private companion object { const val SCALE = 3f }
}
