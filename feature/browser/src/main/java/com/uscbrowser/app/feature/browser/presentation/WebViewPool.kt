package com.uscbrowser.app.feature.browser.presentation

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.uscbrowser.app.feature.browser.data.BrowsingDataRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.uscbrowser.app.feature.adblock.data.AdBlockScripts
import com.uscbrowser.app.feature.adblock.domain.AdBlockEngine
import com.uscbrowser.app.feature.browser.data.NowPlayingController
import com.uscbrowser.app.feature.browser.data.NowPlayingScript
import com.uscbrowser.app.feature.browser.data.VisibilitySpoofScript
import com.uscbrowser.app.feature.browser.domain.Tab
import com.uscbrowser.app.feature.visualizer.data.BarShaper
import com.uscbrowser.app.feature.visualizer.data.VisualizerScript
import com.uscbrowser.app.feature.visualizer.domain.AudioCaptureController
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns the actual android.webkit.WebView instances, keyed by tab id — the Android counterpart of
 * Form1's WrapExistingWebViewAsPane/BuildPaneHostAsync lazy-pane-creation. Kept out of the domain
 * layer entirely: Tab is a plain data class, this is the only place that touches the Android View
 * type. A WebView is created once per tab and reused across recompositions/tab switches so
 * navigating away and back never reloads the page.
 */
