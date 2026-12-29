package com.usage.claudewidget.services

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import com.usage.claudewidget.R
import com.usage.claudewidget.data.Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import kotlin.coroutines.resume

/**
 * ChatGPT has no public API for a plan's usage, so this reads what its own Usage page reads,
 * the same approach the app takes for Claude. The user signs in on chatgpt.com inside the app.
 * A stored access token serves the plain requests; when it runs out, an off-screen WebView
 * that still holds the ChatGPT session gets a new one.
 */
object ChatGptService : UsageService {
    override val id = "chatgpt"
    override val title = "ChatGPT"
    override val barColorRes = R.color.bar_chatgpt
    override val usageUrl = "https://chatgpt.com/settings/usage"
    override val connect = Connect.WebLogin(
        hint = "Sign in with your email. Google blocks its own button inside apps, " +
            "so if you use Google, type that address and use the emailed code.",
    )

    const val BASE = "https://chatgpt.com"
    const val LOGIN_URL = "$BASE/auth/login"
    private const val SESSION_URL = "$BASE/api/auth/session"
    private const val USAGE_PATH = "/backend-api/wham/usage"
    // Long sessions are split into "...session-token.0", ".1"; the shared start matches all.
    private const val SESSION_COOKIE = "__Secure-next-auth.session-token"
    private const val ACCOUNT = "chatgpt_account"

    override fun isConnected(storage: Storage) = !storage.serviceSecret(id).isNullOrBlank()

    override fun disconnect(context: Context) {
        val storage = Storage.get(context)
        storage.clearService(id)
        storage.clearService(ACCOUNT)
        val cm = CookieManager.getInstance()
        cm.getCookie(BASE).orEmpty().split(';').map { it.substringBefore('=').trim() }
            .filter { it.isNotEmpty() }
            .forEach { name ->
                listOf("", "; Domain=.chatgpt.com").forEach { domain ->
                    cm.setCookie(BASE, "$name=; Max-Age=0; Path=/; Secure$domain")
                }
            }
        cm.flush()
    }

    fun hasSessionCookie(): Boolean =
        CookieManager.getInstance().getCookie(BASE).orEmpty().contains(SESSION_COOKIE)

    override suspend fun fetch(context: Context, storage: Storage): ServiceResult {
        storage.serviceSecret(id)?.let { token ->
            val headers = buildMap {
                put("Authorization", "Bearer $token")
                storage.serviceSecret(ACCOUNT)?.let { put("ChatGPT-Account-Id", it) }
                storage.userAgent?.let { put("User-Agent", it) }
            }
            val r = Http.get(BASE + USAGE_PATH, headers)
            if (r.code == 200) parse(r.body)?.let { return it }
            // Server trouble or a rate limit isn't fixed by a new token.
            if (r.code == 429 || r.code >= 500) return ServiceResult.Soft("ChatGPT error ${r.code}")
        }
        return fetchInWebView(context, storage)
    }

    private fun parse(body: String): ServiceResult.Success? = try {
        ServiceResult.Success(ServiceParsers.chatGpt(body, System.currentTimeMillis()))
    } catch (_: Exception) {
        null
    }

    private suspend fun fetchInWebView(context: Context, storage: Storage): ServiceResult {
        val page = withTimeoutOrNull(40_000) { readPages(context.applicationContext, storage) }
            ?: return ServiceResult.Soft("ChatGPT didn't answer")
        val auth = ServiceParsers.chatGptSession(page.session)
            ?: return ServiceResult.NeedsAuth("Sign in to ChatGPT")
        storage.setServiceSecret(id, auth.accessToken)
        auth.accountId?.let { storage.setServiceSecret(ACCOUNT, it) }
        return when {
            page.usageStatus == 200 ->
                parse(page.usage) ?: ServiceResult.Soft("ChatGPT changed its usage page")
            page.usageStatus == 401 -> ServiceResult.NeedsAuth("Sign in to ChatGPT")
            else -> ServiceResult.Soft("ChatGPT error ${page.usageStatus}")
        }
    }

    private class Pages(val session: String, val usageStatus: Int, val usage: String)

    /**
     * Runs on chatgpt.com itself, so the browser's own session and any "checking your browser"
     * step apply. Answers null until the session page has really loaded.
     */
    internal val READ_SCRIPT = """
        (function () {
          function get(path, headers) {
            var x = new XMLHttpRequest();
            x.open('GET', path, false);
            for (var h in headers) x.setRequestHeader(h, headers[h]);
            x.send();
            return x;
          }
          try {
            if (location.hostname !== 'chatgpt.com') return null;
            var s = get('/api/auth/session', {});
            if (s.status !== 200) return null;
            var session = JSON.parse(s.responseText);
            if (!session || !session.accessToken) return [s.responseText, 0, ''];
            var headers = { 'Authorization': 'Bearer ' + session.accessToken };
            if (session.account && session.account.id) headers['ChatGPT-Account-Id'] = session.account.id;
            var u = get('$USAGE_PATH', headers);
            return [s.responseText, u.status, u.responseText];
          } catch (e) { return null; }
        })();
    """.trimIndent()

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun readPages(app: Context, storage: Storage): Pages = withContext(Dispatchers.Main) {
        var loaded = false
        val webView = WebView(app)
        try {
            webView.settings.javaScriptEnabled = true
            webView.settings.domStorageEnabled = true
            storage.userAgent?.let { webView.settings.userAgentString = it }
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    loaded = true
                }
            }
            webView.loadUrl(SESSION_URL)
            var pages: Pages? = null
            while (pages == null) { // the caller's timeout ends this
                delay(700)
                if (loaded) pages = decode(evaluate(webView))
            }
            CookieManager.getInstance().flush()
            pages
        } finally {
            webView.stopLoading()
            webView.destroy()
        }
    }

    private suspend fun evaluate(webView: WebView): String = suspendCancellableCoroutine { cont ->
        webView.evaluateJavascript(READ_SCRIPT) { if (cont.isActive) cont.resume(it ?: "null") }
    }

    private fun decode(raw: String): Pages? = try {
        val a = JSONArray(raw)
        Pages(a.getString(0), a.getInt(1), a.getString(2))
    } catch (_: Exception) {
        null // "null" while a check or redirect is still running
    }
}
