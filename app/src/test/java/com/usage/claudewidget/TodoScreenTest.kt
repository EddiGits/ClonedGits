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
import com.usage.claudewidget.alert.Reminder
import com.usage.claudewidget.alert.Reminders
import com.usage.claudewidget.todo.Todo
import com.usage.claudewidget.todo.TodoList
import com.usage.claudewidget.ui.PopupTheme
import com.usage.claudewidget.ui.TodoScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

/** The to-do pop-up with made-up items, a finger on it, and its pictures in app/build/preview. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xxhdpi")
class TodoScreenTest {
    private val now = 1_798_700_000_000L
    private var items by mutableStateOf(
        listOf(
            Todo("plumber", "Call the plumber", at = now + 3_600_000L), Todo("card", "Renew the library card", done = now - 60_000L),
            Todo("invoice", "Send the bakery invoice"), Todo("ink", "Order printer ink", at = now - 3_600_000L),
        ),
    )
    private var reminders by mutableStateOf(emptyList<Reminders.Coming>())
    private var undone: String? = null
    private var trouble by mutableStateOf<String?>(null)
    private var askedWhy = false
    private val screen = Robolectric.buildActivity(ComponentActivity::class.java)
    private lateinit var activity: ComponentActivity
    private lateinit var view: View

    @Before fun show() {
        activity = screen.setup().get()
        draw(dark = true)
        view = activity.findViewById(android.R.id.content)
    }

    private fun draw(dark: Boolean) {
        activity.setContent {
            PopupTheme(dark) {
                Surface(Modifier.fillMaxSize()) {
                    TodoScreen(
                        items, shared = true, onChange = { items = TodoList.apply(items, it) }, whenIs = { if (it > now) "Today, 6:00 pm" else "Yesterday, 9:00 am" },
                        pickTime = { _, _ -> }, close = {}, now = { now },
                        reminders = reminders, onReminderDone = { done -> reminders = reminders.filter { it.reminder != done } },
                        onReminderUndone = { undone = it.title }, trouble = trouble, onTrouble = { askedWhy = true },
                    )
                }
            }
        }
        settle()
    }

    /** On the phone's clock and on the real one together, as in SessionsScreenTest. */
    private fun settle(ms: Long = 200) {
        val until = System.nanoTime() + ms * 1_000_000
        do {
            Thread.sleep(10)
            ShadowLooper.idleMainLooper(10, TimeUnit.MILLISECONDS)
        } while (System.nanoTime() < until)
    }

    /**
     * A screen that is left open with something still moving, like the spot under a finger, takes its
     * next frame along when the test ends. Compose waits for that one and draws nothing new in the
     * tests after it, so each one closes its screen.
     */
    @After fun close() {
        screen.pause().stop().destroy()
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
    }

    private var downAt = 0L
    private fun touch(action: Int, x: Int, y: Int) {
        if (action == MotionEvent.ACTION_DOWN) downAt = SystemClock.uptimeMillis()
        val dp = activity.resources.displayMetrics.density
        val e = MotionEvent.obtain(downAt, SystemClock.uptimeMillis(), action, x * dp, y * dp, 0)
        view.dispatchTouchEvent(e)
        e.recycle()
        settle()
    }

    private fun picture(name: String): Bitmap {
        settle()
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/preview").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }

    // The rows start 76 dp down and are about 58 high with 8 between them; the circle is at the left, the handle at the right.

    @Test fun aTapOnTheCircleTicksIt() {
        picture("to-do")
        touch(MotionEvent.ACTION_DOWN, 40, 104)
        touch(MotionEvent.ACTION_UP, 40, 104)
        assertEquals(listOf("plumber", "card"), items.filter { it.done != null }.map { it.id })
    }

    /** The calendar's reminders are on top, and a tick answers one. */
    @Test fun remindersAreAboveTheList() {
        fun coming(name: String, at: Long) = Reminders.Coming(Reminder("$name $at", name, null, at), at)
        val before = picture("to-do")
        reminders = listOf(coming("Water the plants", now + 60_000L), coming("Pay the piano teacher", now + 120_000L))
        assertFalse("the reminders are on the screen", before.sameAs(picture("reminders-and-to-do")))
        touch(MotionEvent.ACTION_DOWN, 40, 134)
        touch(MotionEvent.ACTION_UP, 40, 134)
        assertEquals(listOf("Pay the piano teacher"), reminders.map { it.reminder.title })
        picture("reminder-done")
        assertNull(undone)
        assertEquals("the list is left alone", 1, items.count { it.done != null })
    }

    @Test fun saysWhenTheCalendarCantBeRead() {
        trouble = "Your calendar couldn't be read, so its reminders are missing here. Tap to see why"
        picture("to-do-trouble")
        touch(MotionEvent.ACTION_DOWN, 180, 110)
        touch(MotionEvent.ACTION_UP, 180, 110)
        assertTrue(askedWhy)
    }

    @Test fun aLightPhoneHasALightList() {
        draw(dark = false)
        assertEquals(android.graphics.Color.WHITE, picture("to-do-light").getPixel(view.width / 2, view.height - 4))
    }

    @Test fun theHandleDragsItToAnotherPlace() {
        touch(MotionEvent.ACTION_DOWN, 322, 104)
        for (y in 114..184 step 10) touch(MotionEvent.ACTION_MOVE, 322, y)
        picture("to-do-dragging")
        touch(MotionEvent.ACTION_UP, 322, 184)
        assertEquals(listOf("invoice", "plumber", "ink"), items.filter { it.done == null }.map { it.id })
    }

    @Test fun aTapOnTheWordsOpensIt() {
        val before = picture("to-do")
        touch(MotionEvent.ACTION_DOWN, 150, 104)
        touch(MotionEvent.ACTION_UP, 150, 104)
        val after = picture("to-do-edit")
        // Far from the finger, which leaves a mark of its own.
        val dp = activity.resources.displayMetrics.density
        fun light(b: Bitmap) = b.getPixel((200 * dp).toInt(), (20 * dp).toInt()).let { android.graphics.Color.red(it) + android.graphics.Color.green(it) + android.graphics.Color.blue(it) }
        assertTrue("the sheet darkens the list: ${light(before)}, ${light(after)}", light(after) < light(before) * 0.7f)
        assertEquals(4, items.size)
    }
}
