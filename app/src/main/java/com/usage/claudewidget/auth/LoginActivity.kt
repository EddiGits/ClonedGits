package com.usage.claudewidget.auth

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import com.usage.claudewidget.data.AuthState
import com.usage.claudewidget.data.Const
import com.usage.claudewidget.data.CookieHarvester
import com.usage.claudewidget.data.Storage
import com.usage.claudewidget.services.ApiCredit
import com.usage.claudewidget.services.ChatGptService
import com.usage.claudewidget.services.Services
import com.usage.claudewidget.widget.UsageWidget
import com.usage.claudewidget.work.RefreshScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * One-time interactive login. Loads claude.ai in a WebView; once a sessionKey cookie
 * appears, harvests cookies + the WebView's User-Agent, then finishes.
 * With [EXTRA_CHATGPT] it does the same on chatgpt.com, whose session stays in the
 * app's own WebView store; [ChatGptService] reads it from there.
 *
 * "Continue with Google" on claude.ai opens a popup and expects the answer back through
 * window.opener. Without popup support the popup replaces the sign-in page and ends blank,
 * so popups get a WebView of their own, stacked over the page that opened them.
 */
class LoginActivity : Activity() {

    private lateinit var pages: FrameLayout
    private lateinit var address: TextView
    private lateinit var progress: ProgressBar
    private lateinit var problemPanel: LinearLayout
    private lateinit var problemText: TextView

    /** The sign-in page first, then any popups; the last one is on top. */
    private val webViews = mutableListOf<WebView>()
    private var lastScriptError: String? = null

    private val storage by lazy { Storage.get(this) }
    private var captured = false
    private val chatGpt by lazy { intent.getBooleanExtra(EXTRA_CHATGPT, false) }
    private val credit by lazy { intent.getStringExtra(EXTRA_SERVICE)?.let(Services::byId) as? ApiCredit }
    private val loginUrl get() = when {
        credit != null -> credit!!.usageUrl
        chatGpt -> ChatGptService.LOGIN_URL
        else -> Const.LOGIN_URL
    }

    private val handler = Handler(Looper.getMainLooper())

    // The cookie can arrive without a page load, so page events alone would miss it.
    private val poll = object : Runnable {
        override fun run() {
            checkSignedIn()
            if (!captured) handler.postDelayed(this, POLL_MS)
        }
    }
    private val blankCheck = Runnable { checkBlank() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CookieManager.getInstance().setAcceptCookie(true)
        forgetRefusedSession()
        buildScreen()
        openFirstPage()
        handler.postDelayed(poll, POLL_MS)
    }

    /** A session the service already refused would otherwise count as a fresh sign-in. */
    private fun forgetRefusedSession() {
        if (credit != null) return
        if (chatGpt) {
            if (storage.serviceNeedsAuth(ChatGptService.id)) ChatGptService.clearCookies()
        } else if (storage.authState == AuthState.NEEDS_LOGIN) {
            CookieManager.getInstance().apply {
                listOf("", "; Domain=.claude.ai").forEach { domain ->
                    setCookie(Const.BASE, "${Const.COOKIE_SESSION}=; Max-Age=0; Path=/; Secure$domain")
                }
                flush()
            }
        }
    }

    // ---- screen ----

    private fun buildScreen() {
        val pad = (12 * resources.displayMetrics.density).toInt()

        address = TextView(this).apply { maxLines = 1; setTextColor(Color.DKGRAY) }
        val reload = Button(this).apply {
            text = "Start again"
            setOnClickListener { openFirstPage() }
        }
        val bar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(pad, 0, 0, 0)
            addView(address, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(reload)
            if (credit != null) addView(Button(this@LoginActivity).apply {
                text = "Done"
                setOnClickListener { finishCredit() }
            })
        }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }

