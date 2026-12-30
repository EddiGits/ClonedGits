package com.usage.claudewidget.lock

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.usage.claudewidget.R
import com.usage.claudewidget.ui.Glow
import com.usage.claudewidget.ui.PopupTheme
import com.usage.claudewidget.ui.glow
import androidx.compose.ui.unit.sp

/** Says once what to switch on for the widget's lock. */
class LockActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PopupTheme {
                Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(0.9f), shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        LockQuestion(
                            onAllow = { open(PhoneLock.settings()) },
                            onAppInfo = { open(PhoneLock.appInfo(this@LockActivity)) },
                            close = { finish() },
                        )
                    }
                }
            }
        }
    }

    private fun open(intent: Intent) {
        runCatching { startActivity(intent) }
    }

    /** Also when the user comes back from Android's settings. */
    override fun onResume() {
        super.onResume()
        if (!PhoneLock.isAllowed(this)) return
        Toast.makeText(this, "Ready. The lock on the widget now locks the phone.", Toast.LENGTH_LONG).show()
        finish()
    }
}

@Composable
internal fun LockQuestion(onAllow: () -> Unit, onAppInfo: () -> Unit, close: () -> Unit) {
    val app = stringResource(R.string.app_name)
    Column(
        Modifier.glow(Glow.SETTINGS).verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Lock the phone from the widget", fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold)
        if (PhoneLock.isPossible) {
            Text("Switch on $app in Android's accessibility list. On some phones it's under Installed or Downloaded apps.")
            Text("Your fingerprint opens the phone again. This can only lock; it can't read your screen.")
            Button(onClick = onAllow, modifier = Modifier.fillMaxWidth()) { Text("Open the list") }
            Text(
                "Does Android say \"Restricted setting\"? Come back here, open App info, tap the three dots at the top, " +
                    "then Allow restricted settings. After that, open the list again.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedButton(onClick = onAppInfo, modifier = Modifier.fillMaxWidth()) { Text("App info") }
        } else {
            Text("This needs Android 9 or newer.")
        }
        TextButton(onClick = close, modifier = Modifier.fillMaxWidth()) { Text("Not now") }
    }
}
