package com.usage.claudewidget.widget

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.CalendarContract
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.usage.claudewidget.R
import com.usage.claudewidget.alert.AlertBars
import com.usage.claudewidget.alert.CalendarReminders
import com.usage.claudewidget.alert.EndAlerts
import com.usage.claudewidget.alert.Reminders
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.update.UpdateNews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Keeps the widget's battery and ring volume lines live. Android tells only a running app that they
 * changed, so this one keeps running, and draws the widget again when what they show changes. With
 * the screen off it waits for the screen, as nobody sees the widget. It also hears when the phone is
 * unlocked, which is when a waiting alert can show, and wakes Alert Bars when the ring volume gets
 * low, with the screen on or off. A new reminder in the calendar is heard here too, right when the
 * phone gets it.
 *
 * Android wants a notification from such a service. From Android 13 on none appears, unless
 * the user allowed notifications for the alerts; it is then a silent one, as on an older Android.
 */
class LiveService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** What the lines should show; a value that is the same as the last one starts nothing. */
    private val shown = MutableStateFlow<Pair<Battery?, RingVolume?>?>(null)

    /** The ring volume by itself, for [AlertBars]; nothing asks for it, Android tells when it changes. */
    private val ring = MutableStateFlow<RingVolume?>(null)

    private val reports = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // An alert that came up while the phone was locked shows now.
            if (intent.action == Intent.ACTION_USER_PRESENT) scope.launch {
                EndAlerts.check(applicationContext)
                UpdateNews.check(applicationContext)
                Reminders.check(applicationContext, unlocked = true)
            }
            look()
        }
    }

    /** The volume's own message isn't documented, so its stored setting is watched as well. */
    private val settings = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = look()
    }

    /** Goes up with each change of the calendar. */
    private val calendar = MutableStateFlow(0)

    private val events = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = calendar.update { it + 1 }
    }
    private var watchesCalendar = false

    /** Android lets only an app watch it that may read it. */
    private fun watchEvents() {
        if (watchesCalendar || !CalendarReminders.isReady(this)) return
        watchesCalendar = runCatching { contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, events) }.isSuccess
    }

    private fun look() {
        val now = RingVolume.read(this)
        ring.value = now
        if (getSystemService(PowerManager::class.java).isInteractive) shown.value = Battery.read(this) to now
    }

    override fun onCreate() {
        super.onCreate()
        live = this
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction("android.media.VOLUME_CHANGED_ACTION")
        }
        ContextCompat.registerReceiver(this, reports, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, settings)
        watchEvents()
        scope.launch {
            calendar.collectLatest {
                // A sync writes many rows one after the other.
                delay(1_000)
                Reminders.check(applicationContext)
            }
        }
        scope.launch {
            ring.filterNotNull().collectLatest {
                delay(150)
                AlertBars.check(applicationContext, it)
            }
        }
        scope.launch {
            shown.filterNotNull().collectLatest { (battery, ring) ->
                // Holding a volume key gives many steps in a row; one drawing after the last is enough.
                delay(150)
                UsageWidget.change(applicationContext) {
                    it.copy(battery = battery.takeIf { _ -> it.battery != null }, ring = ring.takeIf { _ -> it.ring != null })
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        try {
            ServiceCompat.startForeground(this, 1, notification(), type)
        } catch (_: Exception) {
            // Android doesn't allow it at this moment; the next start of the app tries again.
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun notification() = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_station)
        .setContentTitle("Live battery and volume on the widget")
        .setPriority(NotificationCompat.PRIORITY_MIN)
        .setOngoing(true)
        .build()
        .also {
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CHANNEL, "Live battery and volume", NotificationManager.IMPORTANCE_MIN))
        }

    override fun onDestroy() {
        live = null
        unregisterReceiver(reports)
        contentResolver.unregisterContentObserver(settings)
        contentResolver.unregisterContentObserver(events)
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL = "live"

        @Volatile private var live: LiveService? = null

        /** Once the user allowed the calendar, from the main thread. */
        fun watchCalendar() {
            live?.watchEvents()
        }

        /** Runs it while one of the lines, the alerts, the reminders or the look after Alert Bars are switched on and a widget is on the home screen, and else ends it. */
        fun sync(context: Context) {
            val app = context.applicationContext
            val service = Intent(app, LiveService::class.java)
            val widgets = AppWidgetManager.getInstance(app)
                ?.getAppWidgetIds(ComponentName(app, UsageWidgetReceiver::class.java)) ?: IntArray(0)
            val s = Storage.get(app)
            if (!(s.batteryBar || s.ringLine || s.endAlerts || Reminders.isOn(app) || AlertBars.isOn(app)) || widgets.isEmpty()) {
                app.stopService(service)
            } else if (live == null) {
                // From the background Android may refuse; the lines then follow each refresh until a later start.
                runCatching { ContextCompat.startForegroundService(app, service) }
            }
        }
    }
}
