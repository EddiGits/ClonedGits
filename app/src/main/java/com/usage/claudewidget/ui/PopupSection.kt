package com.usage.claudewidget.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PersistableBundle
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.usage.claudewidget.alert.Popups
import com.usage.claudewidget.data.Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How the pop-ups from Claude stand, in a few words, and whether Android still wants something allowed. */
internal fun popupSummary(context: Context): Pair<String, Boolean> = when {
    !Popups.isOn(context) -> "Not connected" to false
    !Settings.canDrawOverlays(context) -> "Android wants your okay" to true
    else -> "Connected" to false
}

private const val MAX_KEY_FILE = 20_000

/** Connects this phone with the user's own sender. No key is ever shown on the screen. */
@Composable
fun PopupSection(visits: Int) {
    val context = LocalContext.current
    val storage = remember { Storage.get(context) }
    val scope = LocalWork.current
    var on by remember(visits) { mutableStateOf(Popups.isOn(context)) }
    var address by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun work(doing: String, step: suspend () -> String?) {
        busy = true
        message = doing
        scope.launch {
            message = try {
                step()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                "Couldn't reach the sender: ${e.message ?: e.javaClass.simpleName}"
            }
            busy = false
            on = Popups.isOn(context)
        }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        work("Connecting…") {
            val text = withContext(Dispatchers.IO) { read(context, uri) } ?: return@work "Couldn't read that file."
            Popups.connect(context, address, text) ?: run {
                val gone = withContext(Dispatchers.IO) { runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }.getOrDefault(false) }
                "Connected." + if (gone) " The key file is deleted from this phone." else " Delete the key file from your downloads now."
            }
        }
    }

    if (on) {
        PopUpQuestion(visits)
        Quiet("Connected to ${storage.popupSender?.removePrefix("https://")}. Copy the code and paste it on Claude's sign-in page for this connector. Anyone with the code can send you pop-ups.")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(enabled = !busy, onClick = {
                copyHidden(context, storage.popupKey.orEmpty())
                message = "Copied, without showing it."
            }) { Text("Copy sign-in code") }
            OutlinedButton(enabled = !busy, onClick = { work("Sending…") { Popups.tryIt(context) ?: "Sent. It should pop up in a moment." } }) { Text("Try it") }
        }
        TextButton(enabled = !busy, onClick = { work("Disconnecting…") { Popups.disconnect(context); "Disconnected." } }) { Text("Disconnect") }
    } else {
        Quiet("Any of your Claude sessions can show a pop-up here, through your own sender. Type its address, then pick the key file from Google. The file is deleted from this phone once it's sent.")
        OutlinedTextField(
            value = address, onValueChange = { address = it }, label = { Text("Address of your sender") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false), modifier = Modifier.fillMaxWidth(),
        )
        Button(enabled = !busy && Popups.homeOf(address) != null, onClick = {
            runCatching { pick.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")) }
        }) { Text("Pick key file and connect") }
    }
    message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
}

private fun read(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.openInputStream(uri)?.use { input ->
        val all = CharArray(MAX_KEY_FILE + 1)
        val reader = input.reader()
        var n = 0
        while (n < all.size) {
            val more = reader.read(all, n, all.size - n)
            if (more < 0) break
            n += more
        }
        if (n > MAX_KEY_FILE) null else String(all, 0, n)
    }
}.getOrNull()

/** Android and most keyboards then show dots instead of the text. */
private fun copyHidden(context: Context, text: String) {
    val clip = ClipData.newPlainText("Eddi Station", text)
    // The name that Android 13 gave it; an older one doesn't know it and shows no preview either.
    clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
}
