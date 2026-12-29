package com.usage.claudewidget.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.usage.claudewidget.auth.LoginActivity
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.services.Connect
import com.usage.claudewidget.services.ServiceResult
import com.usage.claudewidget.services.Services
import com.usage.claudewidget.services.UsageService
import com.usage.claudewidget.widget.UsageWidget
import com.usage.claudewidget.work.RefreshScheduler
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Connect, check and disconnect one service. [version] changes whenever stored figures may have. */
@Composable
fun ServiceCard(service: UsageService, version: Int, onChanged: () -> Unit) {
    val context = LocalContext.current
    val storage = remember { Storage.get(context) }
    val scope = rememberCoroutineScope()

    var key by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    val connected = remember(version) { service.isConnected(storage) }
    val needsAuth = remember(version) { storage.serviceNeedsAuth(service.id) }
    val snapshot = remember(version) { storage.serviceSnapshot(service.id) }

    fun check() {
        busy = true
        problem = null
        scope.launch {
            problem = when (val r = Services.refresh(context, service)) {
                is ServiceResult.Success -> null
                is ServiceResult.NeedsAuth -> r.reason
                is ServiceResult.Soft -> "Couldn't update: ${r.reason}"
            }
            RefreshScheduler.ensurePeriodic(context)
            UsageWidget.updateAll(context)
            busy = false
            onChanged()
        }
    }

    val login = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (service.connect is Connect.WebLogin || service.isConnected(storage)) check()
    }
    var whole by remember { mutableStateOf(false) }

    fun openPage(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(service.title, style = MaterialTheme.typography.titleMedium)

            if (connected && snapshot != null) {
                snapshot.meters.forEach { m ->
                    val used = m.usedPct?.let { "${it.roundToInt()}% used" }
                    Text("${m.label}: ${listOfNotNull(used, m.value).joinToString(" · ")}")
                }
                if (snapshot.detail.isNotBlank()) {
                    Text(snapshot.detail, style = MaterialTheme.typography.bodySmall)
                }
                snapshot.whole?.let { all ->
                    TextButton(onClick = { whole = !whole }) { Text(if (whole) "All credits ▴" else "All credits ▾") }
                    if (whole) {
                        Text("${all.label}: ${all.value}")
                        LinearProgressIndicator(
                            progress = { (all.usedPct ?: 0f) / 100f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text("${(all.usedPct ?: 0f).roundToInt()}% used", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            val message = when {
                busy -> "Checking…"
                problem != null -> problem
                connected && needsAuth -> "Needs a new sign-in or key"
                else -> null
            }
            if (message != null) Text(message, color = MaterialTheme.colorScheme.primary)

            if (!connected || needsAuth) {
                when (val c = service.connect) {
                    is Connect.ApiKey -> {
                        Text(c.hint, style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(
                            value = key,
                            onValueChange = { key = it },
                            label = { Text("${service.title} API key") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                autoCorrectEnabled = false,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = !busy && key.isNotBlank(),
                                onClick = {
                                    // Pasted keys often carry spaces or a line break.
                                    storage.setServiceSecret(service.id, key.filterNot { it.isWhitespace() })
                                    key = ""
                                    check()
                                },
                            ) { Text("Save key") }
                            TextButton(onClick = { openPage(c.keyPageUrl) }) { Text("Open key page") }
                        }
                    }
                    is Connect.WebLogin -> {
                        Text(c.hint, style = MaterialTheme.typography.bodySmall)
                        Button(enabled = !busy, onClick = {
                            login.launch(
                                Intent(context, LoginActivity::class.java)
                                    .putExtra(LoginActivity.EXTRA_CHATGPT, true)
                            )
                        }) { Text("Sign in") }
                    }
                    is Connect.WebPage -> {
                        Text(c.hint, style = MaterialTheme.typography.bodySmall)
                        Text(
                            "Press Done at the top once your billing page shows.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Button(enabled = !busy, onClick = {
                            login.launch(
                                Intent(context, LoginActivity::class.java)
                                    .putExtra(LoginActivity.EXTRA_SERVICE, service.id)
                            )
                        }) { Text("Sign in") }
                    }
                }
            }
            if (service.links.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    service.links.forEach { (name, url) -> TextButton(onClick = { openPage(url) }) { Text(name) } }
                }
            }
            if (connected) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(enabled = !busy, onClick = { check() }) { Text("Refresh figures") }
                    TextButton(enabled = !busy, onClick = {
                        service.disconnect(context)
                        problem = null
                        onChanged()
                        scope.launch { UsageWidget.updateAll(context) }
                    }) { Text("Disconnect") }
                }
            }
        }
    }
}
