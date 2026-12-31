package com.usage.claudewidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws the app's icon, as a whole and in one color, into app/build/preview. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class AppIconTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    /** Four pixels for each unit of the drawing. */
    private fun draw(name: String, back: Int, vararg layers: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(back)
        layers.forEach { context.getDrawable(it)!!.apply { setBounds(0, 0, 432, 432) }.draw(canvas) }
        File("build/preview").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }

    @Test fun theRingGoesFromBlueToOrange() {
        val icon = draw("app-icon", Color.BLACK, R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground)
        val top = icon.getPixel(222, 136)
        val left = icon.getPixel(136, 210)
        assertTrue("the dot in the middle is white", Color.green(icon.getPixel(216, 216)) > 240)
        assertTrue("it starts blue: ${Integer.toHexString(top)}", Color.blue(top) > Color.red(top) + 60)
        assertTrue("it ends orange: ${Integer.toHexString(left)}", Color.red(left) > Color.blue(left) + 60)
        assertTrue("the corner is dark", Color.green(icon.getPixel(20, 420)) < 60)
    }

    @Test fun theOneInOneColorIsClear() {
        val icon = draw("app-icon-one-color", Color.BLACK, R.drawable.ic_launcher_monochrome)
        assertTrue(Color.red(icon.getPixel(216, 216)) > 240 && Color.red(icon.getPixel(296, 216)) > 240)
        assertTrue("nothing between the ring and the dot", Color.red(icon.getPixel(250, 216)) < 20)
    }
}
