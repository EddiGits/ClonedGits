package com.usage.claudewidget.update

import android.content.Context
import com.eddigits.updatepush.UpdatePush
import com.eddigits.updatepush.UpdatePushService
import com.usage.claudewidget.alert.Popups
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.todo.Todos
import com.usage.claudewidget.work.RefreshScheduler
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/** A message says that a new version is out: look for it and show the widget's Update button. */
class PushService : UpdatePushService() {
    override fun onUpdateAnnounced() = RefreshScheduler.lookForUpdate(this)

    override fun onAddressChanged() = Push.listen(this)

    /** One that carries a pop-up, or says that Claude changed the to-do list, announces no update. */
    override fun onOther(data: Map<String, String>): Boolean {
        if (Todos.isAbout(data)) {
            // Android gives a message some twenty seconds.
            runBlocking { withTimeoutOrNull(15_000) { Todos.sync(this@PushService) } }
            return true
        }
        Popups.received(this, data[Popups.FIELD] ?: return false)
        return true
    }
}

object Push {
    fun listen(context: Context) {
        val app = context.applicationContext
        UpdatePush.listen(app) { Storage.get(app).pushOn = true }
        Popups.listen(app)
    }

    /** Whether this phone is told at once. Without it, it still looks at every refresh. */
    fun isOn(context: Context): Boolean = UpdatePush.isSetUp(context) && Storage.get(context).pushOn
}
