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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.usage.claudewidget.R
import com.usage.claudewidget.update.Installer
import com.usage.claudewidget.update.Offer
import com.usage.claudewidget.update.Updates
import com.usage.claudewidget.widget.UsageWidget

/**
 * Pop-up in the middle of the screen, behind the update buttons: every app that has a new version,
 * each with a button that downloads and installs it. With only one it starts at once.
 */
class UpdateActivity : ComponentActivity() {
    /** Goes up each time the user comes back, as from Android's setting for installs. */
    private var visits by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
                    Surface(modifier = Modifier.fillMaxWidth(0.9f), shape = RoundedCornerShape(24.dp)) {
                        UpdateSteps(visits, intent.getStringExtra(EXTRA_PACKAGE), close = { finish() })
                    }
                }
            }
        }
    }

    companion object {
        /** The app to update at once. */
        const val EXTRA_PACKAGE = "package"
    }

    override fun onResume() {
        super.onResume()
        visits++
    }
}

/** What became of an app in this pop-up. */
internal sealed interface Step {
    /** [percent] is null once the download is done. */
    data class Busy(val message: String, val percent: Int?) : Step
    data class Failed(val reason: String) : Step
    data object Done : Step
}

@Composable
private fun UpdateSteps(visits: Int, chosen: String?, close: () -> Unit) {
    val context = LocalContext.current
    var offers by remember { mutableStateOf(Updates.offers(context)) }
    val steps = remember { mutableStateMapOf<String, Step>() }
    // With a single app, or one picked in the settings, the tap was the choice already.
    var current by remember { mutableStateOf(offers.firstOrNull { it.packageName == chosen } ?: offers.singleOrNull()) }
    // Android asks for this once: the app may install updates.
    val allowed = remember(visits) { context.packageManager.canRequestPackageInstalls() }

    LaunchedEffect(visits) {
        // Something new may have come while the pop-up stayed open.
        if (current == null) offers = (offers.filter { it.packageName in steps } + Updates.offers(context)).distinctBy { it.packageName }
    }

    LaunchedEffect(allowed, current) {
        val offer = current ?: return@LaunchedEffect
        if (!allowed) return@LaunchedEffect
        fun say(step: Step) { steps[offer.packageName] = step }
        say(Step.Busy("Downloading…", 0))
        val problem = try {
            val file = Installer.download(context, offer) { say(Step.Busy("Downloading…", it)) }
            val own = offer.packageName == context.packageName
            say(Step.Busy(if (own) "Installing… The app closes itself when it's done." else "Installing…", null))
            Installer.install(context, file, offer.packageName) { question ->
                say(Step.Busy("Confirm the update in Android's question.", null))
                (context as? Activity)?.startActivity(question)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            e.message ?: e.javaClass.simpleName
        }
        say(if (problem == null) Step.Done else Step.Failed(problem))
        if (problem == null) UsageWidget.updateAll(context)
        current = null
    }

    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (offers.isEmpty()) "Everything is up to date" else "Updates", style = MaterialTheme.typography.titleLarge)
        if (current != null && !allowed) {
            Text("Android needs your okay once: allow ${context.getString(R.string.app_name)} to install apps, then come back here.")
            Button(onClick = {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    )
                }
            }) { Text("Open the setting") }
        }
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { UpdateRows(offers, steps, free = current == null, onUpdate = { current = it }) }
        TextButton(onClick = close) { Text("Close") }
    }
}

/** One app to a row, with its own button. One is installed at a time, so the others wait unless [free]. */
@Composable
internal fun UpdateRows(offers: List<Offer>, steps: Map<String, Step>, free: Boolean, onUpdate: (Offer) -> Unit) {
    offers.forEach { offer ->
        val step = steps[offer.packageName]
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (step is Step.Done) {
                Text("${offer.name} is updated ✓", style = MaterialTheme.typography.titleMedium)
            } else {
                Button(onClick = { onUpdate(offer) }, enabled = free, modifier = Modifier.fillMaxWidth()) {
                    Text((if (step is Step.Failed) "Try again: " else "Update ") + offer.name)
                }
                Text(
                    "Version ${offer.version}; you have ${offer.installed}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (step is Step.Busy) {
                if (step.percent != null) LinearProgressIndicator(progress = { step.percent / 100f }, modifier = Modifier.fillMaxWidth())
                Text(step.message)
            }
            if (step is Step.Failed) Text(step.reason)
        }
    }
}
