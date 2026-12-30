package com.usage.claudewidget.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.usage.claudewidget.alert.EndAlerts
import com.usage.claudewidget.alert.Reminders
import com.usage.claudewidget.data.FetchResult
import com.usage.claudewidget.data.UsageRepository
import com.usage.claudewidget.services.Services
import com.usage.claudewidget.todo.Todos
import com.usage.claudewidget.update.UpdateNews
import com.usage.claudewidget.update.Updates
import com.usage.claudewidget.widget.LiveService
import com.usage.claudewidget.widget.UsageWidget
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** Fetches usage in the background and pushes the result into the widget. */
class RefreshWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // In case Android ended it, or refused to start it earlier.
        LiveService.sync(applicationContext)
        Reminders.check(applicationContext)
        // Claude and a new version of the app first; the others may take longer.
        val asked = inputData.getBoolean(ASKED, false) && runAttemptCount == 0
        val result = coroutineScope {
            val update = async { Updates.checkQuietly(applicationContext, asked) }
            UsageRepository(applicationContext).refresh().also {
                UsageWidget.updateAll(applicationContext)
                update.await()
                UsageWidget.updateAll(applicationContext)
                UpdateNews.check(applicationContext)
            }
        }
        // Trouble with these waits for the next round, so it can't slow Claude's schedule down.
        Services.refreshConnected(applicationContext)
        // Snapshot + authState are already persisted by the repository; just re-render.
        UsageWidget.updateAll(applicationContext)
        EndAlerts.check(applicationContext)
        // What Claude changed while the phone couldn't be told, and what couldn't be sent.
        Todos.sync(applicationContext)
        return when (result) {
            is FetchResult.Success, is FetchResult.NeedsLogin -> Result.success()
            is FetchResult.Soft -> Result.retry() // transient; let WorkManager back off
        }
    }

    companion object {
        /** Set when the user pressed refresh, rather than the schedule. */
        const val ASKED = "asked"
    }
}
