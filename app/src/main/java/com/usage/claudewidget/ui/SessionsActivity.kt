package com.usage.claudewidget.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.usage.claudewidget.R
import com.usage.claudewidget.data.ChannelLinks
import com.usage.claudewidget.data.ClaudeListFinder
import com.usage.claudewidget.data.SessionBook
import com.usage.claudewidget.data.Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The pop-up behind the widget's menu button: the user's Claude Code sessions in their groups,
 * over the home screen. A window of its own, so the app itself doesn't open behind it. A link or a
 * list can also be shared to it; nothing is added before the user says so there.
 */
class SessionsActivity : ComponentActivity() {
    private var shared by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) shared = sharedText(intent)
        setContent {
            PopupTheme {
                // A tap beside the list closes it, as with any pop-up.
                Box(
                    modifier = Modifier.fillMaxSize().quietTap { finish() }.safeDrawingPadding(),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.9f)
                            .quietTap {}, // so a tap between the rows doesn't reach the one around it
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.background,
                    ) { Sessions(shared, onSharedDone = { shared = null }, close = { finish() }) }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        sharedText(intent)?.let { shared = it }
    }

    private fun sharedText(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_SEND) return null
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.take(MAX_TEXT) ?: return null
        val title = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty().lineSequence().firstOrNull().orEmpty()
        // A page shared from a browser has its name apart from its link.
        return if (text.startsWith("https://") && '\n' !in text && title.isNotBlank()) "$title | $text" else text
    }
}

private const val MAX_TEXT = 1_000_000

@Composable
internal fun Modifier.quietTap(onTap: () -> Unit): Modifier =
    clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onTap)

private const val LOOK_AGAIN_MS = 60 * 60 * 1000L

@Composable
private fun Sessions(shared: String?, onSharedDone: () -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val storage = remember { Storage.get(context) }
    val scope = rememberCoroutineScope()

    var book by remember { mutableStateOf(storage.sessions) }
    var before by remember { mutableStateOf<SessionBook?>(null) }
    var looking by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val channels = remember { ChannelLinks.offer(storage.channels, storage.knownChannels, storage.foundChannels) }

    fun change(new: SessionBook, undoable: String?) {
        before = if (undoable != null) book else null
        message = undoable
        book = new
        storage.sessions = new
    }

    suspend fun look() {
        val activity = context as? Activity ?: return
        if (looking) return
        looking = true
        before = null
        message = "Looking for your sessions on claude.ai…"
        try {
            message = when (val r = ClaudeListFinder.SESSIONS.find(activity)) {
                is ClaudeListFinder.Result.Found -> {
                    storage.sessionsLookedAt = System.currentTimeMillis()
                    storage.groupsLookedUp = true
                    val all = book.withFound(r.links)
                    val new = all.withClaudeGroups(r.groups.groups)
                    val sorted = new.sorted.size - all.sorted.size
                    val added = new.all.size - book.all.size
                    val linked = book.waitingCount - new.waitingCount
                    change(new, null)
                    listOfNotNull(
                        "$added new".takeIf { added > 0 }, "$linked got their link".takeIf { linked > 0 },
                        "$sorted sorted into your groups from Claude".takeIf { sorted > 0 },
                    ).joinToString(", ").ifEmpty { "No new sessions" } +
                        // What it takes to find out where Claude keeps them, in a form that a picture can show.
                        if (r.groups.groups.isEmpty() && !new.hasGroups) ". Your groups weren't found in Claude. (${r.groups.detail})" else ""
                }
                ClaudeListFinder.Result.NeedsLogin -> "Sign in to Claude in the ${context.getString(R.string.app_name)} app first."
                is ClaudeListFinder.Result.Nothing -> "Found no sessions on claude.ai. You can paste them instead. (${r.detail})"
            }
        } finally {
            looking = false
        }
    }

    LaunchedEffect(Unit) {
        if (storage.isLoggedIn && (!storage.groupsLookedUp || System.currentTimeMillis() - storage.sessionsLookedAt > LOOK_AGAIN_MS)) look()
    }

    var loaded by remember { mutableStateOf<String?>(null) }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        scope.launch {
            loaded = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.reader().readText().take(MAX_TEXT) } }.getOrNull()
            }
            if (loaded == null) message = "Couldn't read that file."
        }
    }

    SessionsScreen(
        book, channels, message, looking,
        offered = loaded ?: shared,
        onOfferedDone = { loaded = null; onSharedDone() },
        onChange = ::change,
        onUndo = before?.let { old -> { change(old, null) } },
        onMessageGone = { message = null; before = null },
        onFind = { scope.launch { look() } },
        onLoadFile = {
            runCatching {
                file.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"))
            }
        },
        onCopy = { text ->
            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Claude Code", text))
        },
        onShare = { text ->
            runCatching {
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
            }
        },
        copied = {
            context.getSystemService(ClipboardManager::class.java)?.primaryClip
                ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.take(MAX_TEXT)
        },
        onOpen = { url -> openInClaude(context, url); close() },
        close = close,
    )
}

/** In the Claude app where it takes the address, or else in the browser. */
internal fun openInClaude(context: Context, url: String) {
    val view = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val tries = listOf(Intent(view).setPackage("com.anthropic.claude"), view)
    if (tries.none { runCatching { context.startActivity(it) }.isSuccess }) {
        Toast.makeText(context, "No app here can open this session.", Toast.LENGTH_LONG).show()
    }
}
