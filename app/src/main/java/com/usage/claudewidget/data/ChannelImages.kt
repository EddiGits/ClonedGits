package com.usage.claudewidget.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.util.LruCache
import java.io.File
import java.util.UUID

/** The user's own pictures for channel buttons: small round copies that stay in the app. */
object ChannelImages {
    private const val PREFIX = "file:"
    private const val SIZE = 84 // 28dp on a sharp phone; a widget's pictures must stay small

    // One Bitmap per file, so the widget's many sizes share it.
    private val cache = LruCache<String, Bitmap>(24)

    fun isImage(icon: String?): Boolean = icon?.startsWith(PREFIX) == true

    /** Copies a picked picture, cropped round. Null when it can't be read as a picture. */
    fun add(context: Context, uri: Uri): String? = try {
        val icon = PREFIX + UUID.randomUUID()
        val round = round(decode(context, uri)!!)
        file(context, icon).apply { parentFile!!.mkdirs() }
            .outputStream().use { round.compress(Bitmap.CompressFormat.PNG, 100, it) }
        cache.put(icon, round)
        icon
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    fun load(context: Context, icon: String?): Bitmap? {
        if (icon == null || !isImage(icon)) return null
        return cache.get(icon)
            ?: BitmapFactory.decodeFile(file(context, icon).path)?.also { cache.put(icon, it) }
    }

    fun delete(context: Context, icon: String?) {
        if (icon == null || !isImage(icon)) return
        cache.remove(icon)
        file(context, icon).delete()
    }

    private fun file(context: Context, icon: String) =
        File(File(context.filesDir, "channel_images"), icon.removePrefix(PREFIX) + ".png")

    private fun decode(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // Also turns photos the right way up.
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSampleSize(sample(info.size.width, info.size.height))
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        val options = BitmapFactory.Options().apply { inSampleSize = sample(bounds.outWidth, bounds.outHeight) }
        return resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, options) }
    }

    private fun sample(w: Int, h: Int): Int = (minOf(w, h) / (SIZE * 2)).coerceAtLeast(1)

    private fun round(source: Bitmap): Bitmap {
        val scale = SIZE.toFloat() / minOf(source.width, source.height)
        val shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        shader.setLocalMatrix(
            Matrix().apply {
                setScale(scale, scale)
                postTranslate((SIZE - source.width * scale) / 2, (SIZE - source.height * scale) / 2)
            }
        )
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader }
        Canvas(out).drawCircle(SIZE / 2f, SIZE / 2f, SIZE / 2f, paint)
        return out
    }
}
