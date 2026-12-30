package com.usage.claudewidget.widget

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import com.usage.claudewidget.data.ChannelImages
import com.usage.claudewidget.data.Storage

/**
 * The icon of each service's row: the user's own picture, or else the one of the service's app as it
 * is on this phone. None of them is in this app.
 */
object ServiceIcons {
    private const val SIZE = 96

    /** Services share an app: the API rows show the icon of the service they belong to. */
    private class App(val name: String, val packageName: String?)

    private fun appOf(id: String): App? = when (id) {
        "claude", "claude_api" -> App("Claude", "com.anthropic.claude")
        "chatgpt", "openai_api" -> App("ChatGPT", "com.openai.chatgpt")
        "manus" -> App("Manus", "tech.butterfly.app")
        "elevenlabs" -> App("ElevenLabs", null)
        else -> null
    }

    fun isApi(id: String): Boolean = id.endsWith("_api")

    /** Round icons by package; an app's icon hardly ever changes, and a new process looks again. */
    private val cache = LruCache<String, Bitmap>(8)

    /** Null while neither a picture nor the app is there; the row then shows a letter. */
    fun load(context: Context, id: String): Bitmap? {
        ChannelImages.load(context, Storage.get(context).rowIcon(id))?.let { return it }
        val app = appOf(id) ?: return null
        cache.get(app.name)?.let { return it }
        return find(context, app)?.let(::round)?.also { cache.put(app.name, it) }
    }

    private fun find(context: Context, app: App): Drawable? {
        val pm = context.packageManager
        app.packageName?.let {
            try {
                return pm.getApplicationIcon(it)
            } catch (_: PackageManager.NameNotFoundException) {
            }
        }
        // By its name, among all apps that can be opened.
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .firstOrNull { it.loadLabel(pm).toString().startsWith(app.name, ignoreCase = true) }?.loadIcon(pm)
    }

    private fun round(icon: Drawable): Bitmap {
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val c = SIZE / 2f
        canvas.clipPath(Path().apply { addCircle(c, c, c, Path.Direction.CW) })
        if (icon is AdaptiveIconDrawable) {
            // Its layers reach a quarter beyond what shows on each side.
            val over = SIZE / 4
            listOf(icon.background, icon.foreground).forEach { layer ->
                layer?.setBounds(-over, -over, SIZE + over, SIZE + over)
                layer?.draw(canvas)
            }
        } else {
            icon.setBounds(0, 0, SIZE, SIZE)
            icon.draw(canvas)
        }
        return out
    }
}