@Singleton
class WebViewPool @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val adBlockEngine: AdBlockEngine,
    private val captureController: AudioCaptureController,
    private val nowPlayingController: NowPlayingController,
    private val browsingData: BrowsingDataRepository,
) {
    /** Set by BrowserViewModel: window.open()/target=_blank popups become real tabs. */
    var onOpenInNewTab: ((url: String, incognito: Boolean) -> Unit)? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _fullscreenView = kotlinx.coroutines.flow.MutableStateFlow<android.view.View?>(null)
    val fullscreenView: kotlinx.coroutines.flow.StateFlow<android.view.View?> = _fullscreenView
    private var fullscreenCallback: WebChromeClient.CustomViewCallback? = null

    fun exitFullscreen() {
        _fullscreenView.value = null
        fullscreenCallback?.onCustomViewHidden()
        fullscreenCallback = null
    }

    // Host currently loaded per tab, readable from WebView's background request thread (where
    // webView.url must not be touched).
    private val hostByTab = ConcurrentHashMap<String, String>()
    private val pageExemptByTab = ConcurrentHashMap<String, Boolean>()
    private val pendingBlocked = ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger>()
    private val uiHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val webViews = mutableMapOf<String, WebView>()
    private val adBlockEnabledByTab = mutableMapOf<String, Boolean>()
    private val startScriptHandles = mutableMapOf<String, ScriptHandler>()

    // Computed once — WebView feature support doesn't change at runtime, only across a Play
    // System WebView update, which restarts the process anyway.
    private val supportsDocumentStartScript =
        WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)

    @SuppressLint("SetJavaScriptEnabled")
    fun getOrCreate(tab: Tab, onStateChanged: ((Tab) -> Tab) -> Unit): WebView {
        webViews[tab.id]?.let { return it }

        adBlockEnabledByTab[tab.id] = tab.adBlockEnabled

        val webView = BackgroundAwareWebView(appContext)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            if (!tab.userAgentOverride.isNullOrBlank()) userAgentString = tab.userAgentOverride
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            builtInZoomControls = true
            displayZoomControls = false
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        if (tab.isIncognito) {
            // Best-effort isolation: a real per-tab data directory needs setDataDirectorySuffix
            // called before any WebView exists in the process, which a lazily-pooled instance
            // can't do. Until incognito tabs get their own process (matching the desktop's
            // separate-process approach — see BtnNewIncognito_Click), reject cookies instead.
            webView.clearCache(true)
            webView.clearHistory()
            CookieManager.getInstance().setAcceptCookie(false)
        }

        webView.addJavascriptInterface(captureController.createJsBridge(webView), "UscBrowserVisualizerBridge")
        // The desktop-style media hook (NowPlayingScript) is polled by the controller; no JS bridge is needed.
        nowPlayingController.registerTab(tab.id, webView)

        webView.webViewClient = BrowserWebViewClient(
            adBlockEngine = adBlockEngine,
            // Tab switch AND per-site Shields (desktop SiteShieldsService) must both allow blocking.
            isAdBlockEnabled = {
                (adBlockEnabledByTab[tab.id] ?: true) && browsingData.isShieldsEnabled(hostByTab[tab.id])
            },
            topHost = { hostByTab[tab.id].orEmpty() },
            isPageExempt = { pageExemptByTab[tab.id] == true },
            // Like Form1.ShieldsOnNavigationStarting: the main-frame request fixes which page the following
            // sub-requests belong to (host for $third-party/$domain, and any @@...$document exemption).
            onMainFrameRequest = { url ->
                val host = BrowsingDataRepository.hostOf(url)
                hostByTab[tab.id] = host
                pageExemptByTab[tab.id] = adBlockEngine.isPageExempt(url, host)
            },
            // Called from WebView's request threads, dozens of times a second on ad-heavy pages: count atomically and
            // publish one batched state update per ~250 ms instead of recomposing the whole screen per blocked request.
            onBlocked = {
                val counter = pendingBlocked.getOrPut(tab.id) { java.util.concurrent.atomic.AtomicInteger() }
                if (counter.getAndIncrement() == 0) {
                    uiHandler.postDelayed({
                        val n = counter.getAndSet(0)
                        if (n > 0) onStateChanged { it.copy(blockedCount = it.blockedCount + n) }
                    }, 250)
                }
            },
            onSslError = { failed -> onStateChanged { it.copy(sslError = failed) } },
            onPageDone = { url, title ->
                captureController.onPageFinished(webView)
                if (!tab.isIncognito && url != null) scope.launch { browsingData.addHistory(title.orEmpty(), url) }
            },
            injectFallbackScript = if (supportsDocumentStartScript) {
                null
            } else {
                {
                    AdBlockScripts.bundledScript(adBlockEnabledByTab[tab.id] ?: true, browsingData.shieldsOff.value) +
                        "\n" + VisualizerScript.source(BarShaper.BAR_COUNT) +
                        "\n" + NowPlayingScript.SOURCE +
                        "\n" + VisibilitySpoofScript.SOURCE
                }
            },
            onNavigationStateChanged = { newUrl, newTitle, loading, backAvailable, forwardAvailable ->

                onStateChanged { current ->
                    current.copy(
                        // A new page started: its blocked-request counter starts from zero.
                        blockedCount = if (loading && newUrl != null && newUrl != current.url) 0 else current.blockedCount,
                        url = newUrl ?: current.url,
                        title = newTitle ?: current.title,
                        isLoading = loading,
                        canGoBack = backAvailable,
                        canGoForward = forwardAvailable,
                    )
                }
            },
        )
        webView.webChromeClient = object : WebChromeClient() {
            // HTML5 fullscreen (YouTube's ⛶ button): the page hands us a view to show over the whole screen.
            override fun onShowCustomView(view: android.view.View, callback: CustomViewCallback) {
                fullscreenCallback?.onCustomViewHidden()
                fullscreenCallback = callback
                _fullscreenView.value = view
            }

            // "Leave this page?" prompts: these WebViews have no window to show them in (application context), so the
            // default silently cancelled the navigation — a playing page then ignored the address bar, external links
            // and the shortcuts picked from the car. Every navigation here is already the user's choice: let it go.
            override fun onJsBeforeUnload(view: WebView, url: String?, message: String?, result: android.webkit.JsResult): Boolean {
                result.confirm()
                return true
            }

            override fun onHideCustomView() {
                _fullscreenView.value = null
                fullscreenCallback?.onCustomViewHidden()
                fullscreenCallback = null
            }

            override fun onProgressChanged(view: WebView, newProgress: Int) {
                // Progress ticks ~1% at a time: skip tiny steps (the bar is a thin line) but always land on 100.
                onStateChanged { if (newProgress < 100 && newProgress > it.loadProgress && newProgress - it.loadProgress < 5) it else it.copy(loadProgress = newProgress) }
            }

            // window.open()/target=_blank: a throwaway WebView captures the first URL and the
            // browser opens it as a proper tab (desktop commit "Open window.open popups as real windows").
            override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message): Boolean {
                val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                val popup = WebView(view.context)
                popup.webViewClient = object : WebViewClient() {
                    private var handled = false
                    private fun handle(url: String?) {
                        if (handled) return
                        handled = true
                        if (!url.isNullOrBlank() && url != "about:blank") onOpenInNewTab?.invoke(url, tab.isIncognito)
                        // Not popup.post: a view that was never attached to a window never runs it, and every popup
                        // leaked a live WebView.
                        uiHandler.post { popup.destroy() }
                    }
                    override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                        handle(request.url.toString()); return true
                    }
                    override fun onPageStarted(v: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                        handle(url); v.stopLoading()
                    }
                }
                transport.webView = popup
                resultMsg.sendToTarget()
                return true
            }
        }

        if (supportsDocumentStartScript) {
            registerStartScript(tab.id, webView, tab.adBlockEnabled)
            WebViewCompat.addDocumentStartJavaScript(webView, VisualizerScript.source(BarShaper.BAR_COUNT), setOf("*"))
            WebViewCompat.addDocumentStartJavaScript(webView, NowPlayingScript.SOURCE, setOf("*"))
            WebViewCompat.addDocumentStartJavaScript(webView, VisibilitySpoofScript.SOURCE, setOf("*"))
        }

        if (tab.url != Tab.ABOUT_BLANK) webView.loadUrl(tab.url)

        webViews[tab.id] = webView
        return webView
    }

    /** The tab is on screen now: take it out of battery-saving sleep. */
    fun onTabShown(tabId: String) = nowPlayingController.onTabShown(tabId)

    fun setAdBlockEnabled(tabId: String, enabled: Boolean) {
        adBlockEnabledByTab[tabId] = enabled
        val webView = webViews[tabId] ?: return
        if (supportsDocumentStartScript) registerStartScript(tabId, webView, enabled)
        webView.reload()
    }

    /** The per-site OFF list is baked into the script text (Form1.ShieldsGuard), so toggling a site re-registers it. */
    fun refreshShieldScripts() {
        if (!supportsDocumentStartScript) return
        webViews.forEach { (id, wv) -> registerStartScript(id, wv, adBlockEnabledByTab[id] ?: true) }
    }

    fun applyUserAgent(tabId: String, userAgent: String?) {
        val webView = webViews[tabId] ?: return
        webView.settings.userAgentString = userAgent ?: WebSettings.getDefaultUserAgent(appContext)
        webView.reload()
    }

    fun navigate(tabId: String, url: String) {
        webViews[tabId]?.loadUrl(url)
    }

    fun goBack(tabId: String) {
        webViews[tabId]?.takeIf { it.canGoBack() }?.goBack()
    }

    fun goForward(tabId: String) {
        webViews[tabId]?.takeIf { it.canGoForward() }?.goForward()
    }

    fun reload(tabId: String) {
        webViews[tabId]?.reload()
    }

    /** Clears the shared HTTP cache (all WebViews of the process share one) and saved form data. */
    fun clearCaches() {
        webViews.values.firstOrNull()?.clearCache(true)
        webViews.values.forEach { it.clearFormData() }
    }

    fun release(tabId: String) {
        hostByTab.remove(tabId)
        pageExemptByTab.remove(tabId)
        startScriptHandles.remove(tabId)?.remove()
        adBlockEnabledByTab.remove(tabId)
        nowPlayingController.releaseTab(tabId)
        webViews.remove(tabId)?.apply {
            (parent as? android.view.ViewGroup)?.removeView(this)
            stopLoading()
            destroy()
        }
    }

    // CoreWebView2.AddScriptToExecuteOnDocumentCreatedAsync returns a token you must remove
    // before re-registering with a new AdBlockEnabled value — ScriptHandler.remove() is the exact
    // same requirement here, so a toggle always removes the old handle first.
    private fun registerStartScript(tabId: String, webView: WebView, adBlockEnabled: Boolean) {
        startScriptHandles.remove(tabId)?.remove()
        startScriptHandles[tabId] = WebViewCompat.addDocumentStartJavaScript(
            webView,
            AdBlockScripts.bundledScript(adBlockEnabled, browsingData.shieldsOff.value),
            setOf("*"),
        )
    }
}
