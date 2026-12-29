package com.usage.claudewidget.widget

import android.content.Context
import android.media.AudioManager
import kotlin.math.roundToInt

/** How loud the phone rings, as set by its volume keys. */
data class RingVolume(val pct: Int, val mode: Mode) {

    enum class Mode { RINGS, VIBRATES, SILENT }

    /** What stands at the end of the line. */
    val text: String
        get() = when (mode) {
            Mode.RINGS -> "$pct%"
            Mode.VIBRATES -> "Vibrate"
            Mode.SILENT -> "Silent"
        }

    companion object {
        fun read(context: Context): RingVolume? {
            val audio = context.getSystemService(AudioManager::class.java) ?: return null
            return of(
                audio.getStreamVolume(AudioManager.STREAM_RING),
                audio.getStreamMaxVolume(AudioManager.STREAM_RING),
                audio.ringerMode,
            )
        }

        fun of(volume: Int, max: Int, ringerMode: Int): RingVolume? {
            if (max <= 0) return null
            val mode = when (ringerMode) {
                AudioManager.RINGER_MODE_SILENT -> Mode.SILENT
                AudioManager.RINGER_MODE_VIBRATE -> Mode.VIBRATES
                else -> Mode.RINGS
            }
            // Some phones keep the volume they go back to; while muted nothing rings.
            val pct = if (mode == Mode.RINGS) (volume * 100f / max).roundToInt().coerceIn(0, 100) else 0
            return RingVolume(pct, mode)
        }
    }
}
