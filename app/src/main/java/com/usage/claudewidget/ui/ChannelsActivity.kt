package com.usage.claudewidget.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.usage.claudewidget.R
import com.usage.claudewidget.data.ChannelImages
import com.usage.claudewidget.data.ChannelLink
import com.usage.claudewidget.data.ChannelLinks
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.widget.UsageWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The pop-up behind the widget's channels button: the user's Claude Duet channels, in the order set
 * in the app. It reads only what is on the phone, so it is there at once. With [ACTION_PICK] it asks
 * which of them the widget's pencil opens.
 */
class ChannelsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val storage = Storage.get(this)
        val channels = storage.channels
        val icons = storage.channelIcons
        val picks = intent?.action == ACTION_PICK
        setContent {
            BlackTheme {
                // A tap beside the list closes it, as with any pop-up.
                Box(
                    Modifier.fillMaxSize().quietTap { finish() }.safeDrawingPadding().padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(0.94f).quietTap {}, shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        if (picks) ChannelList(
                            channels, icons, onOpen = ::pick, onEdit = ::edit, close = { finish() },
                            title = "Edit button", line = "In which chat do you change this widget? The pencil opens it from now on.",
                        ) else ChannelList(channels, icons, onOpen = ::open, onEdit = ::edit, close = { finish() })
                    }
                }
            }
        }
    }

    private fun pick(channel: ChannelLink) {
        Storage.get(this).editChat = channel.url
        CoroutineScope(Dispatchers.Main).launch {
            // The widget first, as this ends with the pop-up.
            withTimeoutOrNull(2_000) { UsageWidget.change(applicationContext) { it.copy(editChat = channel.url) } }
            if (intent?.getBooleanExtra(ONLY_PICK, false) == true) finish() else open(channel)
        }
    }

    /** In the app that handles the address, or else the browser. */
    private fun open(channel: ChannelLink) {
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(channel.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { startActivity(view) }.isFailure) Toast.makeText(this, "No app here can open this channel.", Toast.LENGTH_LONG).show()
        finish()
    }

    private fun edit() {
        startActivity(
            Intent(this, MainActivity::class.java).setAction(MainActivity.ACTION_CHANNELS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        finish()
    }

    companion object {
        /** Asks which channel the pencil opens, and opens it, unless [ONLY_PICK] is set. */
        const val ACTION_PICK = "com.usage.claudewidget.PICK_EDIT_CHAT"
        const val ONLY_PICK = "only_pick"
    }
}

@Composable
internal fun ChannelList(
    channels: List<ChannelLink>,
    icons: Map<String, String>,
    onOpen: (ChannelLink) -> Unit,
    onEdit: () -> Unit,
    close: () -> Unit,
    title: String = "Channels",
    line: String? = null,
) {
    Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) {
        Row(Modifier.fillMaxWidth().height(60.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = 6.dp))
            IconTap(R.drawable.ic_edit, "Choose, name and sort channels", MaterialTheme.colorScheme.onSurface, onClick = onEdit)
            IconTap(R.drawable.ic_close, "Close", onClick = close)
        }
        if (line != null) Text(
            line, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp,
            modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 12.dp),
        )
        if (channels.isEmpty()) {
            Quiet("No channels chosen yet.")
            Button(onClick = onEdit, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) { Text("Choose channels") }
        } else LazyColumn(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(20.dp))) {
            items(channels, key = { it.url }) { channel ->
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(channel) }.padding(horizontal = 14.dp).height(54.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChannelIcon(channel, icons[channel.url])
                    Text(
                        channel.name, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 14.dp),
                    )
                }
            }
        }
    }
}

/** The channel's picture or emoji, or else the first letter of its name. */
@Composable
private fun ChannelIcon(channel: ChannelLink, icon: String?) {
    val context = LocalContext.current
    val image = remember(icon) { ChannelImages.load(context, icon) }
    if (image != null) Image(image.asImageBitmap(), contentDescription = null, modifier = Modifier.size(34.dp))
    else Box(
        Modifier.size(34.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        val text = icon?.takeUnless(ChannelImages::isImage) ?: ChannelLinks.letters(channel.name).firstOrNull().orEmpty().uppercase()
        Text(text, fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurface)
    }
}
