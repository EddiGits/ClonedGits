package com.usage.claudewidget.alert

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.usage.claudewidget.ui.Glow
import com.usage.claudewidget.ui.PopupTheme
import com.usage.claudewidget.ui.glow

/** The pop-up of [EndAlerts], in the middle of the screen. */
class EndAlertActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val lines = intent.getStringArrayExtra(LINES).orEmpty().toList()
        val ids = intent.getStringArrayExtra(IDS).orEmpty()
        val ends = intent.getLongArrayExtra(ENDS) ?: LongArray(0)
        EndAlerts.markShown(this, ids.zip(ends.toList()).toMap())
        setContent {
            PopupTheme {
                Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
                    Surface(modifier = Modifier.fillMaxWidth(0.9f), shape = RoundedCornerShape(28.dp)) {
                        EndsSoon(lines, close = { finish() })
                    }
                }
            }
        }
    }

    companion object {
        private const val LINES = "lines"
        private const val IDS = "ids"
        private const val ENDS = "ends"

        fun intent(context: Context, due: List<Ending>, now: Long): Intent = Intent(context, EndAlertActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(LINES, due.map { EndAlerts.text(it, now) }.toTypedArray())
            .putExtra(IDS, due.map { it.id }.toTypedArray())
            .putExtra(ENDS, due.map { it.resetsAt }.toLongArray())
    }
}

@Composable
internal fun EndsSoon(lines: List<String>, close: () -> Unit) {
    Column(Modifier.glow(Glow.ALERT).padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Use it before it ends", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        lines.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
        Button(onClick = close, modifier = Modifier.fillMaxWidth()) { Text("Got it") }
    }
}
