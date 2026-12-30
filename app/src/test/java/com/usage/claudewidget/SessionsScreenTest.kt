package com.usage.claudewidget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.usage.claudewidget.data.ChannelLink
import com.usage.claudewidget.data.SessionBook
import com.usage.claudewidget.data.SessionGroup
import com.usage.claudewidget.ui.PopupTheme
import com.usage.claudewidget.ui.SessionsScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

/** The pop-up with made-up sessions, a finger on it, and its pictures in app/build/preview. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h720dp-xxhdpi")
class SessionsScreenTest {
    private fun s(name: String) = ChannelLink(name, "https://claude.ai/code/session_Example" + name.filter { it.isLetter() })
    private val garden = s("Garden planner")
    private val recipes = s("Recipe book")
    private val timer = s("Tea timer")
    private val start = SessionBook(
        listOf(
            SessionGroup("Apps", listOf(garden, recipes)),
            SessionGroup("Home", listOf(timer, ChannelLink("Shopping list", SessionBook.waitingFor("Shopping list")))),
            SessionGroup("Work", listOf(s("Invoice helper"), s("Mail sorter")), closed = true),
        ),
        pinned = setOf(garden.url),
        realNames = mapOf(timer.url to "Build a small countdown"),
    )
    private var book by mutableStateOf(start)
    private var opened: String? = null
    private val screen = Robolectric.buildActivity(ComponentActivity::class.java)
    private lateinit var activity: ComponentActivity
    private lateinit var view: View
    private var downAt = 0L

    @Before fun show() {
        activity = screen.setup().get()
        draw(dark = true)
    }

    private fun draw(dark: Boolean) {
        activity.setContent {
            PopupTheme(dark) {
                Surface(Modifier.fillMaxSize()) {
                    SessionsScreen(
                        book, emptyList(), message = null, looking = false, offered = null, onOfferedDone = {},
                        onChange = { new, _ -> book = new }, onUndo = null, onMessageGone = {}, onFind = {}, onLoadFile = {},
                        onCopy = {}, onShare = {}, copied = { null }, onOpen = { opened = it }, close = {},
                    )
                }
            }
        }
        settle(300)
        view = activity.findViewById(android.R.id.content)
    }

    /**
     * Lets time pass on the phone's clock and on the real one together: a finger that is held is
     * timed by the real one, which the test's looper doesn't move.
     */
    private fun settle(ms: Long) {
        val until = System.nanoTime() + ms * 1_000_000
        do {
            Thread.sleep(10)
            ShadowLooper.idleMainLooper(10, TimeUnit.MILLISECONDS)
        } while (System.nanoTime() < until)
    }

    @After fun close() {
        screen.pause().stop().destroy()
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
    }

    private fun touch(action: Int, y: Int, then: Long = 50) {
        if (action == MotionEvent.ACTION_DOWN) downAt = SystemClock.uptimeMillis()
        val dp = activity.resources.displayMetrics.density
        val e = MotionEvent.obtain(downAt, SystemClock.uptimeMillis(), action, 120 * dp, y * dp, 0)
        view.dispatchTouchEvent(e)
        e.recycle()
        settle(then)
    }

    private fun picture(name: String): Bitmap {
        settle(300)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/preview").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }

    // The list starts 114 dp down: the title, the search field and a gap. A group's name takes 58 and
    // a session with one line 46: Apps 114, Garden 172, Recipes 218, Home 264.

    @Test fun aTapOpensASession() {
        picture("sessions")
        touch(MotionEvent.ACTION_DOWN, 195)
        touch(MotionEvent.ACTION_UP, 195)
        assertEquals(garden.url, opened)
        assertEquals(start, book)
    }

    @Test fun aLightPhoneHasLightSessions() {
        draw(dark = false)
        val corner = picture("sessions-light").getPixel(view.width / 2, view.height - 4)
        assertEquals(android.graphics.Color.WHITE, corner)
    }

    @Test fun aTapOnAGroupClosesIt() {
        touch(MotionEvent.ACTION_DOWN, 147)
        touch(MotionEvent.ACTION_UP, 147)
        assertEquals(listOf(true, false, true), book.groups.map { it.closed })
    }

    @Test fun holdingShowsTheOptions() {
        val before = picture("sessions")
        touch(MotionEvent.ACTION_DOWN, 241, then = 1500)
        touch(MotionEvent.ACTION_UP, 241)
        assertFalse("the options cover the list", before.sameAs(picture("sessions-options")))
        assertEquals("the hold is no tap", null, opened)
        assertEquals(start, book)
    }

    @Test fun holdingAGroupShowsItsOptions() {
        touch(MotionEvent.ACTION_DOWN, 147, then = 1500)
        touch(MotionEvent.ACTION_UP, 147)
        picture("sessions-group-options")
        assertEquals(start, book)
    }

    @Test fun holdingAndDraggingMovesASession() {
        touch(MotionEvent.ACTION_DOWN, 241, then = 600)
        for (y in 251..296 step 15) touch(MotionEvent.ACTION_MOVE, y)
        picture("sessions-dragging")
        assertEquals("nothing moves before the finger is up", start, book)
        touch(MotionEvent.ACTION_UP, 296)
        assertEquals(listOf(garden), book.groups[0].sessions)
        assertEquals(recipes, book.groups[1].sessions[0])
        assertEquals(null, opened)
    }

    @Test fun aGroupMovesToo() {
        touch(MotionEvent.ACTION_DOWN, 147, then = 600)
        for (y in 162..297 step 15) touch(MotionEvent.ACTION_MOVE, y)
        touch(MotionEvent.ACTION_UP, 297)
        assertEquals(listOf("Home", "Apps", "Work"), book.groups.map { it.name })
    }
}
