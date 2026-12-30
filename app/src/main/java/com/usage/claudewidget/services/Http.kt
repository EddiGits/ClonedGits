package com.usage.claudewidget.services

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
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

    /** With a [key] of the user's, if any, and a [json] body, if any. */
    suspend fun send(method: String, url: String, key: String?, json: String?): Reply = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).method(method, json?.toRequestBody("application/json".toMediaType()))
        if (key != null) req.header("Authorization", "Bearer $key")
        client.newCall(req.build()).execute().use { Reply(it.code, it.body?.string().orEmpty()) }
    }

    /** Saves a file, telling the percent done as it grows. A half file is never left behind. */
    suspend fun download(
        url: String,
        to: File,
        headers: Map<String, String> = emptyMap(),
        onProgress: (Int) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val slow = client.newBuilder().callTimeout(10, TimeUnit.MINUTES).build()
        try {
            val request = Request.Builder().url(url)
            headers.forEach { (k, v) -> request.header(k, v) }
            slow.newCall(request.build()).execute().use { r ->
                if (r.code != 200) throw IOException("Download error ${r.code}")
                val body = r.body ?: throw IOException("Empty download")
                val total = body.contentLength()
                var done = 0L
                var told = -1
                to.outputStream().use { out ->
                    val input = body.byteStream()
                    val part = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val n = input.read(part)
                        if (n < 0) break
                        out.write(part, 0, n)
                        done += n
                        val pct = if (total > 0) (done * 100 / total).toInt() else 0
                        if (pct != told) {
                            told = pct
                            onProgress(pct)
                        }
                    }
                }
                if (total > 0 && done != total) throw IOException("The download stopped early")
            }
        } catch (e: Throwable) {
            to.delete()
            throw e
        }
    }
}
