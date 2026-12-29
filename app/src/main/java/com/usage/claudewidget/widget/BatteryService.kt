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
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.usage.claudewidget.R
import com.usage.claudewidget.data.Storage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps the widget's battery bar live. Android tells only a running app that the battery changed, so
 * this one keeps running, and draws the widget again when the percent or the charger changes. With
 * the screen off it waits for the screen, as nobody sees the widget.
 *
 * Android wants a notification from such a service. The app has no permission to show any, so from
 * Android 13 on none appears; an older Android shows a silent one.
 */
class BatteryService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var drawn: Battery? = null

    private val reports = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!getSystemService(PowerManager::class.java).isInteractive) return
            val now = Battery.read(context) ?: return
            if (now == drawn) return
            drawn = now
            scope.launch { UsageWidget.updateAll(applicationContext) }
        }
    }

    override fun onCreate() {
        super.onCreate()
        running = true
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply { addAction(Intent.ACTION_SCREEN_ON) }
        ContextCompat.registerReceiver(this, reports, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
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
        .setSmallIcon(R.drawable.ic_usage)
        .setContentTitle("Live battery bar on the widget")
        .setPriority(NotificationCompat.PRIORITY_MIN)
        .setOngoing(true)
        .build()
        .also {
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CHANNEL, "Live battery bar", NotificationManager.IMPORTANCE_MIN))
        }

    override fun onDestroy() {
        running = false
        unregisterReceiver(reports)
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL = "battery"

        @Volatile private var running = false

        /** Runs it while the bar is switched on and a widget is on the home screen, and else ends it. */
        fun sync(context: Context) {
            val app = context.applicationContext
            val service = Intent(app, BatteryService::class.java)
            val widgets = AppWidgetManager.getInstance(app)
                ?.getAppWidgetIds(ComponentName(app, UsageWidgetReceiver::class.java)) ?: IntArray(0)
            if (!Storage.get(app).batteryBar || widgets.isEmpty()) {
                app.stopService(service)
            } else if (!running) {
                // From the background Android may refuse; the bar then follows each refresh until a later start.
                runCatching { ContextCompat.startForegroundService(app, service) }
            }
        }
    }
}
