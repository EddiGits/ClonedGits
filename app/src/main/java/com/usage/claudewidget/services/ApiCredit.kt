package com.usage.claudewidget.services

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import com.usage.claudewidget.R
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.services.ApiCreditParsers.Reading
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import kotlin.coroutines.resume

/**
 * The monthly API credit that comes with a Claude or ChatGPT plan. Neither company has a public
 * way to ask what is left of it, with or without an API key. So this opens the billing page in
 * the app's own signed-in WebView and notes the credit that the page loads and shows. It only
 * reads. When the credit isn't recognised, it says so and shows no figure.
 */
abstract class ApiCredit : UsageService {
    override val showsCredits = true
    override val refreshEveryMs = 3 * 60 * 60 * 1000L // each read loads a whole page
    abstract val pageHost: String
    /** Matches the path of the answers to keep. */
    abstract val answers: String
    abstract fun parse(page: ApiCreditParsers.Page, now: Long): Reading?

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
        val seen = "(Read: ${page.seen.ifEmpty { "nothing" }})"
        return when (val reading = page.reading) {
            is Reading.Found -> ServiceResult.Success(reading.snapshot)
            is Reading.Missing -> {
                // A figure of a month that is still running is worth more than a page that shows none.
                val running = storage.serviceSnapshot(id)?.meters.orEmpty().any { it.resetsAtEpochMs > now }
                val reason = "${reading.reason} $seen"
                if (running) ServiceResult.Soft(reason)
                else ServiceResult.Success(ApiCreditParsers.nothingYet(rowName, reason, now))
            }
            null -> if (page.signedOut) ServiceResult.NeedsAuth("Sign in to $pageHost")
            else ServiceResult.Soft("the billing page looks different now. $seen")
        }
    }

    private class Look(val signedOut: Boolean, val reading: Reading?, val seen: String)

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun read(app: Context, storage: Storage, url: String, now: Long): Look? {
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
            var last: Look? = null
            var settled = 0
            repeat(TRIES) {
                delay(1_000)
                val (host, path, page) = decode(evaluate(webView, read(answers))) ?: return@repeat
                val reading = if (host == pageHost) parse(page, now) else null
                last = Look(
                    signedOut = host != pageHost || LOGIN.containsMatchIn(path),
                    reading = reading,
                    seen = page.answers.joinToString { it.shape() },
                )
                // Anything but a sure figure gets some more seconds, as the page may still be filling in.
                settled = if (reading == null) 0 else settled + 1
                if ((reading as? Reading.Found)?.sure == true || settled >= SETTLED) {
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

    private fun decode(raw: String): Triple<String, String, ApiCreditParsers.Page>? = try {
        val a = JSONArray(raw)
        val kept = a.getJSONArray(2)
        val rows = a.getJSONArray(3)
        Triple(
            a.getString(0), a.getString(1),
            ApiCreditParsers.Page(
                answers = (0 until kept.length()).map { i ->
                    kept.getJSONArray(i).let { ApiCreditParsers.Answer(it.getString(0), it.getString(1)) }
                },
                rows = (0 until rows.length()).map { rows.getString(it) },
                sum = a.getString(4),
                shown = a.getBoolean(5),
            ),
        )
    } catch (_: Exception) {
        null
    }

    private suspend fun evaluate(webView: WebView, script: String): String = suspendCancellableCoroutine { cont ->
        webView.evaluateJavascript(script) { if (cont.isActive) cont.resume(it ?: "null") }
    }

    internal companion object {
        private const val TRIES = 40
        private const val SETTLED = 10
        private val LOGIN = Regex("login|log-in|signin|auth|onboarding", RegexOption.IGNORE_CASE)

        /** Keeps the answers whose address matches, as the page itself loads them. */
        fun listen(pattern: String) = """
            (function () {
              if (window.__aiCredit) return;
              var kept = window.__aiCredit = [];
              var wanted = /$pattern/;
              function pathOf(url) { return String(url).replace(/^https?:\/\/[^\/]+/, '').split('?')[0]; }
              function keep(url, text) {
                var path = pathOf(url);
                if (!wanted.test(path) || !text || text.length > 200000) return;
                for (var i = 0; i < kept.length; i++) if (kept[i][0] === path) { kept[i][1] = text; return; }
                if (kept.length < 20) kept.push([path, text]);
              }
              var original = window.fetch;
              if (original) window.fetch = function (input) {
                var url = input && input.url ? input.url : input;
                return original.apply(this, arguments).then(function (r) {
                  try { if (r.ok && wanted.test(pathOf(url))) r.clone().text().then(function (t) { keep(url, t); }, function () {}); } catch (e) {}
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
         * way the page asked, where the page's own cookie is enough for that. Then what the page
         * itself shows of a plan's credit: the smallest pieces that name it with an "$x of $y",
         * widened to their table row. Nothing else on the page is taken.
         */
        fun read(pattern: String) = """
            (function () {
              var kept = window.__aiCredit || [];
              var wanted = /$pattern/;
              if (window.fetch && !window.__aiCreditAgain) {
                var missed = performance.getEntriesByType('resource').map(function (e) { return e.name; })
                  .filter(function (u) {
                    if (u.indexOf(location.origin + '/') !== 0) return false;
                    var path = u.slice(location.origin.length).split('?')[0];
                    if (!wanted.test(path)) return false;
                    return !kept.some(function (k) { return k[0] === path; });
                  });
                if (missed.length && document.readyState === 'complete') {
                  window.__aiCreditAgain = true;
                  missed.slice(0, 5).forEach(function (u) { window.fetch(u, { credentials: 'include' }).catch(function () {}); });
                }
              }
              var text = document.body ? document.body.innerText || '' : '';
              var sum = (text.match(/\$[\d.,]+\s+promotional credits? available/i) || [''])[0];
              var amounts = /\$\s*[\d.,]+\s*of\s*(US)?\s*\$\s*[\d.,]+/;
              function fits(e) {
                var t = e.textContent;
                return t.length < 1000 && /API credit/i.test(t) && amounts.test(t);
              }
              function cells(e) {
                var out = [], walk = document.createTreeWalker(e, 4), n;
                while ((n = walk.nextNode())) if (n.nodeValue.trim()) out.push(n.nodeValue.trim());
                return out.join('\n');
              }
              var pieces = [].filter.call(document.querySelectorAll('tr, li, div, section'), fits);
              var rows = pieces.filter(function (e) {
                return !pieces.some(function (other) { return other !== e && e.contains(other); });
              }).map(function (e) { return cells(e.closest('tr, [role=row]') || e); });
              return [location.hostname, location.pathname, kept, rows.slice(0, 20), sum, /Credit balance/i.test(text)];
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
    override val answers = "\\/api\\/.*(credit|promo)"
    override val connect = Connect.WebPage(
        hint = "Claim the monthly credit once, then sign in to the Claude Console here. An API key isn't " +
            "needed for this: Anthropic gives no balance to a key.",
        url = usageUrl,
    )
    override val links = listOf(
        "Claim credit" to "https://claude.ai/settings/billing",
        "Create API key" to "https://platform.claude.com/keys/api-keys",
    )

    override fun parse(page: ApiCreditParsers.Page, now: Long) = ApiCreditParsers.claude(page, now)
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

    override fun parse(page: ApiCreditParsers.Page, now: Long) = ApiCreditParsers.openAi(page, now)
}
