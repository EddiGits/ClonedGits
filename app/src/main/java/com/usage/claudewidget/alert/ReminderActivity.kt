package com.usage.claudewidget.alert

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.ui.openInClaude

/**
 * The pop-up of [Reminders] and [Popups], over whatever is open and over the lock screen. A tap beside
 * it does nothing, so that it isn't lost by accident. What comes while it's open joins it, in one list.
 */
class ReminderActivity : ComponentActivity() {
    private var shown by mutableStateOf(emptyList<Reminder>())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        take(intent, new = savedInstanceState == null)
        val storage = Storage.get(this)
        val senders = Senders(storage.channels, storage.channelIcons, storage.sessions)
        setContent {
            MessageTheme(dark = isSystemInDarkTheme()) {
                val enter = remember { Animatable(0f) }
                LaunchedEffect(Unit) { enter.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 420f)) }
                Box(Modifier.fillMaxSize().safeDrawingPadding().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(0.92f).graphicsLayer {
                            val at = enter.value
                            alpha = (at * 1.6f).coerceIn(0f, 1f)
                            scaleX = 0.88f + 0.12f * at
                            scaleY = 0.88f + 0.12f * at
                            translationY = (1f - at) * 48.dp.toPx()
                        },
                        shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.background,
                    ) {
                        Messages(
                            shown, senders, time = { DateUtils.formatDateTime(this@ReminderActivity, it, DateUtils.FORMAT_SHOW_TIME) },
                            onDone = { answer(it) { if (it.kind == Reminder.Kind.REMINDER) Reminders.done(this@ReminderActivity, it) } },
                            onOpen = { openLink(it); answer(it) {} },
                            onSnooze = { r, minutes -> answer(r) { Reminders.snooze(this@ReminderActivity, r, minutes) } },
                            onClear = { shown.filter { it.kind != Reminder.Kind.REMINDER }.forEach { answer(it) {} } },
                            // A reminder that is only closed comes again.
                            close = { finish() },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        take(intent, new = true)
    }

    private fun take(intent: Intent, new: Boolean) {
        val due = remindersIn(intent)
        // What was already open and has no answer yet stays. The newest is on top.
        shown = (shown.filter { old -> due.none { it.key == old.key } } + due).sortedByDescending { it.at }
        if (shown.isEmpty()) return finish()
        if (!new) return
        Reminders.markShown(this, due.filter { it.kind == Reminder.Kind.REMINDER && !isSample(it) })
        attract()
    }

    private fun answer(reminder: Reminder, keep: () -> Unit) {
        if (!isSample(reminder)) keep()
        getSystemService(NotificationManager::class.java)?.cancel(reminder.key, Reminders.NOTIFICATION)
        shown = shown - reminder
        if (shown.isEmpty()) finish()
    }

    private fun openLink(reminder: Reminder) {
        val link = reminder.link ?: return
        // From the lock screen, Android first asks for the unlock.
        getSystemService(KeyguardManager::class.java)?.takeIf { it.isKeyguardLocked }?.requestDismissKeyguard(this, null)
        openInClaude(this, link)
    }

    /** A sound and a short buzz, as loud as the phone is set for notifications. */
    private fun attract() {
        val use = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        runCatching {
            RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
                ?.apply { audioAttributes = use }?.play()
        }
        if (getSystemService(AudioManager::class.java)?.ringerMode != AudioManager.RINGER_MODE_SILENT) runCatching {
            getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 300, 200, 300), -1), use)
        }
    }

    companion object {
        private const val KEYS = "keys"
        private const val TITLES = "titles"
        private const val DETAILS = "details"
        private const val TIMES = "times"
        private const val KINDS = "kinds"
        private const val LINKS = "links"
        private const val SENDERS = "senders"
        private const val SAMPLE = "sample"

        private fun isSample(r: Reminder) = r.key == SAMPLE

        /** To see what a reminder looks like. */
        fun sample(): Reminder = Reminder(SAMPLE, "This is how a reminder looks", "It comes over any app and over the lock screen.", System.currentTimeMillis())

        fun intent(context: Context, due: List<Reminder>): Intent = Intent(context, ReminderActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(KEYS, due.map { it.key }.toTypedArray())
            .putExtra(TITLES, due.map { it.title }.toTypedArray())
            .putExtra(DETAILS, due.map { it.detail.orEmpty() }.toTypedArray())
            .putExtra(TIMES, due.map { it.at }.toLongArray())
            .putExtra(KINDS, due.map { it.kind.name }.toTypedArray())
            .putExtra(LINKS, due.map { it.link.orEmpty() }.toTypedArray())
            .putExtra(SENDERS, due.map { it.from.orEmpty() }.toTypedArray())

        internal fun remindersIn(intent: Intent): List<Reminder> {
            val titles = intent.getStringArrayExtra(TITLES).orEmpty()
            val details = intent.getStringArrayExtra(DETAILS).orEmpty()
            val kinds = intent.getStringArrayExtra(KINDS).orEmpty()
            val links = intent.getStringArrayExtra(LINKS).orEmpty()
            val senders = intent.getStringArrayExtra(SENDERS).orEmpty()
            val times = intent.getLongArrayExtra(TIMES) ?: LongArray(0)
            return intent.getStringArrayExtra(KEYS).orEmpty().mapIndexedNotNull { i, key ->
                Reminder(
                    key, titles.getOrNull(i) ?: return@mapIndexedNotNull null, details.getOrNull(i)?.ifEmpty { null }, times.getOrNull(i) ?: 0L,
                    Reminder.Kind.entries.find { it.name == kinds.getOrNull(i) } ?: Reminder.Kind.REMINDER, links.getOrNull(i)?.ifEmpty { null },
                    senders.getOrNull(i)?.ifEmpty { null },
                )
            }
        }
    }
}
