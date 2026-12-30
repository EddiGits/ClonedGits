package com.usage.claudewidget.data

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.view.ViewGroup.LayoutParams
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import kotlin.coroutines.resume

/**
 * Reads names and addresses from a list on claude.ai, in the app's own signed-in WebView. There is
 * no public way to ask for them, so this looks at the links the page shows and at the data the
 * page itself loads. It only reads; it never clicks or sends anything. An item's address is
 * claude.ai/[folder]/[idStart]… and the list is at claude.ai/[folder].
 */
class ClaudeListFinder(private val folder: String, private val idStart: String) {

    sealed interface Result {
        data class Found(val links: List<ChannelLink>, val groups: ClaudeGroups.Found = ClaudeGroups.NONE) : Result
        data object NeedsLogin : Result
        /** [detail] says what the page looked like, without any address or name from it. */
        data class Nothing(val detail: String) : Result
    }

    private val page = "${Const.BASE}/$folder"

    /** Only sessions have groups. */
    private val grouped = folder == "code"

    suspend fun find(activity: Activity): Result = withContext(Dispatchers.Main) {
        val density = activity.resources.displayMetrics.density
        // In the window but a single pixel in size: a page that isn't in one may never draw its
        // list. The page itself gets a desktop's size, so that a side list isn't folded away.
        val pixel = FrameLayout(activity)
        val webView = WebView(activity)
        pixel.addView(webView, FrameLayout.LayoutParams((1280 * density).toInt(), (900 * density).toInt()))
        activity.addContentView(pixel, LayoutParams(1, 1))
        try {
            read(webView, Storage.get(activity))
        } finally {
            (pixel.parent as? android.view.ViewGroup)?.removeView(pixel)
            pixel.removeAllViews()
            webView.stopLoading()
            webView.destroy()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun read(webView: WebView, storage: Storage): Result {
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        storage.userAgent?.let { webView.settings.userAgentString = it }
        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                if (grouped) view.evaluateJavascript(ClaudeGroups.listen, null)
                view.evaluateJavascript(listen, null)
            }
        }
        webView.loadUrl(page)

        var last: Page? = null
        var same = 0
        repeat(TRIES) {
            delay(1_000)
            val page = decode(evaluate(webView, if (grouped) "${ClaudeGroups.look(storage.orgId)};\n$read" else read)) ?: return@repeat
            if (page.path.startsWith("/login")) return Result.NeedsLogin
            same = if (page.links == last?.links) same + 1 else 0
            last = page
            // The list can arrive in parts, so wait until it stops growing.
            if (page.links.isNotEmpty() && same >= SETTLED && (!page.busy || same >= PATIENT)) return Result.Found(page.links, page.groups)
        }
        val page = last ?: return Result.Nothing("the page didn't load")
        return if (page.links.isNotEmpty()) Result.Found(page.links, page.groups)
        else Result.Nothing("page /${page.path.split('/').getOrElse(1) { "" }}, ${page.anchors} links, ${page.answers} answers read")
    }

    private class Page(
        val path: String, val anchors: Int, val answers: Int, val links: List<ChannelLink>,
        val busy: Boolean, val groups: ClaudeGroups.Found,
    )

    private fun decode(raw: String): Page? = try {
        val a = JSONArray(raw)
        Page(
            a.getString(0), a.getInt(1), a.getInt(2), ChannelLinks.fromPage(a.getJSONArray(3), folder, idStart),
            a.optBoolean(4), ClaudeGroups.fromPage(a.optJSONArray(5)),
        )
    } catch (_: Exception) {
        null
    }

    private suspend fun evaluate(webView: WebView, script: String): String = suspendCancellableCoroutine { cont ->
        webView.evaluateJavascript(script) { if (cont.isActive) cont.resume(it ?: "null") }
    }

    /** Notes items in the answers the page loads for itself. Safe to run more than once. */
    internal val listen = """
        (function () {
          if (location.hostname !== 'claude.ai' || window.__aiUsage) return;
          var seen = window.__aiUsage = { names: {}, answers: 0 };
          function walk(o, depth) {
            if (!o || typeof o !== 'object' || depth > 8) return;
            if (typeof o.id === 'string' && /^$idStart[A-Za-z0-9]+$/.test(o.id)) {
              var n = o.name || o.display_name || o.title;
              if (typeof n === 'string' && n.trim()) seen.names[o.id] = n.trim();
            }
            Object.keys(o).slice(0, 2000).forEach(function (k) { walk(o[k], depth + 1); });
          }
          var original = window.fetch;
          if (!original) return;
          window.fetch = function () {
            return original.apply(this, arguments).then(function (r) {
              try {
                if ((r.headers.get('content-type') || '').indexOf('json') >= 0) {
                  r.clone().json().then(function (j) { seen.answers++; walk(j, 0); if (window.__aiGroups) window.__aiGroups.note(j); }, function () {});
                }
              } catch (e) {}
              return r;
            });
          };
        })();
    """.trimIndent()

    private val readGroups get() = ClaudeGroups.read

    /** The page's own links in order, then any that only its data mentioned. */
    internal val read = """
        (function () {
          if (location.hostname !== 'claude.ai') return null;
          var seen = window.__aiUsage || { names: {}, answers: 0 };
          var anchors = document.querySelectorAll('a[href]');
          var out = [], done = {};
          function firstText(node) {
            if (node.nodeType === 3) return (node.nodeValue || '').trim();
            for (var i = 0; i < node.childNodes.length; i++) {
              var t = firstText(node.childNodes[i]);
              if (t) return t;
            }
            return '';
          }
          for (var i = 0; i < anchors.length; i++) {
            var a = anchors[i];
            var m = a.hostname === 'claude.ai' && /^\/$folder\/($idStart[A-Za-z0-9]+)\/?$/.exec(a.pathname);
            if (!m || done[m[1]]) continue;
            var name = seen.names[m[1]] || firstText(a) || a.getAttribute('aria-label') || '';
            if (!name || /^https?:/.test(name)) continue;
            done[m[1]] = true;
            out.push([m[1], name]);
          }
          Object.keys(seen.names).forEach(function (id) {
            if (!done[id]) out.push([id, seen.names[id]]);
          });
          var groups = window.__aiGroups;
          return [location.pathname, anchors.length, seen.answers, out, !!groups && groups.busy > 0, groups ? $readGroups(out.map(function (e) { return e[0]; })) : null];
        })();
    """.trimIndent()

    companion object {
        private const val TRIES = 35
        private const val SETTLED = 4
        private const val PATIENT = 12

        val CHANNELS = ClaudeListFinder("messages", "chan_")
        val SESSIONS = ClaudeListFinder("code", "session_")
    }
}