        problemText = TextView(this).apply { setTextColor(Color.BLACK); setTextIsSelectable(true) }
        problemPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(255, 243, 214))
            setPadding(pad, pad, pad, pad)
            visibility = View.GONE
            addView(problemText)
            addView(Button(this@LoginActivity).apply {
                text = "Try again"
                setOnClickListener { openFirstPage() }
            })
        }

        pages = FrameLayout(this)
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            fitsSystemWindows = true // keeps the bar and the page clear of the system bars and keyboard
            addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(progress, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(problemPanel, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(pages, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        })
    }

    private fun openFirstPage() {
        while (webViews.isNotEmpty()) closePage(webViews.last())
        hideProblem()
        val page = newPage()
        // Persist the exact UA so cf_clearance stays valid for headless fetches.
        storage.userAgent = page.settings.userAgentString
        page.loadUrl(loginUrl)
    }

    private fun closePage(page: WebView) {
        webViews.remove(page)
        pages.removeView(page)
        page.stopLoading()
        page.destroy()
        webViews.lastOrNull()?.let { showAddress(it.url) }
    }

    private fun showAddress(url: String?) {
        // Host only: sign-in addresses can carry one-time codes.
        address.text = url?.let { Uri.parse(it).host }.orEmpty()
    }

    private fun showProblem(what: String) {
        val top = webViews.lastOrNull()
        val where = top?.url?.let { Uri.parse(it) }?.let { "${it.host ?: it.scheme}${it.path.orEmpty()}" }
        problemText.text = buildString {
            append(what)
            append("\n\nIf it happens again, choose email instead of Google on the sign-in page.")
            append("\n\nDetails: ").append(where ?: "no page")
            if (webViews.size > 1) append(", popup")
            WebView.getCurrentWebViewPackage()?.let { append(", WebView ").append(it.versionName) }
            lastScriptError?.let { append("\n").append(it) }
        }
        problemPanel.visibility = View.VISIBLE
        progress.visibility = View.INVISIBLE
    }

    private fun hideProblem() {
        problemPanel.visibility = View.GONE
        lastScriptError = null
    }

    // ---- pages ----

    @SuppressLint("SetJavaScriptEnabled")
    private fun newPage(): WebView {
        val page = WebView(this)
        CookieManager.getInstance().setAcceptThirdPartyCookies(page, true)
        page.settings.javaScriptEnabled = true
        page.settings.domStorageEnabled = true
        page.settings.javaScriptCanOpenWindowsAutomatically = true
        page.settings.setSupportMultipleWindows(true)
        page.webViewClient = Client()
        page.webChromeClient = Chrome()
        webViews.add(page)
        pages.addView(page, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        scheduleBlankCheck()
        return page
    }

    private inner class Client : WebViewClient() {
        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            if (view === webViews.lastOrNull()) showAddress(url)
            hideProblem()
            scheduleBlankCheck()
        }

        override fun onPageFinished(view: WebView, url: String) {
            checkSignedIn()
            scheduleBlankCheck()
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            checkSignedIn()
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) {
                handler.removeCallbacks(blankCheck)
                showProblem("The page didn't load: ${error.description}.")
            }
        }

        // Unhandled, a crash of the page would take the whole app down with it.
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            handler.removeCallbacks(blankCheck)
            closePage(view)
            showProblem("The page crashed.")
            return true
        }
    }

    private inner class Chrome : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            if (view !== webViews.lastOrNull()) return
            progress.progress = newProgress
            progress.visibility = if (newProgress < 100) View.VISIBLE else View.INVISIBLE
        }

        override fun onCreateWindow(
            view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message,
        ): Boolean {
            val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
            transport.webView = newPage()
            resultMsg.sendToTarget()
            return true
        }

        override fun onCloseWindow(window: WebView) {
            if (window !== webViews.firstOrNull() && window in webViews) closePage(window)
            checkSignedIn()
        }

        override fun onConsoleMessage(message: ConsoleMessage): Boolean {
            if (message.messageLevel() == ConsoleMessage.MessageLevel.ERROR &&
                message.message().startsWith("Uncaught")
            ) {
                lastScriptError = message.message().take(160)
            }
            return true // keep page output out of the phone's log
        }
    }

    private fun scheduleBlankCheck() {
        handler.removeCallbacks(blankCheck)
        handler.postDelayed(blankCheck, BLANK_MS)
    }

    /** Says so when the page on top shows nothing at all, rather than leave a white screen. */
    private fun checkBlank() {
        val page = webViews.lastOrNull() ?: return
        if (captured) return
        page.evaluateJavascript(SOMETHING_VISIBLE) { answer ->
            if (page === webViews.lastOrNull() && !captured && answer == "false") {
                showProblem("The sign-in page stayed empty.")
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val top = webViews.lastOrNull()
        when {
            webViews.size > 1 && top != null -> closePage(top)
            top?.canGoBack() == true -> top.goBack()
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    // ---- result ----

    private fun checkSignedIn() {
        when {
            // Nothing on these pages tells a finished sign-in for sure, so the user says so.
            credit != null -> Unit
            chatGpt -> finishIfChatGptSignedIn()
            else -> tryCapture()
        }
    }

    private fun finishCredit() {
        captured = true
        CookieManager.getInstance().flush()
        credit?.setConnected(storage)
        setResult(Activity.RESULT_OK)
        finish()
    }

    private fun finishIfChatGptSignedIn() {
        if (captured || !ChatGptService.hasSessionCookie()) return
        captured = true
        CookieManager.getInstance().flush()
        setResult(Activity.RESULT_OK)
        finish()
    }

    private fun tryCapture() {
        if (captured) return
        val cookies = CookieManager.getInstance().getCookie(Const.BASE) ?: return
        val session = cookies.split(';').map { it.trim() }
            .firstOrNull { it.startsWith("${Const.COOKIE_SESSION}=") }
            ?.substringAfter('=')
        if (session.isNullOrBlank()) return

        captured = true
        CookieManager.getInstance().flush()
        CookieHarvester.harvest(storage)
        storage.authState = AuthState.OK

        // Discover org + first snapshot, then schedule periodic refresh.
        CoroutineScope(Dispatchers.Main).launch {
            RefreshScheduler.ensurePeriodic(this@LoginActivity)
            RefreshScheduler.refreshNow(this@LoginActivity)
            UsageWidget.updateAll(this@LoginActivity)
            Toast.makeText(this@LoginActivity, "Signed in", Toast.LENGTH_SHORT).show()
            setResult(Activity.RESULT_OK)
            finish()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        while (webViews.isNotEmpty()) closePage(webViews.last())
        super.onDestroy()
    }

    companion object {
        const val EXTRA_CHATGPT = "chatgpt"
        /** Id of an [ApiCredit]: opens its billing page, and the user presses Done once it shows. */
        const val EXTRA_SERVICE = "service"
        private const val POLL_MS = 1_000L
        private const val BLANK_MS = 12_000L
        private const val SOMETHING_VISIBLE =
            "(function(){var b=document.body;if(!b)return false;" +
                "if((b.innerText||'').trim().length>0)return true;" +
                "return Array.prototype.some.call(" +
                "b.querySelectorAll('input,button,img,svg,canvas,iframe')," +
                "function(e){var r=e.getBoundingClientRect();return r.width>8&&r.height>8;});})()"
    }
}
