package com.usage.claudewidget.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.usage.claudewidget.R
import com.usage.claudewidget.auth.LoginActivity
import com.usage.claudewidget.data.FetchResult
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.data.UsageRepository
import com.usage.claudewidget.services.Services
import com.usage.claudewidget.update.Push
import com.usage.claudewidget.widget.LiveService
import com.usage.claudewidget.widget.UsageWidget
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    /** Goes up each time the user comes back, as from one of Android's settings. */
    private var visits by mutableIntStateOf(0)

    override fun onResume() {
        super.onResume()
        visits++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Push.listen(this)
        LiveService.sync(this)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    SetupScreen(addChannels = intent?.action == ACTION_CHANNELS, visits)
                }
            }
        }
    }

    companion object {
        /** Opens the app with the channels at the top, for the plus on the widget. */
        const val ACTION_CHANNELS = "com.usage.claudewidget.CHANNELS"
    }
}

@androidx.compose.runtime.Composable
private fun SetupScreen(addChannels: Boolean, visits: Int) {
    val context = LocalContext.current
    val storage = remember { Storage.get(context) }
    val scope = rememberCoroutineScope()

    var status by remember { mutableStateOf(describe(storage)) }
    var debug by remember { mutableStateOf("") }
    // Bumped after every fetch, so the service cards re-read what was stored.
    var version by remember { mutableIntStateOf(0) }

    val loginLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        status = describe(storage)
    }

    Column(
        modifier = Modifier.fillMaxSize()
            .safeDrawingPadding() // clear of the system bars and the keyboard
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(context.getString(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
        UpdateCard()
        if (addChannels) ChannelsCard(signedIn = storage.isLoggedIn, lookNow = true)
        Text("Claude", style = MaterialTheme.typography.titleMedium)
        Text(status, style = MaterialTheme.typography.bodyMedium)

        Button(onClick = { loginLauncher.launch(Intent(context, LoginActivity::class.java)) }) {
            Text(if (storage.isLoggedIn) "Re-sign in" else "Sign in")
        }

        Services.ALL.forEach { service ->
            ServiceCard(service, version, onChanged = { version++ })
        }

        if (!addChannels) ChannelsCard(signedIn = storage.isLoggedIn, lookNow = false)
        WidgetCard(version)
        AlertCard(visits)
        ChangeLogCard()

        OutlinedButton(onClick = {
            scope.launch {
                debug = "Fetching…"
                debug = when (val r = UsageRepository(context).refresh()) {
                    is FetchResult.Success -> {
                        UsageWidget.updateAll(context)
                        buildString {
                            r.snapshot.fiveHour?.let { append("5-hour: ${it.utilization}%   ") }
                            append("weekly: ${r.snapshot.sevenDay.utilization}%")
                            r.snapshot.extras.forEach {
                                append("\n${it.label}: ${it.window.utilization}%")
                            }
                            append("\nkeys: ${r.snapshot.topLevelKeys.joinToString(", ")}")
                            // Raw value per key, so unexpected window shapes are visible.
                            runCatching {
                                val root = org.json.JSONObject(r.snapshot.rawBody)
                                r.snapshot.topLevelKeys.forEach { k ->
                                    append("\n$k = ${root.opt(k).toString().take(1500)}")
                                }
                            }
                        }
                    }
                    is FetchResult.NeedsLogin -> "Session expired. Sign in again."
                    is FetchResult.Soft -> "Transient: ${r.reason}"
                }
                status = describe(storage)
                Services.refreshConnected(context)
                UsageWidget.updateAll(context)
                version++
            }
        }) { Text("Test fetch now") }

        OutlinedButton(onClick = { requestBatteryExemption(context) }) {
            Text("Disable battery optimization")
        }

        if (debug.isNotBlank()) {
            SelectionContainer {
                Text(debug, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun describe(s: Storage): String = buildString {
    append(if (s.isLoggedIn) "Signed in ✓" else "Not signed in")
    append("\norg: ").append(s.orgId ?: "-")
    if (s.hasSnapshot) {
        append("\nlast:")
        if (s.fiveHourUtil >= 0f) append(" 5-hour ").append(s.fiveHourUtil.toInt()).append("% ")
        append(" weekly ").append(s.sevenDayUtil.toInt()).append("%")
    }
}

private fun requestBatteryExemption(context: Context) {
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    if (!pm.isIgnoringBatteryOptimizations(context.packageName)) {
        val intent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        )
        context.startActivity(intent)
    }
}
