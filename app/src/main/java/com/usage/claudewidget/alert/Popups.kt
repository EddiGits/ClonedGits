package com.usage.claudewidget.alert

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.eddigits.updatepush.UpdatePush
import com.google.firebase.messaging.FirebaseMessaging
import com.usage.claudewidget.R
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.services.Http
import com.usage.claudewidget.todo.Todos
import org.json.JSONObject
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pop-ups that the user's own Claude sessions send. They go through a small sender in the user's own
 * Cloudflare account (popup-sender/ in this repository), which encrypts them for this phone. This
 * phone makes the key, and everything else comes out of it: the topic that it listens to, which
 * nobody can guess, and the key that opens a message. So a message from anyone else opens nothing.
 */
object Popups {
    /** The one field of such a message. */
    const val FIELD = "popup"

    fun isOn(context: Context): Boolean = Storage.get(context).popupKey != null

    /**
     * Gives the sender this phone's key and [google], the text of the key file from Google. Neither is
     * shown, and Google's isn't kept here. An address that isn't a sender gets neither: it's asked first.
     */
    suspend fun connect(context: Context, address: String, google: String): String? {
        val home = homeOf(address) ?: return "That isn't a web address"
        val file = keyFile(google) ?: return "That isn't a key file from Google"
        val s = Storage.get(context)
        if (!UpdatePush.isSetUp(context)) return "This version of the app was built without Firebase"
        val name = Http.get("$home/.well-known/oauth-protected-resource", emptyMap())
        if (name.code != 200 || "\"$home/mcp\"" !in name.body.replace("\\/", "/")) return "There is no sender at that address"
        val key = s.popupKey ?: PopupKey.make()
        val r = Http.send("POST", "$home/setup", null, JSONObject().put("key", key).put("google", file).toString())
        if (r.code != 200) return problem(r)
        s.popupKey = key
        s.popupSender = home
        listen(context)
        Todos.onConnected(context)
        return null
    }

    /** Ends it on both sides. Without a connection the sender keeps what it has, which only this key opens. */
    suspend fun disconnect(context: Context) {
        val s = Storage.get(context)
        val key = s.popupKey ?: return
        s.popupSender?.let { runCatching { Http.send("DELETE", "$it/setup", key, null) } }
        if (UpdatePush.isSetUp(context)) runCatching { FirebaseMessaging.getInstance().unsubscribeFromTopic(PopupKey.topic(key)) }
        s.popupKey = null
        s.popupSender = null
        // The to-do list stays on the phone.
        s.todoWaiting = emptyList()
    }

    /** Sends one all the way round, or says why it can't. */
    suspend fun tryIt(context: Context): String? {
        val s = Storage.get(context)
        val note = JSONObject().put("title", "Pop-ups from Claude work").put("text", "This one came through your own sender.").put("kind", "done").put("from", "Eddi Station")
        val r = Http.send("POST", "${s.popupSender}/send", s.popupKey, note.toString())
        return if (r.code == 200) null else problem(r)
    }

    private fun problem(r: Http.Reply): String =
        runCatching { JSONObject(r.body).optString("error") }.getOrNull()?.takeIf { it.isNotBlank() }?.take(120) ?: "The sender answered with error ${r.code}"

    /** At each start of the app, as Firebase forgets it when the phone gets a new address. */
    fun listen(context: Context) {
        val key = Storage.get(context).popupKey ?: return
        if (UpdatePush.isSetUp(context)) runCatching { FirebaseMessaging.getInstance().subscribeToTopic(PopupKey.topic(key)) }
    }

    /** From Firebase, not on the main thread. */
    fun received(context: Context, hidden: String) {
        val note = Storage.get(context).popupKey?.let { read(it, hidden) } ?: return
        val app = context.applicationContext
        val over = Settings.canDrawOverlays(app)
        // Firebase slows an app down whose messages never show as a notification; it also stays if the pop-up is missed.
        if (EndAlerts.canNotify(app)) notify(app, note, quiet = over)
        if (over) runCatching { app.startActivity(ReminderActivity.intent(app, listOf(note))) }
    }

    internal fun read(key: String, hidden: String): Reminder? = runCatching {
        val o = JSONObject(PopupKey.open(key, hidden))
        val at = o.getLong("at")
        Reminder(
            "note $at", o.getString("title"), o.optString("text").ifBlank { null }, at,
            kind(o.optString("kind")),
            o.optString("link").takeIf { it.startsWith("https://claude.ai/") },
            o.optString("from").ifBlank { null },
        )
    }.getOrNull()

    internal fun kind(name: String): Reminder.Kind = when (name) {
        "done" -> Reminder.Kind.DONE
        "waiting" -> Reminder.Kind.WAITING
        "question" -> Reminder.Kind.QUESTION
        else -> Reminder.Kind.NOTE
    }

    /** "example.workers.dev/" becomes "https://example.workers.dev". */
    internal fun homeOf(address: String): String? {
        val bare = address.trim().removePrefix("https://").substringBefore('/')
        return if (Regex("[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+").matches(bare)) "https://${bare.lowercase()}" else null
    }

    /** Only the three parts that are needed to send, so nothing else of the file leaves the phone. */
    internal fun keyFile(text: String): JSONObject? = runCatching {
        val all = JSONObject(text)
        if (all.getString("type") != "service_account") return null
        JSONObject().apply { listOf("client_email", "private_key", "project_id").forEach { put(it, all.getString(it)) } }
    }.getOrNull()

    private fun notify(context: Context, note: Reminder, quiet: Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = if (quiet) "popups-quiet" else "popups"
        manager.createNotificationChannel(
            NotificationChannel(
                channel, if (quiet) "Beside a pop-up from Claude" else "From Claude",
                if (quiet) NotificationManager.IMPORTANCE_LOW else NotificationManager.IMPORTANCE_HIGH,
            )
        )
        val open = PendingIntent.getActivity(
            context, note.key.hashCode(), ReminderActivity.intent(context, listOf(note)),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        manager.notify(
            note.key, Reminders.NOTIFICATION,
            NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_bell)
                .setContentTitle(note.title)
                .setContentText(listOfNotNull(note.from, note.detail ?: note.kind.label).joinToString(" · "))
                .setPriority(if (quiet) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }
}

/** One key gives several that say nothing about each other. The sender does the same. */
internal object PopupKey {
    fun make(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) })

    fun topic(key: String): String = "popup-" + derive(key, "topic").joinToString("") { "%02x".format(it) }.take(40)

    /** Throws when it wasn't made with this key, or was changed on the way. */
    fun open(key: String, hidden: String): String {
        val all = Base64.getUrlDecoder().decode(hidden)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(derive(key, "text"), "AES"), GCMParameterSpec(128, all, 0, 12))
        return String(cipher.doFinal(all, 12, all.size - 12), Charsets.UTF_8)
    }

    private fun derive(key: String, use: String): ByteArray = Mac.getInstance("HmacSHA256")
        .apply { init(SecretKeySpec(Base64.getUrlDecoder().decode(key), "HmacSHA256")) }.doFinal(use.toByteArray())
}
