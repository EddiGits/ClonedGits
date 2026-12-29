package com.usage.claudewidget.services

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** The one way the services reach the network. Leaves the caller's thread by itself. */
internal object Http {
    internal var client = OkHttpClient.Builder()
        .callTimeout(20, TimeUnit.SECONDS)
        .followRedirects(false) // never carry a key to another address
        .build()

    class Reply(val code: Int, val body: String)

    suspend fun get(url: String, headers: Map<String, String>): Reply = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).header("Accept", "application/json")
        headers.forEach { (k, v) -> req.header(k, v) }
        client.newCall(req.build()).execute().use { Reply(it.code, it.body?.string().orEmpty()) }
    }
}
