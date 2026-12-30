package com.eddigits.updatepush

import android.content.Context
import android.content.Intent
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Tells an app at once, through Firebase Cloud Messaging, that a new version of it is out.
 *
 * The same file works in any app; nothing in it belongs to one. To use it in another app:
 * 1. Copy this file as it is.
 * 2. Gradle: the google-services plugin, applied only when google-services.json is there, and
 *    firebase-messaging, as in app/build.gradle.kts here.
 * 3. A class that extends [UpdatePushService] and looks for the update, declared in the manifest
 *    with the action com.google.firebase.MESSAGING_EVENT and exported="false".
 * 4. Call [UpdatePush.listen] when the app opens and after it was updated.
 *
 * To announce a version, send any message to the topic "update-<package name>". What the message
 * says is never read: it only makes the app look for itself, so a false one does no harm.
 */
object UpdatePush {

    fun topic(packageName: String): String = "update-$packageName"

    /** False in a build made without google-services.json. */
    fun isSetUp(context: Context): Boolean = FirebaseApp.getApps(context).isNotEmpty()

    /**
     * Signs this phone up for its app's announcements. Firebase keeps trying by itself while the
     * phone is offline. [onListening] comes on the main thread once it worked.
     */
    fun listen(context: Context, onListening: () -> Unit = {}) {
        if (!isSetUp(context)) return
        // A phone without Google's services can throw here; it still looks at each refresh.
        runCatching {
            FirebaseMessaging.getInstance().subscribeToTopic(topic(context.packageName))
                .addOnCompleteListener { if (it.isSuccessful) onListening() }
        }
    }
}

abstract class UpdatePushService : FirebaseMessagingService() {

    /** Look for the update. Not on the main thread, and with only a few seconds: start a job. */
    protected abstract fun onUpdateAnnounced()

    /** This phone has a new address, or its first: call [UpdatePush.listen] again. */
    protected abstract fun onAddressChanged()

    /** For an app that gets messages of another kind too: true for one that isn't about an update. */
    protected open fun onOther(data: Map<String, String>): Boolean = false

    override fun onMessageReceived(message: RemoteMessage) {
        if (!onOther(message.data)) onUpdateAnnounced()
    }

    /** Google dropped messages that waited too long; one of them may have been an update. */
    override fun onDeletedMessages() = onUpdateAnnounced()

    override fun onNewToken(token: String) = onAddressChanged()

    /**
     * Firebase's own tools send messages with a title. With the app closed, Firebase would show such
     * a message as a notification and tell the app nothing, so the mark that makes it one comes off.
     */
    override fun handleIntent(intent: Intent) {
        NOTIFICATION_MARKS.forEach(intent::removeExtra)
        super.handleIntent(intent)
    }

    private companion object {
        val NOTIFICATION_MARKS = listOf("gcm.n.e", "gcm.notification.e")
    }
}
