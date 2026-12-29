package com.usage.claudewidget.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.usage.claudewidget.update.Installer
import com.usage.claudewidget.update.Release
import com.usage.claudewidget.update.Updates

/** Small pop-up behind the update buttons: downloads the new version and installs it at once. */
class UpdateActivity : ComponentActivity() {
    /** Goes up each time the user comes back, as from Android's setting for installs. */
    private var visits by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
                    Surface(modifier = Modifier.fillMaxWidth(0.9f), shape = RoundedCornerShape(24.dp)) {
                        UpdateSteps(visits, close = { finish() })
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        visits++
    }
}

@Composable
private fun UpdateSteps(visits: Int, close: () -> Unit) {
    val context = LocalContext.current
    val release: Release? = remember { Updates.waiting(context) }
    var tries by remember { mutableIntStateOf(0) }
    var progress by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("Downloading…") }
    var failed by remember { mutableStateOf(false) }
    // Android asks for this once: the app may install updates of itself.
    val allowed = remember(visits) { context.packageManager.canRequestPackageInstalls() }

    LaunchedEffect(allowed, tries) {
        if (release == null || !allowed) return@LaunchedEffect
        failed = false
        progress = 0
        message = "Downloading…"
        message = try {
            val file = Installer.download(context, release) { progress = it }
            message = "Installing… The app closes itself when it's done."
            Installer.install(context, file) { question ->
                message = "Confirm the update in Android's question."
                (context as? Activity)?.startActivity(question)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            e.message ?: e.javaClass.simpleName
        }
        failed = true
    }

    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            if (release == null) "AI Usage is up to date" else "Update to AI Usage ${release.version}",
            style = MaterialTheme.typography.titleLarge,
        )
        when {
            release == null -> Unit
            !allowed -> {
                Text("Android needs your okay once: allow AI Usage to install apps, then come back here.")
                Button(onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                        )
                    }
                }) { Text("Open the setting") }
            }
            else -> {
                if (!failed) LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                Text(message)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (failed) Button(onClick = { tries++ }) { Text("Try again") }
            TextButton(onClick = close) { Text("Close") }
        }
    }
}
