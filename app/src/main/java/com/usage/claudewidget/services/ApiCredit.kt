package com.usage.claudewidget.services

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import com.usage.claudewidget.R
import com.usage.claudewidget.data.Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import kotlin.coroutines.resume

/**
 * The monthly API credit that comes with a Claude or ChatGPT plan. Neither company has a public
 * way to ask what is left of it, with or without an API key. So this opens the billing page in
 * the app's own signed-in WebView and notes the balance that the page loads for itself. It only
 * reads. When the balance isn't recognised, it says so and shows no figure.
 */
abstract class ApiCredit : UsageService {
    override val showsCredits = true
    override val refreshEveryMs = 3 * 60 * 60 * 1000L // each read loads a whole page
    abstract val pageHost: String
    /** Matches the address of the answers that can hold the balance. */
    abstract val answers: String
    abstract fun parse(answers: List<ApiCreditParsers.Answer>, now: Long): ServiceSnapshot?

    override fun isConnected(storage: Storage) = !storage.serviceSecret(id).isNullOrBlank()
    override fun shownByDefault(storage: Storage) = isConnected(storage)

    fun setConnected(storage: Storage) {
        storage.setServiceSecret(id, "page")
        storage.setServiceNeedsAuth(id, false)
    }

    override fun disconnect(context: Context) {
        Storage.get(context).clearService(id)
        val cm = CookieManager.getInstance()
        val base = "https://$pageHost"
        cm.getCookie(base).orEmpty().split(';').map { it.substringBefore('=').trim() }
            .filter { it.isNotEmpty() }
            .forEach { name ->
                listOf("", "; Domain=$pageHost").forEach { domain ->
                    cm.setCookie(base, "$name=; Max-Age=0; Path=/; Secure$domain")
                }
            }
        cm.flush()
    }

    override suspend fun fetch(context: Context, storage: Storage): ServiceResult {
        val url = (connect as Connect.WebPage).url
        val now = System.currentTimeMillis()
        val page = withContext(Dispatchers.Main) { read(context.applicationContext, storage, url, now) }
            ?: return ServiceResult.Soft("the billing page didn't load")
        page.snapshot?.let { return ServiceResult.Success(it) }
        if (page.signedOut) return ServiceResult.NeedsAuth("Sign in to $pageHost")
        return ServiceResult.Soft(
            "no balance found. Claim the credit first if you haven't. (Read: ${page.seen.ifEmpty { "nothing" }})"
        )
    }

