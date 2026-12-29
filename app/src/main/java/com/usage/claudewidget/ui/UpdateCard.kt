package com.usage.claudewidget.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.usage.claudewidget.update.Push
import com.usage.claudewidget.update.Updates
import com.usage.claudewidget.update.updateText
import com.usage.claudewidget.widget.UsageWidget
import kotlinx.coroutines.launch

/** This app's own version, and the button that updates it. */
@Composable
fun UpdateCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var waiting by remember { mutableStateOf(Updates.offers(context)) }
    var message by remember { mutableStateOf<String?>(null) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Version ${Updates.installed(context)}", style = MaterialTheme.typography.titleMedium)
            Text(
                if (Push.isOn(context)) "Told at once when a new version is out."
                else "Looks for a new version at every refresh.",
                style = MaterialTheme.typography.bodySmall,
            )
            message?.let { Text(it) }
            if (waiting.isNotEmpty()) {
                Button(
                    onClick = { context.startActivity(Intent(context, UpdateActivity::class.java)) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(updateText(waiting.map { it.name }, width = 280f)) }
            } else {
                OutlinedButton(onClick = {
                    message = "Checking…"
                    scope.launch {
                        message = try {
                            Updates.check(context)
                            waiting = Updates.offers(context)
                            UsageWidget.updateAll(context)
                            if (waiting.isEmpty()) "You have the newest versions." else null
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            "Couldn't check: ${e.message ?: e.javaClass.simpleName}"
                        }
                    }
                }) { Text("Check for app updates") }
            }
        }
    }
}
