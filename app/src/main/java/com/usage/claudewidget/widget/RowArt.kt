package com.usage.claudewidget.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.LruCache
import com.usage.claudewidget.R
import kotlin.math.roundToInt

/** How the days show on the time line. */
enum class DayMarks { STROKES, DOTS, OFF }

/**
 * The parts of a row without words: a service's icon with a small mark, the time line with its days,
 * and the ring of what is used. Drawn as pictures, since a widget has no parts like these.
 */
object RowArt {
    const val ICON_DP = 32
    const val RING_DP = 36
    /** With the room for the dot around the line, which is [BAR_DP] high. */
    const val LINE_HEIGHT_DP = 14
    private const val BAR_DP = 7f

    /** Closer together than this, the days would only blur the line. */
    private const val MIN_DAY_DP = 4f
    private const val TRACK = 0x4D8A8A86

    const val API = "API"
    /** The marks that open and close a row's details. */
    const val OPEN = "v"
    const val CLOSE = "^"

    /** The widget is drawn once for each of its sizes; the same picture serves all that it fits. */
    private val cache = LruCache<List<Any?>, Bitmap>(60)

    private fun cached(vararg key: Any?, w: Int, h: Int, draw: Canvas.() -> Unit): Bitmap =
        (key.toList() + listOf(w, h)).let { k ->
            cache.get(k) ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Canvas(it).draw(); cache.put(k, it) }
        }

    /** Pictures stay small: a widget may only carry so many bytes of them. */
    private fun scale(context: Context, max: Float = 3f) = context.resources.displayMetrics.density.coerceIn(1f, max)

    /** Where the days end on a line of [widthDp], as shares of it; none where they'd be too close. */
    fun days(parts: Int?, widthDp: Float): List<Float> =
        if (parts == null || parts < 2 || widthDp / parts < MIN_DAY_DP) emptyList() else (1 until parts).map { it / parts.toFloat() }

    /** Brighter and deeper than [color], for a color that runs along a line or a ring. */
    private fun light(color: Int) = shade(color, saturation = 0.72f, value = 1.12f)
    private fun deep(color: Int) = shade(color, saturation = 1.18f, value = 0.94f)

    private fun shade(color: Int, saturation: Float, value: Float): Int {
        val hsv = FloatArray(3).also { Color.colorToHSV(color, it) }
        hsv[1] = (hsv[1] * saturation).coerceIn(0f, 1f)
        hsv[2] = (hsv[2] * value).coerceIn(0f, 1f)
        return Color.HSVToColor(hsv)
    }

    /** [gonePct] of the period is over, up to a white dot; null leaves the line empty. */
    fun line(context: Context, gonePct: Int?, parts: Int?, marks: DayMarks, color: Int, widthDp: Float): Bitmap {
        val s = scale(context, 2.5f)
        val w = (widthDp * s).roundToInt().coerceAtLeast(8)
        val h = (LINE_HEIGHT_DP * s).roundToInt()
        return cached("line", gonePct, parts, marks, color, w = w, h = h) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = TRACK }
            val y = h / 2f
            val r = BAR_DP * s / 2
            val dot = 4.4f * s
            // The dot stays whole at both ends.
            val end = gonePct?.let { (w * it / 100f).coerceIn(h / 2f, maxOf(h / 2f, w - h / 2f)) }
            drawRoundRect(0f, y - r, w.toFloat(), y + r, r, r, paint)
            if (end != null) {
                paint.color = 0xFF000000.toInt()
                paint.shader = LinearGradient(0f, 0f, end, 0f, deep(color), light(color), Shader.TileMode.CLAMP)
                drawRoundRect(0f, y - r, end, y + r, r, r, paint)
                paint.shader = null
            }
            if (marks != DayMarks.OFF) {
                // Cut out, so that the widget behind shows through by day and by night.
                paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                days(parts, widthDp).forEach { share ->
                    val x = w * share
                    if (marks == DayMarks.DOTS) drawCircle(x, y, 1.4f * s, paint)
                    else drawRect(x - 0.6f * s, y - r, x + 0.6f * s, y + r, paint)
                }
                paint.xfermode = null
            }
            if (end != null) {
                paint.color = (light(color) and 0xFFFFFF) or 0x59000000
                drawCircle(end, y, h / 2f, paint)
                paint.color = 0xFFFFFFFF.toInt()
                drawCircle(end, y, dot, paint)
            }
        }
    }

    /** The share that is used, with the number in the middle. */
    fun ring(context: Context, usedPct: Int, color: Int): Bitmap {
        val size = (RING_DP * scale(context)).roundToInt()
        val ink = context.getColor(R.color.widget_text)
        return cached("ring", usedPct, color, ink, w = size, h = size) {
            val width = size * 0.115f
            val edge = RectF(width / 2, width / 2, size - width / 2, size - width / 2)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = width
                strokeCap = Paint.Cap.ROUND
                this.color = TRACK
            }
            drawOval(edge, paint)
            if (usedPct > 0) {
                paint.color = 0xFF000000.toInt()
                paint.shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), light(color), deep(color), Shader.TileMode.CLAMP)
                drawArc(edge, -90f, Gauge.sweep(usedPct), false, paint)
            }
            val figure = usedPct.toString()
            text(figure, size / 2f, size / 2f, size * if (figure.length > 2) 0.3f else 0.36f, ink)
        }
    }

    /** [icon] made round, with [mark] in its lower corner. */
    fun icon(context: Context, icon: Bitmap, mark: String?): Bitmap {
        val size = (ICON_DP * scale(context)).roundToInt()
        return cached("icon", icon, mark, w = size, h = size) {
            // The mark sticks out a little, so the icon leaves it that room.
            val art = size * 0.93f
            drawBitmap(icon, null, RectF(0f, (size - art) / 2, art, (size + art) / 2), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            if (mark == null) return@cached
            val arrow = mark == OPEN || mark == CLOSE
            val h = size * if (arrow) 0.44f else 0.36f
            val w = if (arrow) h else h * (0.55f + mark.length * 0.48f)
            val box = RectF(size - w, size - h, size.toFloat(), size.toFloat())
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            // A gap around it, whatever is behind the widget.
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            val gap = size * 0.035f
            drawRoundRect(RectF(box).apply { inset(-gap, -gap) }, h, h, paint)
            paint.xfermode = null
            paint.color = 0xFFF5F3EE.toInt()
            drawRoundRect(box, h / 2, h / 2, paint)
            if (arrow) {
                paint.color = INK
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = h * 0.13f
                paint.strokeCap = Paint.Cap.ROUND
                val a = h * 0.19f
                val dy = if (mark == OPEN) a / 2 else -a / 2
                val x = box.centerX()
                val y = box.centerY()
                drawLine(x - a, y - dy, x, y + dy, paint)
                drawLine(x, y + dy, x + a, y - dy, paint)
            } else text(mark, box.centerX(), box.centerY(), h * 0.68f, INK)
        }
    }

    /** Stands in for a service's icon while its app isn't on the phone and no picture was chosen. */
    fun letter(name: String, color: Int): Bitmap {
        val size = 96
        val letter = name.trim().take(1).uppercase()
        return cached("letter", letter, color, w = size, h = size) {
            drawCircle(size / 2f, size / 2f, size / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), light(color), deep(color), Shader.TileMode.CLAMP)
            })
            text(letter, size / 2f, size / 2f, size * 0.5f, INK)
        }
    }

    private const val INK = 0xFF1A1A19.toInt()

    private fun Canvas.text(text: String, x: Float, y: Float, size: Float, color: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
            this.color = color
        }
        drawText(text, x, y - (paint.ascent() + paint.descent()) / 2, paint)
    }
}
