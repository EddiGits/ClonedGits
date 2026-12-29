package com.usage.claudewidget

import com.usage.claudewidget.services.Http
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Test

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
}
