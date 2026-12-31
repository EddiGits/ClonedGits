package com.usage.claudewidget

import android.app.Activity
import android.appwidget.AppWidgetHostView
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.provideContent
import androidx.test.core.app.ApplicationProvider
import com.usage.claudewidget.alert.EndsSoon
import com.usage.claudewidget.alert.MessageTheme
import com.usage.claudewidget.alert.Messages
import com.usage.claudewidget.alert.Reminder
import com.usage.claudewidget.alert.Senders
import com.usage.claudewidget.data.ChannelLink
import com.usage.claudewidget.data.ChannelLinks
import com.usage.claudewidget.data.SessionBook
import com.usage.claudewidget.services.Services
import com.usage.claudewidget.lock.LockQuestion
import com.usage.claudewidget.ui.AppRows
import com.usage.claudewidget.ui.BlackTheme
import com.usage.claudewidget.ui.ChannelList
import com.usage.claudewidget.ui.ChannelRows
import com.usage.claudewidget.ui.Glow
import com.usage.claudewidget.ui.Header
import com.usage.claudewidget.ui.PopupTheme
import com.usage.claudewidget.ui.SectionGroup
import com.usage.claudewidget.ui.SectionInfo
import com.usage.claudewidget.ui.Sections
import com.usage.claudewidget.ui.NewVersions
import com.usage.claudewidget.ui.Step
import com.usage.claudewidget.ui.UpdateRows
import com.usage.claudewidget.ui.glow
import com.usage.claudewidget.update.MyApp
import com.usage.claudewidget.update.Offer
import com.usage.claudewidget.widget.Battery
import com.usage.claudewidget.widget.DayMarks
import com.usage.claudewidget.widget.DisplayMode
import com.usage.claudewidget.widget.ExtraMeter
import com.usage.claudewidget.widget.ResetTime
import com.usage.claudewidget.widget.RingVolume
import com.usage.claudewidget.widget.RowArt
import com.usage.claudewidget.widget.ServiceMeter
import com.usage.claudewidget.widget.ServiceRows
import com.usage.claudewidget.widget.UsageWidgetContent
import com.usage.claudewidget.widget.isLike
import com.usage.claudewidget.widget.openedRow
import com.usage.claudewidget.widget.shortMark
import com.usage.claudewidget.widget.WidgetState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog
import java.io.File
import java.util.concurrent.TimeUnit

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
        return ServiceRows(s.id, s.title, s.barColorRes, s.usageUrl, message, meters.toList())
    }

    private val full = WidgetState(
        needsLogin = false, hasData = true,
        fiveHourPct = 31, fiveHourResets = ResetTime("3h"),
        sevenDayPct = 58, sevenDayResets = ResetTime("4d", left = "4d 6h", leftPct = 61), updated = "6:06 PM",
        extras = listOf(ExtraMeter("Fable", 75, ResetTime("4d", left = "4d 6h", leftPct = 61))),
        stale = false,
        services = listOf(
            rows(
                "chatgpt", null,
                ServiceMeter("ChatGPT 5-hour", "12%", 12, ResetTime("2h", left = "2h 10m", leftPct = 43)),
                ServiceMeter("ChatGPT weekly", "93%", 93, ResetTime("5d", left = "5d 2h", leftPct = 73)),
            ),
            rows("manus", null, ServiceMeter("Manus monthly", "66%", 66, ResetTime("12d", left = "12d 3h", leftPct = 40))),
            rows("elevenlabs", null, ServiceMeter("ElevenLabs monthly", "16%", 16, ResetTime("12d", left = "12d 3h", leftPct = 40))),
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

    private val weekly = full.copy(fiveHourPct = null)

    private val mixed = full.copy(needsLogin = true, hasData = false, extras = emptyList())

    @Test fun drawWide() = draw(
        "wide", full, 370, 480,
        "6:06 PM", "Search", REFRESH, "Claude 5-hour", "Claude weekly",
        "ChatGPT weekly", "Resets in 5d · ", "93%", "Manus monthly", "ElevenLabs monthly", "16%",
    )
    @Test fun drawWithoutBar() =
        draw("no-bar", weekly.copy(bottomBar = false), 300, 420, "Claude weekly", "ElevenLabs monthly", "6:06 PM", "Search in Nova")
    @Test fun drawOldFigures() = draw(
        "old-figures",
        full.copy(claudeOldAsOf = "2:10 PM", services = full.services.map { it.copy(oldAsOf = "1:55 PM") }),
        300, 480, "as of 2:10 PM · ", "as of 1:55 PM · ", "16%",
    )
    @Test fun drawResetSoon() = draw(
        "reset-soon", full.copy(fiveHourPct = null, opened = "claude", sevenDayResets = ResetTime("9h", soon = true)),
        300, 420, "Resets in 9h · ", "Resets in 4d · ",
    )
    @Test fun drawWithCredits() {
        val credits = rows("claude_api", null, ServiceMeter("Claude API monthly", "$152 left", 24, null))
        val more = rows("openai_api", null, ServiceMeter("ChatGPT API monthly", "13%", 13, ResetTime("20d")))
        draw(
            "credits", full.copy(showClaude = false, services = full.services + credits + more), 370, 480,
            "Claude API monthly", "$152 left", "ChatGPT API monthly", "13%",
        )
    }
    @Test fun drawNoCreditYet() {
        val word = rows("openai_api", null, ServiceMeter("ChatGPT API monthly", "No credit yet", null, null))
        draw(
            "no-credit-yet", full.copy(fiveHourPct = null, services = full.services + word, mode = DisplayMode.TIME), 300, 480,
            "ChatGPT API monthly", "No credit yet",
        )
    }
    private val withDetails = weekly.copy(
        services = full.services.map {
            if (it.id != "elevenlabs") it else it.copy(
                details = listOf(
                    ServiceMeter("All 6M credits", "7%", 7, ResetTime("12d", left = "12d 3h", leftPct = 40)),
                    ServiceMeter("Left this month", "1.6M of 2M", null, null),
                    ServiceMeter("Left in all", "5.6M of 6M", null, null),
                ),
            )
        },
    )
    @Test fun drawOpenClaude() = draw(
        "open-claude", withDetails.copy(opened = "claude"), 300, 480, "All models", "Fable", "6:06 PM",
        hidden = listOf("Claude weekly", "ChatGPT weekly", "Manus monthly", "ElevenLabs monthly", "All 6M credits"),
    )
    @Test fun drawOpenElevenLabs() = draw(
        "open-elevenlabs", withDetails.copy(opened = "elevenlabs"), 300, 480,
        "ElevenLabs monthly", "16%", "All 6M credits", "7%", "Left this month", "1.6M of 2M", "Left in all", "5.6M of 6M",
        hidden = listOf("Claude weekly", "ChatGPT weekly", "Manus monthly"),
    )
    @Test fun drawAllClosed() = draw(
        "all-closed", withDetails, 300, 480, "Claude weekly", "ChatGPT weekly", "Manus monthly", "ElevenLabs monthly",
        hidden = listOf("Fable", "All 6M credits", "Left in all"),
    )
    /** An open service that has nothing to open any more has no arrow to close it with either. */
    @Test fun nothingStaysHiddenWithoutAnArrow() {
        assertEquals("claude", openedRow(withDetails.copy(opened = "claude")))
        assertEquals("elevenlabs", openedRow(withDetails.copy(opened = "elevenlabs")))
        assertNull(openedRow(withDetails))
        assertNull(openedRow(withDetails.copy(opened = "claude", needsLogin = true)))
        assertNull(openedRow(withDetails.copy(opened = "claude", extras = emptyList())))
        assertNull(openedRow(withDetails.copy(opened = "claude", showClaude = false)))
        assertNull(openedRow(full.copy(opened = "elevenlabs")))
        assertNull(openedRow(withDetails.copy(opened = "elevenlabs", services = emptyList())))
        assertNull(openedRow(withDetails.copy(opened = "manus")))
    }
    @Test fun drawUpdateButton() =
        draw("update", weekly.copy(updates = listOf("Eddi Station")), 300, 480, "Update Eddi Station", "6:06 PM")
    @Test fun drawUpdatesOfTwoApps() =
        draw("update-two-apps", weekly.copy(updates = listOf("Recipes", "Notes")), 300, 480, "Update Recipes and Notes")
    @Test fun drawUpdatesOfManyApps() = draw(
        "update-many-apps", weekly.copy(updates = listOf("Recipes", "Notes", "Weather Station", "Eddi Station")), 300, 480,
        "Update 4 apps",
    )
    /** The pop-up behind that button, halfway through. */
    @Test @Config(sdk = [34], qualifiers = "w360dp-h640dp-xxhdpi") fun drawUpdatePopUp() {
        fun offer(name: String) = Offer("com.example.${name.lowercase()}", name, "1.2", "1.1", "")
        val offers = listOf("Recipes", "Notes", "Weather", "Games").map(::offer)
        val steps = mapOf(
            offers[0].packageName to Step.Done, offers[1].packageName to Step.Busy("Downloading…", 40),
            offers[2].packageName to Step.Failed("Download error 404"),
        )
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            PopupTheme(dark = true) {
                Surface(Modifier.fillMaxSize()) { Column(Modifier.fillMaxSize().glow(Glow.UPDATES).padding(20.dp)) { UpdateRows(offers, steps, free = false, onUpdate = {}) } }
            }
        }
        org.robolectric.shadows.ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        val view = activity.findViewById<View>(android.R.id.content)
        val bitmap = Bitmap.createBitmap(view.width, view.height / 2, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/preview").apply { mkdirs() }.resolve("update-pop-up.png").outputStream()
            .use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private val phone = weekly.copy(battery = Battery(82, charging = false), ring = RingVolume(60, RingVolume.Mode.RINGS))
    @Test fun drawChargingAndLowVolume() = draw(
        "charging", weekly.copy(battery = Battery(8, charging = true), ring = RingVolume(13, RingVolume.Mode.RINGS)), 300, 480,
        "Charging", "8%", "13%", hidden = listOf("Battery low"),
    )
    /** Both warn: the whole tile is red, on a light and on a dark widget. */
    @Test @Config(sdk = [34], qualifiers = "+night") fun drawWarnings() {
        val low = iconRows.copy(battery = Battery(8, charging = false), ring = RingVolume(0, RingVolume.Mode.VIBRATES))
        draw("warnings", low, 320, 480, "8%", "Battery low", "Vibrate", "Ringer", "Tap for 80%", "Change this widget")
        draw("warning-ring", low.copy(battery = Battery(45, charging = false)), 320, 480, "45%", "Battery", "Vibrate", hidden = listOf("Battery low"))
        draw("warning-battery", low.copy(ring = RingVolume(100, RingVolume.Mode.RINGS)), 300, 480, "Battery low", "100%", hidden = listOf("Vibrate"))
        draw("warnings-narrow", low, 180, 480, "Battery low", "Vibrate")
    }
    /** What warns is red all over, and only that. */
    @Test fun aWarningFillsItsTile() {
        fun red(battery: Int, ring: Int): Boolean {
            draw("warning-check", weekly.copy(battery = Battery(battery, charging = false), ring = RingVolume(ring, RingVolume.Mode.RINGS)), 300, 480)
            val picture = android.graphics.BitmapFactory.decodeFile("build/preview/warning-check.png")
            var count = 0
            for (x in 0 until picture.width step 4) for (y in 0 until picture.height step 4) {
                val c = picture.getPixel(x, y)
                if (android.graphics.Color.red(c) > 180 && android.graphics.Color.green(c) < 60 && android.graphics.Color.blue(c) < 70) count++
            }
            File("build/preview/warning-check.png").delete()
            return count > picture.width * picture.height / 16 / 50
        }
        assertEquals(listOf(false, true, true), listOf(red(82, 60), red(82, 13), red(9, 60)))
    }
    @Test fun drawBatteryNarrow() = draw("battery-narrow", phone, 180, 480, "82%", "60%")
    @Test @Config(sdk = [34], qualifiers = "+night") fun drawBatteryNight() = draw("battery-night", phone, 340, 480, "82%", "60%")
    @Test fun drawBattery() =
        draw("battery", phone, 300, 480, "82%", "Battery", "Open battery settings", "60%", "Ringer", "Tap for 80%", "ElevenLabs monthly", "Search in Nova")
    @Test fun drawBatteryLowAndSilent() =
        draw("battery-low", weekly.copy(battery = Battery(8, charging = false), ring = RingVolume(0, RingVolume.Mode.SILENT), updates = listOf("Recipes", "Notes")), 300, 480, "8%", "Silent", "Update Recipes and Notes")
    @Test fun drawTimeMode() = draw(
        "mode-time", full.copy(fiveHourPct = null, mode = DisplayMode.TIME, claudeName = "Mine"), 300, 480,
        "Mine weekly", "Resets in 4d · ", "58%", "Resets in 12d · ", "16%",
    )
    /** A row as the third look has it: icon, days on a line, what is left, ring. */
    private fun icons(state: WidgetState) = state.copy(
        mode = DisplayMode.BOTH,
        sevenDayResets = ResetTime("4d", left = "4d 6h", leftPct = 61, parts = 7),
        services = state.services.map { service ->
            service.copy(meters = service.meters.map { m ->
                m.copy(resets = m.resets?.copy(parts = if ("monthly" in m.label) 30 else if ("weekly" in m.label) 7 else 5))
            })
        } + rows("claude_api", null, ServiceMeter("Claude API monthly", "31%", 31, ResetTime("9h", soon = true, leftPct = 2, parts = 31))) +
            rows("openai_api", null, ServiceMeter("ChatGPT API monthly", "0%", 0, ResetTime("17d", leftPct = 56, parts = 31))),
    )
    private val iconRows = icons(withDetails).copy(battery = Battery(82, charging = false), ring = RingVolume(60, RingVolume.Mode.RINGS))
    private val noWords = listOf("Claude weekly", "Resets in 4d · ", "58%")
    @Test fun drawIconRows() = draw(
        "icon-rows", iconRows, 360, 480,
        "Show only Claude weekly, with details", "ChatGPT weekly", "Manus monthly", "Claude API monthly", "ChatGPT API monthly",
        "4d", "12d", "9h", "17d", "58% used", "93% used", "0% used", "39% of the time gone", "Search",
        "Claude Duet channels", "Claude Code sessions", "Change this widget", "Lock the phone", hidden = noWords,
    )
    @Test @Config(sdk = [34], qualifiers = "+night") fun drawIconRowsNight() = draw("icon-rows-night", iconRows, 360, 480, "58% used", "4d")
    @Test fun drawIconRowsWithDots() = draw("icon-rows-dots", iconRows.copy(dayMarks = DayMarks.DOTS), 360, 480, "58% used")
    @Test fun drawIconRowsPlain() = draw("icon-rows-plain", iconRows.copy(dayMarks = DayMarks.OFF), 360, 480, "58% used")
    @Test fun drawIconRowsNarrow() = draw("icon-rows-narrow", iconRows.copy(battery = null, ring = null), 180, 480, "58% used", "4d", "ChatGPT weekly")
    @Test fun drawIconRowsShortLimits() = draw(
        "icon-rows-5-hour", icons(full), 300, 480, "Claude 5-hour", "31% used", "3h", "ChatGPT 5-hour", "2h",
    )
    @Test fun drawIconRowsOldAndUnread() = draw(
        "icon-rows-old",
        icons(full).copy(claudeOldAsOf = "2:10 PM", services = notConnected.services + rows("openai_api", null, ServiceMeter("ChatGPT API monthly", "No credit yet", null, null))),
        300, 480, "as of 2:10 PM", "Tap to connect", "No credit yet", "ChatGPT", "Manus",
    )
    /** The details have names, as they share one icon. */
    @Test fun drawIconRowsOpen() {
        draw("icon-rows-open-claude", iconRows.copy(opened = "claude"), 360, 480, "All models", "Fable", "Show all services", "75% used", hidden = listOf("Manus monthly"))
        draw(
            "icon-rows-open-elevenlabs", iconRows.copy(opened = "elevenlabs"), 360, 480,
            "Show all services", "All 6M credits", "7% used", "Left in all", "5.6M of 6M", hidden = listOf("ElevenLabs monthly", "Manus monthly"),
        )
    }
    @Test fun daysAreLeftOutWhereTheyWouldBlur() {
        assertEquals(6, RowArt.days(7, 180f).size)
        assertEquals(29, RowArt.days(30, 180f).size)
        assertEquals(1 / 7f, RowArt.days(7, 180f)[0])
        assertEquals(emptyList<Float>(), RowArt.days(30, 60f))
        assertEquals(emptyList<Float>(), RowArt.days(null, 180f))
        assertEquals(listOf("5h", "1d", null), listOf("ChatGPT 5-hour", "ChatGPT daily", "ChatGPT weekly").map(::shortMark))
    }
    @Test fun drawNearTheEnd() = draw(
        "near-the-end",
        weekly.copy(
            mode = DisplayMode.TIME, sevenDayResets = ResetTime("9h", soon = true, left = "9h 5m", leftPct = 5),
            battery = Battery(67, charging = false), ring = RingVolume(80, RingVolume.Mode.RINGS),
        ),
        314, 480, "Claude weekly", "58%", "67%", "80%",
    )
    /** The channels pop-up, and what the lock asks for the first time. */
    @Test @Config(sdk = [34], qualifiers = "w360dp-h640dp-xxhdpi") fun drawChannelsAndLock() {
        val channels = listOf("Home", "Garden", "Recipes", "Budget").map { ChannelLink(it, "https://claude.ai/messages/$it") }
        popUp("channels-pop-up") { ChannelList(channels, mapOf(channels[1].url to "\uD83C\uDF31"), onOpen = {}, onEdit = {}, close = {}) }
        popUp("channels-light", dark = false) { ChannelList(channels, emptyMap(), onOpen = {}, onEdit = {}, close = {}) }
        popUp("edit-pop-up") {
            ChannelList(channels, emptyMap(), onOpen = {}, onEdit = {}, close = {}, title = "Edit button", line = "In which chat do you change this widget? The pencil opens it from now on.")
        }
        val messages = listOf(
            Reminder("a", "Dinner for four or for six?", "The shopping list depends on it.", 4L, Reminder.Kind.QUESTION, from = "Recipe ideas"),
            Reminder("b", "Call the plumber about the kitchen tap", "Ask for the price first.", 3L),
            Reminder("c", "Waiting for your okay to delete 12 copies", null, 2L, Reminder.Kind.WAITING, from = "Photo sorter"),
            Reminder("d", "The new version is ready", "All 48 tests passed.", 1L, Reminder.Kind.DONE, channels[1].url),
        )
        val senders = Senders(channels, mapOf(channels[1].url to "\uD83C\uDF31"), SessionBook())
        messages.forEach { drawMessages("message-${it.kind.name.lowercase()}", listOf(it), senders, dark = true) }
        drawMessages("message-light", messages.take(1), senders, dark = false)
        drawMessages("messages", messages, senders, dark = true)
        drawMessages("messages-light", messages, senders, dark = false)
        popUp("lock-pop-up") { LockQuestion(onAllow = {}, onAppInfo = {}, close = {}) }
    }

    /** A new version that comes up by itself: alone, while it installs, and with others. */
    @Test @Config(sdk = [34], qualifiers = "w360dp-h640dp-xxhdpi") fun drawNewVersions() {
        val own = Offer("a", "Eddi Station", "1.22", "1.21", "", notes = listOf("Your reminders and a to-do list behind one button", "Every update comes as a pop-up like this one"))
        val more = listOf(Offer("b", "Recipes", "2.1", "2.0", "", notes = listOf("Search by ingredient")), Offer("c", "Notes", "1.4", "1.3", ""), own.copy(notes = emptyList()))
        fun news(name: String, offers: List<Offer>, steps: Map<String, Step> = emptyMap(), dark: Boolean = true, needsOkay: Boolean = false) = popUp(name) {
            MessageTheme(dark) {
                Surface(Modifier.fillMaxSize(), color = androidx.compose.material3.MaterialTheme.colorScheme.background) {
                    NewVersions(offers, steps, free = !needsOkay && steps.values.none { it is Step.Busy }, needsOkay = needsOkay, icon = { null }, onInstall = {}, onAllow = {}, close = {})
                }
            }
        }
        news("new-version", listOf(own))
        news("new-version-light", listOf(own), dark = false)
        news("new-version-installing", listOf(own), mapOf("a" to Step.Busy("Downloading…", 40)))
        news("new-version-allow", listOf(own), needsOkay = true)
        news("new-versions", more, mapOf("b" to Step.Done))
        news("new-versions-light", more, mapOf("b" to Step.Failed("Download error 404")), dark = false)
    }

    private fun drawMessages(name: String, messages: List<Reminder>, senders: Senders, dark: Boolean) = popUp(name) {
        MessageTheme(dark) {
            Surface(Modifier.fillMaxSize()) {
                Messages(messages, senders, time = { "10:30 am" }, onDone = {}, onOpen = {}, onSnooze = { _, _ -> }, onClear = {}, close = {})
            }
        }
    }

    private fun popUp(name: String, dark: Boolean = true, content: @androidx.compose.runtime.Composable () -> Unit) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent { PopupTheme(dark) { Surface(Modifier.fillMaxSize()) { content() } } }
        org.robolectric.shadows.ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        val view = activity.findViewById<View>(android.R.id.content)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/preview").apply { mkdirs() }.resolve("$name.png").outputStream()
            .use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The pop-up that says that credit ends soon. */
    @Test @Config(sdk = [34], qualifiers = "w360dp-h640dp-xxhdpi") fun drawEndAlert() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            PopupTheme(dark = true) {
                Surface { EndsSoon(listOf("ElevenLabs ends in 2 days, 1.6M left to use", "Claude ends in 9 hours, 42% left to use"), close = {}) }
            }
        }
        org.robolectric.shadows.ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        val view = activity.findViewById<View>(android.R.id.content)
        val bitmap = Bitmap.createBitmap(view.width, view.height / 2, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/preview").apply { mkdirs() }.resolve("ends-soon-pop-up.png").outputStream()
            .use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    @Test fun drawPhoneWidth() =
        draw("phone-width", full, 300, 480, "Claude weekly", "Resets in 4d · ", "58%", "Resets in 12d · ", "16%")
    @Test fun drawNarrow() = draw("narrow", full, 220, 480, "Claude", "58%", "ElevenLabs monthly", REFRESH)
    @Test fun drawNarrowest() = draw("narrowest", weekly, 180, 360, "Claude", REFRESH, "6:06 PM", "Search in Nova", "Claude Duet channels", "Claude Code sessions", "Reminders and to-do list", "Change this widget", "Lock the phone", "Open Eddi Station")
    @Test fun drawShort() = draw("short", full, 370, 200, "Claude 5-hour", "31%", "6:06 PM", "Search in Nova", "Reminders and to-do list", "Change this widget")
    @Test fun drawShortAndNarrow() =
        draw("short-narrow", weekly, 180, 200, "Claude", "Search in Nova", "Claude Code sessions", "Lock the phone", hidden = listOf("6:06 PM", "Change this widget"))
    @Test fun thePencilCanBeSwitchedOff() =
        draw("no-pencil", weekly.copy(editButton = false, todoButton = false), 300, 420, "Search in Nova", "Lock the phone", hidden = listOf("Change this widget", "Reminders and to-do list"))
    @Test fun drawNotConnected() =
        draw("not-connected", notConnected, 370, 380, "Claude weekly", "Manus", "Tap to connect")
    @Test fun drawWithoutClaude() = draw("without-claude", mixed, 370, 340, "Claude", "Tap to sign in", "ChatGPT weekly")
    @Test fun drawTiny() = draw("tiny", full, 80, 80, "Week", "58%")
    @Test @Config(sdk = [34], qualifiers = "+night") fun drawNight() =
        draw("night", weekly, 370, 480, "ElevenLabs monthly")

    private fun draw(name: String, state: WidgetState, w: Int, h: Int, vararg expected: String, hidden: List<String> = emptyList()) {
        drawn(name, state, w, h, *expected, hidden = hidden)
    }

    private fun drawn(name: String, state: WidgetState, w: Int, h: Int, vararg expected: String, hidden: List<String> = emptyList()): View = runBlocking {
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
        assertEquals("$name shows a hidden row", emptyList<String>(), hidden.filter { it in shown })
        assertTrue("$name: $missing missing from $shown\n${lists(view)}\n${widgetLog()}", missing.isEmpty())
        view
    }

    /** Where the picture that [says] this is, in dp from the top of [view]. */
    private fun place(view: ViewGroup, says: String) = placeIfThere(view, says)!!

    /** A list holds only the rows that show. */
    private fun placeIfThere(view: ViewGroup, says: String): ClosedFloatingPointRange<Float>? {
        fun find(v: View): View? = when {
            v is ImageView && v.contentDescription?.toString() == says -> v
            v is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { find(v.getChildAt(it)) }
            else -> null
        }
        val rect = android.graphics.Rect()
        val found = find(view) ?: return null
        found.getDrawingRect(rect)
        view.offsetDescendantRectToMyCoords(found, rect)
        return rect.top / SCALE..rect.bottom / SCALE
    }

    /** The size and the rows of the phone it is made for: no gap is left above the battery. */
    @Test @Config(sdk = [34], qualifiers = "+night") fun theRowsUseTheHeightOfAHighWidget() {
        val six = iconRows.copy(bottomBar = false, services = iconRows.services.map { s -> s.copy(meters = s.meters.filterNot { "5-hour" in it.label }) })
        val view = drawn("high-night", six, 335, 495, "58% used", "ChatGPT API monthly", "17d", "82%", "Search") as ViewGroup
        val first = place(view, "58% used")
        val second = place(view, "93% used")
        val last = place(view, "0% used")
        val battery = place(view, "Open battery settings")
        assertTrue("the rows are spread: $first $second", second.start - first.start > 46f)
        assertTrue("all rows are there: $last $battery", last.start > second.start && last.endInclusive < battery.start - 10f)
        assertTrue("no gap above the battery: $last $battery", battery.start - last.endInclusive < 45f)
        draw("high-many-rows", iconRows.copy(bottomBar = false), 335, 495, "ChatGPT API monthly", "17d")
        draw("high-update", six.copy(updates = listOf("Eddi Station")), 335, 495, "ChatGPT API monthly", "Update Eddi Station")
        draw("high-red", six.copy(ring = RingVolume(0, RingVolume.Mode.VIBRATES)), 335, 495, "82%", "Vibrate")
    }
    /** With more rows than fit, the last one that shows is a whole one. */
    @Test @Config(sdk = [34], qualifiers = "+night") fun aLowerWidgetEndsOnAWholeRow() {
        val view = drawn("whole-rows", iconRows, 335, 480, "58% used", "Reminders and to-do list") as ViewGroup
        val end = place(view, "Open battery settings").start - 26f // the tile's edge, the gap and the card's edge
        assertTrue("the fifth is whole", place(view, "16% used").endInclusive <= end)
        assertTrue("the sixth is below", (placeIfThere(view, "31% used")?.start ?: end) >= end)
    }
    @Test fun drawHighByDay() = draw(
        "high-day", iconRows.copy(bottomBar = false, services = iconRows.services.map { s -> s.copy(meters = s.meters.filterNot { "5-hour" in it.label }) }),
        335, 495, "58% used", "17d",
    )

    /** What a home screen says about the size only counts where it fits the picture that it shows. */
    @Test fun aSizeThatMakesNoSenseIsLeftOut() {
        val drawn = DpSize(280.dp, 440.dp)
        assertEquals(
            listOf(true, true, false, false, false),
            listOf(DpSize(335.dp, 495.dp), drawn, DpSize(270.dp, 495.dp), DpSize(335.dp, 300.dp), DpSize(900.dp, 495.dp)).map { it.isLike(drawn) },
        )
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

    /** Every text, and the description of every icon that has room to be seen. */
    private fun texts(view: View): List<String> = when (view) {
        is TextView -> listOf(view.text.toString())
        is ImageView -> if (view.width == 0) emptyList() else listOfNotNull(view.contentDescription?.toString())
        is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    /** The app's list of channels, with a finger dragging the first one down past two others. */
    @Test @Config(sdk = [34], qualifiers = "w360dp-h640dp-xxhdpi") fun draggingMovesAChannel() {
        var links by mutableStateOf(listOf("Home", "Projects", "Research", "Budget").map { ChannelLink(it, "https://claude.ai/messages/$it") })
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column {
                        ChannelRows(
                            links, ticked = setOf(links[0].url), icons = mapOf(links[1].url to "\uD83D\uDE80"), editing = null,
                            onTick = {}, onEdit = {}, onMove = { url, to -> links = ChannelLinks.move(links, url, to) }, editor = {},
                        )
                    }
                }
            }
        }
        fun settle() = org.robolectric.shadows.ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        settle()
        val view = activity.findViewById<View>(android.R.id.content)
        val dp = activity.resources.displayMetrics.density
        val start = SystemClock.uptimeMillis()
        fun touch(action: Int, y: Float) {
            val e = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, view.width - 22 * dp, y * dp, 0)
            view.dispatchTouchEvent(e)
            e.recycle()
            settle()
        }
        touch(MotionEvent.ACTION_DOWN, 24f)
        for (y in 34..124 step 10) touch(MotionEvent.ACTION_MOVE, y.toFloat())
        val bitmap = Bitmap.createBitmap(view.width, (4 * 48 * dp).toInt(), Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/preview").apply { mkdirs() }.resolve("dragging-a-channel.png").outputStream()
            .use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertEquals(listOf("Home", "Projects", "Research", "Budget"), links.map { it.name })
        touch(MotionEvent.ACTION_UP, 124f)
        assertEquals(listOf("Projects", "Research", "Home", "Budget"), links.map { it.name })
    }

    /** The settings, all closed, and then with the list of apps opened by a tap. */
    @Test @Config(sdk = [34], qualifiers = "w360dp-h900dp-xxhdpi") fun settingsOpenWithATap() {
        val green = Color(0xFF22C99A)
        val orange = Color(0xFFE8896B)
        val groups = listOf(
            SectionGroup("Apps", listOf(SectionInfo("apps", "Your apps", "Update Notes", R.drawable.ic_apps, orange, waits = true))),
            SectionGroup(
                "AI services",
                listOf(
                    SectionInfo("claude", "Claude", "58% of the week used", R.drawable.ic_usage, orange),
                    SectionInfo("chatgpt", "ChatGPT", "12% used", R.drawable.ic_usage, green),
                ),
            ),
            SectionGroup(
                "On the widget",
                listOf(
                    SectionInfo("channels", "Claude Duet channels", "4 in the list", R.drawable.ic_chat, orange),
                    SectionInfo("rows", "Rows and names", "6 rows shown", R.drawable.ic_rows, Color.LightGray),
                    SectionInfo("phone", "Battery and ring volume", "Both on", R.drawable.ic_battery, green),
                ),
            ),
        )
        fun app(name: String, state: MyApp.State) = MyApp("com.example.${name.lowercase()}", name, "1.1", null, state)
        val apps = listOf(
            app("Notes", MyApp.State.Update(Offer("com.example.notes", "Notes", "1.2", "1.1", ""))),
            app("Recipes", MyApp.State.UpToDate), app("Weather", MyApp.State.NeedsKey),
        )
        var open by mutableStateOf(emptySet<String>())
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            BlackTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().glow(Glow.SETTINGS).padding(16.dp)) {
                        Header("Eddi Station", "Version 1.24")
                        Sections(groups, open, onToggle = { open = if (it in open) open - it else open + it }) {
                            AppRows(apps, hidden = emptySet(), editing = false, onUpdate = {}, onHide = {})
                        }
                    }
                }
            }
        }
        fun settle() = org.robolectric.shadows.ShadowLooper.idleMainLooper(1000, TimeUnit.MILLISECONDS)
        val view = activity.findViewById<View>(android.R.id.content)
        fun picture(name: String): Bitmap {
            settle()
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File("build/preview").apply { mkdirs() }.resolve("$name.png").outputStream()
                .use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            return bitmap
        }
        val closed = picture("settings-closed")
        assertEquals("black behind the sections", android.graphics.Color.BLACK, closed.getPixel(2, closed.height / 2))
        val dp = activity.resources.displayMetrics.density
        val now = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val e = MotionEvent.obtain(now, SystemClock.uptimeMillis(), action, view.width / 2f, 150 * dp, 0)
            view.dispatchTouchEvent(e)
            e.recycle()
            settle()
        }
        assertEquals(setOf("apps"), open)
        // Nothing draws by itself in this test, and a section only grows from one drawing to the next.
        val frame = Canvas(Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888))
        repeat(60) {
            view.draw(frame)
            org.robolectric.shadows.ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS)
        }
        val opened = picture("settings-apps-open")
        assertFalse("the section is open", closed.sameAs(opened))
    }

    private companion object {
        const val SCALE = 3f
        const val REFRESH = "Refresh and look for an app update"
    }
}
