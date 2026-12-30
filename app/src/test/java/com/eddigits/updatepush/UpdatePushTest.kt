package com.eddigits.updatepush

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Hands the service what Google's own service on the phone would. Nothing here goes online. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdatePushTest {

    class Service : UpdatePushService() {
        var announced = 0
        var addresses = 0
        override fun onUpdateAnnounced() { announced++ }
        override fun onAddressChanged() { addresses++ }
        override fun onOther(data: Map<String, String>) = "popup" in data
    }

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val service = Robolectric.buildService(Service::class.java).create().get()

    private fun message(id: String) =
        Intent("com.google.android.c2dm.intent.RECEIVE").putExtra("google.message_id", id)

    @Test fun topicIsOneThatFirebaseTakes() {
        val topic = UpdatePush.topic(context.packageName)
        assertEquals("update-com.usage.claudewidget", topic)
        assertTrue(Regex("[a-zA-Z0-9-_.~%]{1,900}").matches(topic))
    }

    @Test fun aPlainMessageAnnouncesAnUpdate() {
        service.handleIntent(message("plain").putExtra("version", "9.9"))
        assertEquals(1, service.announced)
    }

    @Test fun aMessageWithATitleAnnouncesItTooAndShowsNoNotification() {
        service.handleIntent(message("titled").putExtra("gcm.n.e", "1").putExtra("gcm.n.title", "New version"))
        assertEquals(1, service.announced)
        assertEquals(0, context.getSystemService(NotificationManager::class.java).activeNotifications.size)
    }

    @Test fun aMessageOfAnotherKindAnnouncesNothing() {
        service.handleIntent(message("other").putExtra("popup", "hidden"))
        assertEquals(0, service.announced)
    }

    @Test fun aNewAddressSignsUpAgain() {
        service.handleIntent(Intent("com.google.firebase.messaging.NEW_TOKEN").putExtra("token", "made-up"))
        assertEquals(1, service.addresses)
        assertEquals(0, service.announced)
    }

    @Test fun theAppsOwnServiceGetsTheMessages() {
        val found = context.packageManager.queryIntentServices(
            Intent("com.google.firebase.MESSAGING_EVENT").setPackage(context.packageName), 0,
        ).map { it.serviceInfo }
        val own = found.single { it.name == "com.usage.claudewidget.update.PushService" }
        assertFalse(own.exported)
    }
}
