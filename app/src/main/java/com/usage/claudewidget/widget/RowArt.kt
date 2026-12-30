package com.usage.claudewidget.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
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
    const val ICON_DP = 30
    const val RING_DP = 34
    const val LINE_HEIGHT_DP = 6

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

    /** [gonePct] of the period is over; null leaves the line empty. */
    fun line(context: Context, gonePct: Int?, parts: Int?, marks: DayMarks, color: Int, widthDp: Float): Bitmap {
        val s = scale(context, 2.5f)
        val w = (widthDp * s).roundToInt().coerceAtLeast(8)
        val h = (LINE_HEIGHT_DP * s).roundToInt()
        return cached("line", gonePct, parts, marks, color, w = w, h = h) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = TRACK }
            val r = h / 2f
            drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), r, r, paint)
            if (gonePct != null && gonePct > 0) {
                paint.color = color
                drawRoundRect(0f, 0f, (w * gonePct / 100f).coerceIn(h.toFloat(), w.toFloat()), h.toFloat(), r, r, paint)
            }
            if (marks != DayMarks.OFF) {
                // Cut out, so that the widget behind shows through by day and by night.
                paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                days(parts, widthDp).forEach { share ->
                    val x = w * share
                    if (marks == DayMarks.DOTS) drawCircle(x, r, 1.4f * s, paint)
                    else drawRect(x - 0.75f * s, 0f, x + 0.75f * s, h.toFloat(), paint)
                }
            }
        }
    }

    /** The share that is used, with the number in the middle. */
    fun ring(context: Context, usedPct: Int, color: Int): Bitmap {
        val size = (RING_DP * scale(context)).roundToInt()
        val ink = context.getColor(R.color.widget_text)
        return cached("ring", usedPct, color, ink, w = size, h = size) {
            val width = size * 0.105f
            val edge = RectF(width / 2, width / 2, size - width / 2, size - width / 2)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = width
                strokeCap = Paint.Cap.ROUND
                this.color = TRACK
            }
            drawOval(edge, paint)
            if (usedPct > 0) {
                paint.color = color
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
            drawCircle(size / 2f, size / 2f, size / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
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
