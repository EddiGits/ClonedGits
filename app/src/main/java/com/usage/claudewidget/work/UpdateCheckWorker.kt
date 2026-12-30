package com.usage.claudewidget.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.usage.claudewidget.update.UpdateNews
import com.usage.claudewidget.update.Updates
import com.usage.claudewidget.widget.UsageWidget
import kotlinx.coroutines.CancellationException

/** Looks only for a new version of the app, after a message said that there is one. */
class UpdateCheckWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = try {
        Updates.check(applicationContext)
        UsageWidget.updateAll(applicationContext)
        UpdateNews.check(applicationContext)
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // After a few tries the next refresh looks anyway.
        if (runAttemptCount < 3) Result.retry() else Result.success()
    }
}
