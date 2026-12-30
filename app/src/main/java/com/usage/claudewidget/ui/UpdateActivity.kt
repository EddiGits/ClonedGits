package com.usage.claudewidget.ui

import android.app.Activity
import android.content.Context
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.usage.claudewidget.R
import com.usage.claudewidget.alert.ComingIn
import com.usage.claudewidget.alert.MessageTheme
import com.usage.claudewidget.update.Installer
import com.usage.claudewidget.update.Offer
import com.usage.claudewidget.update.UpdateNews
import com.usage.claudewidget.update.Updates
import com.usage.claudewidget.widget.UsageWidget
import androidx.compose.ui.unit.sp

/**
 * Pop-up in the middle of the screen, behind the update buttons: every app that has a new version,
 * each with a button that downloads and installs it. With only one it starts at once. When a new
 * version was just found it comes up by itself ([news]), and then waits for the Install button.
 */
class UpdateActivity : ComponentActivity() {
    /** Goes up each time the user comes back, as from Android's setting for installs. */
    private var visits by mutableIntStateOf(0)
    /** The apps whose new version came up by itself; null when the user opened this. */
    private var news by mutableStateOf<List<String>?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Another one was found while this is open; opened by hand it shows them all anyway.
        val more = intent.getStringArrayListExtra(EXTRA_NEWS) ?: return
        news = news?.let { (it + more).distinct() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        news = intent.getStringArrayListExtra(EXTRA_NEWS)
        setContent {
            val ids = news
            if (ids != null) MessageTheme(dark = isSystemInDarkTheme()) { ComingIn { UpdateSteps(visits, null, ids, close = { finish() }) } }
            else PopupTheme {
                Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
                    Surface(modifier = Modifier.fillMaxWidth(0.9f), shape = RoundedCornerShape(28.dp)) {
                        UpdateSteps(visits, intent.getStringExtra(EXTRA_PACKAGE), null, close = { finish() })
                    }
                }
            }
        }
    }

    companion object {
        /** The app to update at once. */
        const val EXTRA_PACKAGE = "package"
        private const val EXTRA_NEWS = "news"

        /** Shows these apps' new versions without starting on one. */
        fun news(context: Context, packageNames: List<String>): Intent = Intent(context, UpdateActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putStringArrayListExtra(EXTRA_NEWS, ArrayList(packageNames))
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
private fun UpdateSteps(visits: Int, chosen: String?, news: List<String>?, close: () -> Unit) {
    val context = LocalContext.current
    fun waiting() = Updates.offers(context).filter { news == null || it.packageName in news }
    var offers by remember { mutableStateOf(waiting()) }
    val steps = remember { mutableStateMapOf<String, Step>() }
    // With a single app, or one picked in the settings, the tap was the choice already.
    var current by remember { mutableStateOf((offers.firstOrNull { it.packageName == chosen } ?: offers.singleOrNull()).takeIf { news == null }) }
    // Android asks for this once: the app may install updates.
    val allowed = remember(visits) { context.packageManager.canRequestPackageInstalls() }

    LaunchedEffect(visits, news) {
        // Something new may have come while the pop-up stayed open.
        if (current == null) offers = (offers.filter { it.packageName in steps } + waiting()).distinctBy { it.packageName }
        // Installed in another way meanwhile.
        if (news != null && offers.isEmpty()) close()
    }
    // Seen here, so it needn't come up by itself any more.
    LaunchedEffect(offers) { UpdateNews.markShown(context, offers) }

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

    fun allow() {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
        }
    }

    if (news != null) {
        val icons = remember { mutableMapOf<String, ImageBitmap?>() }
        NewVersions(
            offers, steps, free = current == null, needsOkay = current != null && !allowed,
            icon = { id ->
                icons.getOrPut(id) { runCatching { picture(context.packageManager.getApplicationIcon(id)).asImageBitmap() }.getOrNull() }
            },
            onInstall = { current = it }, onAllow = ::allow, close = close,
        )
        return
    }

    Column(Modifier.glow(Glow.UPDATES).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (offers.isEmpty()) "Everything is up to date" else "Updates", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        if (current != null && !allowed) {
            Text("Android needs your okay once: allow ${context.getString(R.string.app_name)} to install apps, then come back here.")
            Button(onClick = ::allow) { Text("Open the setting") }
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
