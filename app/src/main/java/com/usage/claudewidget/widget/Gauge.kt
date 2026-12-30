package com.usage.claudewidget.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import kotlin.math.roundToInt

/**
 * A round gauge with an icon in its middle. Drawn as a picture, since a widget has no part with
 * round ends and a color that runs along it.
 */
object Gauge {
    const val SIZE_DP = 44

    /** The two colors that a gauge runs through, from the bottom to the top. */
    enum class Tone(val deep: Int, val light: Int) {
        GREEN(0xFF1FA97C.toInt(), 0xFF7BE3A1.toInt()),
        BLUE(0xFF5B7CFA.toInt(), 0xFFB18CFF.toInt()),
        /** On a tile that is colored itself. */
        WHITE(0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt()),
    }

    // Visible on a light and on a dark widget.
    private const val TRACK = 0x4D8A8A86

    /** The widget is drawn once for each of its sizes; one picture serves them all. */
    private val cache = LruCache<String, Bitmap>(12)

    fun draw(context: Context, pct: Int, tone: Tone, iconRes: Int): Bitmap {
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val size = (SIZE_DP * context.resources.displayMetrics.density).roundToInt().coerceIn(44, 176)
        val key = "$pct $tone $iconRes $night $size"
        cache.get(key)?.let { return it }
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val width = size * 0.12f
        val edge = RectF(width / 2, width / 2, size - width / 2, size - width / 2)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = width
            strokeCap = Paint.Cap.ROUND
            color = TRACK
        }
        canvas.drawOval(edge, paint)
        if (pct > 0) {
            paint.color = 0xFF000000.toInt()
            paint.shader = LinearGradient(0f, size.toFloat(), 0f, 0f, tone.deep, tone.light, Shader.TileMode.CLAMP)
            canvas.drawArc(edge, -90f, sweep(pct), false, paint)
        }
        context.getDrawable(iconRes)?.mutate()?.let { icon ->
            val from = (size * if (tone == Tone.WHITE) 0.24f else 0.28f).roundToInt()
            icon.setBounds(from, from, size - from, size - from)
            icon.setTint(if (night) tone.light else tone.deep)
            icon.draw(canvas)
        }
        cache.put(key, bitmap)
        return bitmap
    }

    /** Short of a full round until it is full, though the round ends reach a little further. */
    fun sweep(pct: Int): Float = if (pct >= 100) 360f else (pct * 3.6f).coerceIn(4f, 340f)
}
