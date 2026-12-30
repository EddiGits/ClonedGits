package com.usage.claudewidget.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.update.AppRelease
import com.usage.claudewidget.update.MyApp
import com.usage.claudewidget.update.MyApps
import com.usage.claudewidget.update.Push
import com.usage.claudewidget.update.Updates
import com.usage.claudewidget.widget.UsageWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The user's own apps, each with its update, and the key for the private ones. */
@Composable
fun AppsSection(version: Int, onChanged: () -> Unit) {
    val context = LocalContext.current
    val storage = remember { Storage.get(context) }
    val scope = LocalWork.current
    var hidden by remember { mutableStateOf(storage.hiddenApps) }
    var editing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    // Asks Android about every app on the phone, so not while drawing.
    val apps by produceState(emptyList<MyApp>(), version) {
        value = withContext(Dispatchers.IO) { MyApps.onThisPhone(context) }
    }

    fun check() {
        busy = true
        message = null
        scope.launch {
            message = try {
                Updates.check(context)
                UsageWidget.updateAll(context)
                val waiting = Updates.offers(context).size
                if (waiting == 0) "Nothing newer." else null
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                "Couldn't check: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                busy = false
            }
            onChanged()
        }
    }

    AppRows(
        apps.filter { editing || it.packageName !in hidden }, hidden, editing,
        onUpdate = {
            context.startActivity(
                Intent(context, UpdateActivity::class.java).putExtra(UpdateActivity.EXTRA_PACKAGE, it.packageName)
            )
        },
        onHide = { id ->
            hidden = if (id in hidden) hidden - id else hidden + id
            storage.hiddenApps = hidden
        },
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = !busy, onClick = { check() }) { Text(if (busy) "Checking…" else "Check for updates") }
        TextButton(onClick = { editing = !editing }) { Text(if (editing) "Done" else "Edit list") }
    }
    message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
    Quiet(
        (if (Push.isOn(context)) "Told at once when a new version is out." else "Looks for new versions at every refresh.") +
            " Each comes up once as a pop-up. The list holds the apps you installed from a file."
    )

    PartTitle("Private apps")
    KeyPart(version, onSaved = { onChanged(); check() })
}

/** Where the key for the private install files is typed, once. It's never shown again. */
@Composable
private fun KeyPart(version: Int, onSaved: () -> Unit) {
    val context = LocalContext.current
    val storage = remember { Storage.get(context) }
    var saved by remember(version) { mutableStateOf(!storage.appsKey.isNullOrBlank()) }
    val problem = remember(version) { storage.appsKeyProblem }
    var key by remember { mutableStateOf("") }

    if (saved) {
        Quiet(problem ?: "Your key is saved on this phone, encrypted.")
        TextButton(onClick = {
            storage.appsKey = null
            saved = false
            onSaved()
        }) { Text("Remove the key") }
    }
    if (!saved || problem != null) {
        Quiet(
            "Their install files are in your private GitHub repository ${AppRelease.PRIVATE_REPO.substringAfter('/')}. " +
                "Make a fine-grained key there for that repository alone, with Contents: Read-only, and paste it here."
        )
        OutlinedTextField(
            value = key,
            onValueChange = { key = it },
            label = { Text("Read-only GitHub key") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = key.isNotBlank(), onClick = {
                storage.appsKey = key.filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' }
                key = ""
                saved = true
                onSaved()
            }) { Text("Save key") }
            TextButton(onClick = {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/settings/personal-access-tokens/new")))
                }
            }) { Text("Open key page") }
        }
    }
}

@Composable
internal fun AppRows(
    apps: List<MyApp>,
    hidden: Set<String>,
    editing: Boolean,
    onUpdate: (MyApp) -> Unit,
    onHide: (String) -> Unit,
) {
    apps.forEach { app ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val icon = remember(app.packageName) { app.icon?.let(::picture)?.asImageBitmap() }
            if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.size(36.dp)) else Box(Modifier.size(36.dp))
            Column(Modifier.weight(1f)) {
                Text(app.name)
                Quiet(
                    when (val s = app.state) {
                        is MyApp.State.Update -> "${app.version} → ${s.offer.version}"
                        MyApp.State.UpToDate -> "${app.version}, up to date"
                        MyApp.State.NeedsKey -> "${app.version}. Add your key below to get its updates."
                        MyApp.State.NothingPublished -> "${app.version}. No install file published yet."
                    }
                )
            }
            when {
                editing -> OutlinedButton(onClick = { onHide(app.packageName) }) { Text(if (app.packageName in hidden) "Show" else "Hide") }
                app.state is MyApp.State.Update -> Button(onClick = { onUpdate(app) }) { Text("Update") }
            }
        }
    }
}

@Composable
internal fun Quiet(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

internal fun picture(icon: Drawable): Bitmap {
    val size = 108
    return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
        icon.setBounds(0, 0, size, size)
        icon.draw(Canvas(it))
    }
}

/** For the closed section: what waits, or how many apps it watches. */
internal fun appsSummary(context: Context): Pair<String, Boolean> {
    val waiting = Updates.offers(context)
    return if (waiting.isEmpty()) "Everything is up to date" to false
    else (waiting.singleOrNull()?.let { "Update ${it.name}" } ?: "${waiting.size} updates") to true
}
