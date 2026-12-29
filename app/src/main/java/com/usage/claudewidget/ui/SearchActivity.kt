package com.usage.claudewidget.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import com.usage.claudewidget.data.Storage

/**
 * Behind the widget's search button: opens Nova Launcher's search. Nova documents no address for it,
 * but it hands out its actions as shortcuts, like any app that offers some. So the user picks the
 * search from Nova's own list once, and the button opens that from then on.
 */
class SearchActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && intent?.action != ACTION_CHOOSE && openChosen(this)) {
            finish()
            return
        }
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
                    Surface(modifier = Modifier.fillMaxWidth(0.9f), shape = RoundedCornerShape(24.dp)) {
                        ChooseSearch(close = { finish() })
                    }
                }
            }
        }
    }

    companion object {
        /** Shows Nova's list again, also when a search was chosen before. */
        const val ACTION_CHOOSE = "com.usage.claudewidget.CHOOSE_SEARCH"
        const val NOVA = "com.teslacoilsw.launcher"
    }
}

private fun openChosen(context: Context): Boolean {
    val chosen = Storage.get(context).searchShortcut ?: return false
    return try {
        context.startActivity(Intent.parseUri(chosen, Intent.URI_INTENT_SCHEME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: Exception) {
        false // Nova is gone or changed; choose again
    }
}

@Composable
private fun ChooseSearch(close: () -> Unit) {
    val context = LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }
    val lists: List<ResolveInfo> = remember {
        context.packageManager.queryIntentActivities(Intent(Intent.ACTION_CREATE_SHORTCUT).setPackage(SearchActivity.NOVA), 0)
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        @Suppress("DEPRECATION")
        val shortcut = result.data?.let { IntentCompat.getParcelableExtra(it, Intent.EXTRA_SHORTCUT_INTENT, Intent::class.java) }
        if (shortcut == null) {
            message = "Nova gave nothing back that this button can open."
        } else {
            Storage.get(context).searchShortcut = shortcut.toUri(Intent.URI_INTENT_SCHEME)
            if (openChosen(context)) close() else message = "Android didn't let this button open that. Try another one."
        }
    }

    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Search button", style = MaterialTheme.typography.titleLarge)
        if (lists.isEmpty()) {
            Text("Nova Launcher isn't on this phone, or it offers no shortcuts.")
        } else {
            Text("Pick Nova's search once: open Nova's list below and choose App search. The button opens it from then on.")
            lists.forEach { list ->
                val name = list.loadLabel(context.packageManager).toString()
                Button(onClick = {
                    val open = Intent(Intent.ACTION_CREATE_SHORTCUT)
                        .setClassName(list.activityInfo.packageName, list.activityInfo.name)
                    message = runCatching { pick.launch(open) }.exceptionOrNull()?.let { "Nova's list didn't open." }
                }, modifier = Modifier.fillMaxWidth()) { Text(if (lists.size == 1) "Open Nova's list" else name) }
            }
        }
        message?.let { Text(it) }
        TextButton(onClick = close) { Text("Close") }
    }
}
