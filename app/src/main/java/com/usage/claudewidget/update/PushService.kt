package com.usage.claudewidget.update

import android.content.Context
import com.eddigits.updatepush.UpdatePush
import com.eddigits.updatepush.UpdatePushService
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.work.RefreshScheduler

/** A message says that a new version is out: look for it and show the widget's Update button. */
class PushService : UpdatePushService() {
    override fun onUpdateAnnounced() = RefreshScheduler.lookForUpdate(this)

    override fun onAddressChanged() = Push.listen(this)
}

object Push {
    fun listen(context: Context) {
        val app = context.applicationContext
        UpdatePush.listen(app) { Storage.get(app).pushOn = true }
    }

    /** Whether this phone is told at once. Without it, it still looks at every refresh. */
    fun isOn(context: Context): Boolean = UpdatePush.isSetUp(context) && Storage.get(context).pushOn
}
