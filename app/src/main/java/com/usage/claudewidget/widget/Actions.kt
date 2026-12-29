package com.usage.claudewidget.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import com.usage.claudewidget.R
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.work.RefreshScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Tap action when the widget is healthy: kick off an immediate refresh. */
class RefreshAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        RefreshScheduler.refreshNow(context)
    }
}

/** The arrow on a row: open that service's details and hide the others, or bring them all back. */
class ToggleRowAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val storage = Storage.get(context)
        val id = parameters[ID] ?: return
        val opened = if (parameters[OPENED] == true) null else id
        storage.opened = opened
        UsageWidget.change(context) { it.copy(opened = opened) }
    }

    companion object {
        val ID = ActionParameters.Key<String>("row_id")
        /** Whether the row is open as the user sees it. */
        val OPENED = ActionParameters.Key<Boolean>("row_opened")
    }
}

/** Tap on the ring volume: ring at 80% and show the volume bar, or ask for what Android wants first. */
class SetRingAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        try {
            RingVolume.setToTap(context)
            // Android 17 ignores a change by an app without a running service, and says nothing. Its own
            // sliders let the user do it by hand then.
            delay(300)
            if (!RingVolume.isAsTapped(context) && Build.VERSION.SDK_INT >= 29) {
                runCatching {
                    context.startActivity(Intent(Settings.Panel.ACTION_VOLUME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        } catch (_: SecurityException) {
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    context, "Allow ${context.getString(R.string.app_name)} here to end silent mode, then tap the line again.",
                    Toast.LENGTH_LONG,
                ).show()
            }
            try {
                context.startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
            }
        }
        val now = RingVolume.read(context)
        UsageWidget.change(context) { if (it.ring == null) it else it.copy(ring = now) }
    }
}

/** Tap on a usage bar: open the Claude app's Usage screen (browser fallback). */
class OpenClaudeUsageAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val view = Intent(Intent.ACTION_VIEW, Uri.parse("https://claude.ai/settings/usage"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(Intent(view).setPackage(CLAUDE_PACKAGE))
        } catch (_: Exception) {
            val fallback = context.packageManager.getLaunchIntentForPackage(CLAUDE_PACKAGE) ?: view
            try {
                context.startActivity(fallback)
            } catch (_: Exception) {
                // No Claude app and no browser; nothing sensible to do.
            }
        }
    }

    companion object {
        private const val CLAUDE_PACKAGE = "com.anthropic.claude"
    }
}

/** Shortcut chip: launch the Claude app (claude.ai in the browser as fallback). */
class OpenClaudeAppAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val intent = context.packageManager.getLaunchIntentForPackage("com.anthropic.claude")
            ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://claude.ai"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }
}

/** Tap on another service's row: open its usage page in whatever handles the link. */
class OpenServiceAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val url = parameters[URL] ?: return
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
        }
    }

    companion object {
        val URL = ActionParameters.Key<String>("service_url")
    }
}

/** Shortcut chip: open a URL in the Claude app, falling back to the browser. */
class OpenLinkAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val url = parameters[URL] ?: return
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            // Explicit package routes into the Claude app even when it isn't
            // the verified default handler for claude.ai links.
            context.startActivity(Intent(view).setPackage("com.anthropic.claude"))
        } catch (_: Exception) {
            try {
                context.startActivity(view)
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        val URL = ActionParameters.Key<String>("url")
    }
}
