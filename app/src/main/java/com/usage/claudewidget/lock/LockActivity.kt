package com.usage.claudewidget.lock

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.usage.claudewidget.ui.BlackTheme

/** Asks once for what the widget's lock needs. */
class LockActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                if (PhoneLock.isAllowed(this)) {
                    Toast.makeText(this, "Ready. The lock on the widget now locks the phone.", Toast.LENGTH_LONG).show()
                    finish()
                }
            }
            BlackTheme {
                Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(0.9f), shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) { LockQuestion(onAllow = { runCatching { ask.launch(PhoneLock.askIntent(this@LockActivity)) } }, close = { finish() }) }
                }
            }
        }
    }
}

@Composable
internal fun LockQuestion(onAllow: () -> Unit, close: () -> Unit) {
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Lock the phone from the widget", style = MaterialTheme.typography.titleLarge)
        Text("Android wants your okay once, on its next screen. It calls this a device admin app; this one can only lock.")
        Text("After a lock from here, Android asks for your PIN, pattern or password. Your fingerprint works again after that.")
        Text("To uninstall this app later, switch its lock off first, in its settings.")
        Button(onClick = onAllow, modifier = Modifier.fillMaxWidth()) { Text("Go on") }
        TextButton(onClick = close, modifier = Modifier.fillMaxWidth()) { Text("Not now") }
    }
}
