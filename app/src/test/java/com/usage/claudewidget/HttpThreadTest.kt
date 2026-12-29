package com.usage.claudewidget

import com.usage.claudewidget.services.Http
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File
import java.io.IOException

/**
 * Android refuses network calls on the main thread (NetworkOnMainThreadException), which is
 * where the app's buttons call from. So a request has to leave its caller's thread by itself.
 */
class HttpThreadTest {
    @Test fun requestLeavesTheCallersThread() {
        val original = Http.client
        val server = MockWebServer()
        var requestThread: Thread? = null
        try {
            server.enqueue(MockResponse().setBody("ok"))
            server.start()
            Http.client = original.newBuilder()
                .addInterceptor { requestThread = Thread.currentThread(); it.proceed(it.request()) }
                .build()
            val reply = runBlocking { Http.get(server.url("/").toString(), mapOf("x-test" to "1")) }
            assertEquals("ok", reply.body)
            assertEquals("1", server.takeRequest().getHeader("x-test"))
            assertNotNull(requestThread)
            assertNotSame(Thread.currentThread(), requestThread)
        } finally {
            Http.client = original
            server.shutdown()
        }
    }

    @Test fun downloadIsWholeOrNotThere() {
        val server = MockWebServer()
        val file = File.createTempFile("download", ".apk")
        try {
            val bytes = ByteArray(300_000) { it.toByte() }
            server.enqueue(MockResponse().setBody(Buffer().write(bytes)))
            server.enqueue(MockResponse().setResponseCode(404).setBody("no"))
            server.enqueue(
                MockResponse().setBody(Buffer().write(bytes)).setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
            )
            server.start()
            val url = server.url("/a.apk").toString()
            val told = mutableListOf<Int>()
            runBlocking { Http.download(url, file) { told += it } }
            assertArrayEquals(bytes, file.readBytes())
            assertEquals(100, told.last())
            repeat(2) {
                assertThrows(IOException::class.java) { runBlocking { Http.download(url, file) {} } }
                assertFalse(file.exists())
            }
        } finally {
            file.delete()
            server.shutdown()
        }
    }
}
