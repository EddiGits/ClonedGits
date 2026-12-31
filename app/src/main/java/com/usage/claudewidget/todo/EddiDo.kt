package com.usage.claudewidget.todo

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import com.usage.claudewidget.alert.Reminder
import com.usage.claudewidget.alert.ReminderMark
import com.usage.claudewidget.data.Storage

/**
 * The user's to-do app on the same phone, which has the same list through the same sender. Only one of
 * the two may bring up an item, so this app asks it each time before it brings up any.
 */
object EddiDo {
    const val PACKAGE = "com.edwin.eddido"
    private val LINK = Uri.parse("content://$PACKAGE.link")

    /** Whether it brings up what is on the list. Not on the main thread, as it may have to start first. */
    fun rings(context: Context): Boolean = runCatching {
        if (context.packageManager.checkSignatures(PACKAGE, context.packageName) != PackageManager.SIGNATURE_MATCH) return false
        context.contentResolver.call(LINK, "rings", null, null)?.getBoolean("rings") == true
    }.getOrDefault(false)
}

/** Which of the two apps brings up the list's items: EddiDo when [theirs]; else this one, those from [since] on. */
data class ListDuty(val theirs: Boolean = false, val since: Long = 0L) {
    fun next(rings: Boolean, now: Long): ListDuty = when {
        rings == theirs -> this
        rings -> ListDuty(theirs = true)
        // Taken back, as EddiDo is gone or not connected any more. What it rang earlier doesn't come up again.
        else -> ListDuty(since = now - MARGIN)
    }

    /**
     * What this app brings up of [due], where [before] is how it was at the last look. EddiDo starts with
     * what comes after it was first asked, so what is due at that moment is still this app's, and so is
     * what came up here before and was put off.
     */
    fun ours(due: List<Reminder>, before: ListDuty, marks: Map<String, ReminderMark>): List<Reminder> = due.filter {
        Todos.idOf(it) == null || it.key in marks || if (theirs) !before.theirs else it.at >= since
    }

    private companion object {
        const val MARGIN = 5 * 60_000L
    }
}

/**
 * Hands EddiDo the address of the user's sender and the code for it, so that nobody has to type them.
 * It answers only an app that is signed by the same owner.
 */
class LinkProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val context = context ?: return null
        if (context.packageManager.checkSignatures(Binder.getCallingUid(), Process.myUid()) != PackageManager.SIGNATURE_MATCH) return null
        if (method != "sender") return null
        val me = Binder.clearCallingIdentity()
        return try {
            val s = Storage.get(context)
            val address = s.popupSender ?: return null
            val code = s.popupKey ?: return null
            Bundle().apply {
                putString("address", address)
                putString("code", code)
            }
        } finally {
            Binder.restoreCallingIdentity(me)
        }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