    private class Page(val signedOut: Boolean, val snapshot: ServiceSnapshot?, val seen: String)

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun read(app: Context, storage: Storage, url: String, now: Long): Page? {
        val webView = WebView(app)
        // Laid out at a desktop's size, though never shown: some pages load nothing at size zero.
        webView.layout(0, 0, 1280, 900)
        try {
            webView.settings.javaScriptEnabled = true
            webView.settings.domStorageEnabled = true
            storage.userAgent?.let { webView.settings.userAgentString = it }
            webView.webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                    view.evaluateJavascript(listen(answers), null)
                }
            }
            webView.loadUrl(url)
            var last: Page? = null
            repeat(TRIES) {
                delay(1_000)
                val raw = evaluate(webView, read(answers))
                val (host, path, seen) = decode(raw) ?: return@repeat
                val snapshot = if (host == pageHost) parse(seen, now) else null
                last = Page(
                    signedOut = host != pageHost || LOGIN.containsMatchIn(path),
                    snapshot = snapshot,
                    seen = seen.joinToString { it.shape() },
                )
                if (snapshot != null) {
                    CookieManager.getInstance().flush()
                    return last
                }
            }
            return last
        } finally {
            webView.stopLoading()
            webView.destroy()
        }
    }

    private fun decode(raw: String): Triple<String, String, List<ApiCreditParsers.Answer>>? = try {
        val a = JSONArray(raw)
        val list = a.getJSONArray(2)
        Triple(
            a.getString(0), a.getString(1),
            (0 until list.length()).map { i ->
                list.getJSONArray(i).let { ApiCreditParsers.Answer(it.getString(0), it.getString(1)) }
            },
        )
    } catch (_: Exception) {
        null
    }

    private suspend fun evaluate(webView: WebView, script: String): String = suspendCancellableCoroutine { cont ->
        webView.evaluateJavascript(script) { if (cont.isActive) cont.resume(it ?: "null") }
    }

    internal companion object {
        private const val TRIES = 40
        private val LOGIN = Regex("login|log-in|signin|auth|onboarding", RegexOption.IGNORE_CASE)

        /** Keeps the answers whose address matches, as the page itself loads them. */
        fun listen(pattern: String) = """
            (function () {
              if (window.__aiCredit) return;
              var kept = window.__aiCredit = [];
              var wanted = /$pattern/;
              function keep(url, text) {
                url = String(url);
                if (!wanted.test(url) || !text || text.length > 200000) return;
                var path = url.replace(/^https?:\/\/[^\/]+/, '').split('?')[0];
                for (var i = 0; i < kept.length; i++) if (kept[i][0] === path) { kept[i][1] = text; return; }
                if (kept.length < 20) kept.push([path, text]);
              }
              var original = window.fetch;
              if (original) window.fetch = function (input) {
                var url = input && input.url ? input.url : input;
                return original.apply(this, arguments).then(function (r) {
                  try { if (r.ok && wanted.test(String(url))) r.clone().text().then(function (t) { keep(url, t); }, function () {}); } catch (e) {}
                  return r;
                });
              };
              var open = XMLHttpRequest.prototype.open;
              XMLHttpRequest.prototype.open = function (method, url) {
                this.addEventListener('load', function () {
                  try { if (this.status === 200 && typeof this.response === 'string') keep(url, this.response); } catch (e) {}
                });
                return open.apply(this, arguments);
              };
            })();
        """.trimIndent()

        /**
         * What was kept. An answer that came before [listen] was in place is asked for again, the
         * way the page asked, where the page's own cookie is enough for that.
         */
        fun read(pattern: String) = """
            (function () {
              var kept = window.__aiCredit || [];
              var wanted = /$pattern/;
              if (window.fetch && !window.__aiCreditAgain) {
                var missed = performance.getEntriesByType('resource').map(function (e) { return e.name; })
                  .filter(function (u) {
                    if (u.indexOf(location.origin + '/') !== 0 || !wanted.test(u)) return false;
                    var path = u.slice(location.origin.length).split('?')[0];
                    return !kept.some(function (k) { return k[0] === path; });
                  });
                if (missed.length && document.readyState === 'complete') {
                  window.__aiCreditAgain = true;
                  missed.slice(0, 5).forEach(function (u) { window.fetch(u, { credentials: 'include' }).catch(function () {}); });
                }
              }
              return [location.hostname, location.pathname, kept];
            })();
        """.trimIndent()
    }
}

object ClaudeApiCredit : ApiCredit() {
    override val id = "claude_api"
    override val title = "Claude API credit"
    override val rowName = "Claude API"
    override val barColorRes = R.color.accent
    override val usageUrl = "https://platform.claude.com/spending/billing"
    override val pageHost = "platform.claude.com"
    override val answers = "\\/api\\/.*(credit|promo|grant|balance)"
    override val connect = Connect.WebPage(
        hint = "Claim the monthly credit once, then sign in to the Claude Console here. An API key isn't " +
            "needed for this: Anthropic gives no balance to a key.",
        url = usageUrl,
    )
    override val links = listOf(
        "Claim credit" to "https://claude.ai/settings/billing",
        "Create API key" to "https://platform.claude.com/keys/api-keys",
    )

    override fun parse(answers: List<ApiCreditParsers.Answer>, now: Long) = ApiCreditParsers.claude(answers, now)
}

object ChatGptApiCredit : ApiCredit() {
    override val id = "openai_api"
    override val title = "ChatGPT API credit"
    override val rowName = "ChatGPT API"
    override val barColorRes = R.color.bar_chatgpt
    override val usageUrl = "https://platform.openai.com/settings/organization/billing/credit-grants"
    override val pageHost = "platform.openai.com"
    override val answers = "credit_grants"
    override val connect = Connect.WebPage(
        hint = "Claim the monthly credit once, then sign in to the OpenAI platform here. An API key isn't " +
            "needed for this: OpenAI gives no balance to a key.",
        url = usageUrl,
    )
    override val links = listOf(
        "Claim credit" to "https://chatgpt.com/settings/billing",
        "Create API key" to "https://platform.openai.com/api-keys",
    )

    override fun parse(answers: List<ApiCreditParsers.Answer>, now: Long) = ApiCreditParsers.openAi(answers, now)
}
