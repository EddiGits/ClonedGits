package com.usage.claudewidget.widget

import android.content.Context
import android.media.AudioManager
import kotlin.math.roundToInt

/** How loud the phone rings, as set by its volume keys. */
data class RingVolume(val pct: Int, val mode: Mode) {

    enum class Mode { RINGS, VIBRATES, SILENT }

    enum class Warning { NONE, LOW, VERY_LOW }

    /** What stands at the end of the line. */
    val text: String
        get() = when (mode) {
            Mode.RINGS -> "$pct%"
            Mode.VIBRATES -> "Vibrate"
            Mode.SILENT -> "Silent"
        }

    /** As in Alert Bars: red when muted or under 10%, orange below the user's own limit. */
    fun warning(below: Int): Warning = when {
        mode != Mode.RINGS || pct < VERY_LOW -> Warning.VERY_LOW
        pct < below -> Warning.LOW
        else -> Warning.NONE
    }

    companion object {
        const val DEFAULT_LOW = 20
        private const val VERY_LOW = 10

        /** What a tap on the line sets. */
        const val TAP_PCT = 80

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
            val mode = when {
                ringerMode == AudioManager.RINGER_MODE_VIBRATE -> Mode.VIBRATES
                ringerMode == AudioManager.RINGER_MODE_SILENT || volume <= 0 -> Mode.SILENT
                else -> Mode.RINGS
            }
            // Some phones keep the volume they go back to; while muted nothing rings.
            val pct = if (mode == Mode.RINGS) (volume * 100 / max).coerceIn(0, 100) else 0
            return RingVolume(pct, mode)
        }

        /** Whether the phone rings as a tap wants it to. */
        fun isAsTapped(context: Context): Boolean {
            val audio = context.getSystemService(AudioManager::class.java) ?: return true
            return audio.getStreamVolume(AudioManager.STREAM_RING) == tapStep(audio.getStreamMaxVolume(AudioManager.STREAM_RING))
        }

        /** The phone's own step that is nearest to [TAP_PCT]. */
        fun tapStep(max: Int): Int = (max * TAP_PCT / 100f).roundToInt()

        /**
         * Rings at [TAP_PCT] from now on, and shows the phone's own volume bar as its keys do. Throws a SecurityException where that would end silent mode
         * or Do Not Disturb, which Android only lets an app do that the user allowed to.
         */
        fun setToTap(context: Context) {
            val audio = context.getSystemService(AudioManager::class.java) ?: return
            if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
            audio.setStreamVolume(
                AudioManager.STREAM_RING, tapStep(audio.getStreamMaxVolume(AudioManager.STREAM_RING)), AudioManager.FLAG_SHOW_UI,
            )
        }
    }
}
