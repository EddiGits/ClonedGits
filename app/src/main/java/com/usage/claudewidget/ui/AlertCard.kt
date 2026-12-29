package com.usage.claudewidget.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.usage.claudewidget.R
import com.usage.claudewidget.alert.EndAlerts
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.widget.LiveService

/** The alert that credit ends soon, and what Android wants allowed for it. [visits] rises on each return. */
@Composable
fun AlertCard(visits: Int) {
    val context = LocalContext.current
    val storage = remember { Storage.get(context) }
    var on by remember { mutableStateOf(storage.endAlerts) }
    val popUps = remember(visits) { Settings.canDrawOverlays(context) }
    var notifies by remember(visits) { mutableStateOf(EndAlerts.canNotify(context)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifies = it }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Alerts", style = MaterialTheme.typography.titleMedium)
            SwitchRow("Pop-up when credit is left and ends soon", on) {
                on = it
                storage.endAlerts = it
                LiveService.sync(context)
            }
            if (on && !popUps) {
                val name = context.getString(R.string.app_name)
                Text(
                    "Android wants your okay once: allow $name to display over other apps. If the switch is " +
                        "gray, open App info of $name, tap the three dots and Allow restricted settings.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                        )
                    }
                }) { Text("Allow pop-ups") }
                if (notifies) {
                    Text("Until then a notification says it.", style = MaterialTheme.typography.bodyMedium)
                } else if (Build.VERSION.SDK_INT >= 33) {
                    TextButton(onClick = { ask.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                        Text("Use a notification instead")
                    }
                }
            }
        }
    }
}
