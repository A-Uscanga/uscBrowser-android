package com.uscbrowser.app.feature.browser.presentation

import android.content.Intent
import android.graphics.Bitmap
import android.net.http.SslError
import android.webkit.SslErrorHandler
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.uscbrowser.app.feature.adblock.domain.AdBlockEngine
import java.io.ByteArrayInputStream

/**
 * Android counterpart of Form1's CoreWebView2.WebResourceRequested wiring: blocks sub-resource
 * requests matched by AdBlockEngine before they ever hit the network. Never blocks the main-frame
 * navigation itself — only WebResourceRequested-equivalent sub-resource loads, exactly like the
 * desktop engine.
 */
internal class BrowserWebViewClient(
    private val adBlockEngine: AdBlockEngine,
    private val isAdBlockEnabled: () -> Boolean,
    // Non-null only on WebView versions predating DOCUMENT_START_SCRIPT support — see
    // WebViewPool.registerStartScript for why the two injection paths are mutually exclusive.
    private val injectFallbackScript: (() -> String)? = null,
    private val topHost: () -> String = { "" },
    private val isPageExempt: () -> Boolean = { false },
    private val onMainFrameRequest: (url: String) -> Unit = {},
    private val onBlocked: () -> Unit = {},
    private val onSslError: (Boolean) -> Unit = {},
    private val onNavigationStateChanged: (
        newUrl: String?,
        newTitle: String?,
        isLoading: Boolean,
        canGoBack: Boolean,
        canGoForward: Boolean,
    ) -> Unit,
    private val onPageDone: (url: String?, title: String?) -> Unit = { _, _ -> },
) : WebViewClient() {

    // Counterpart of Form1.ShieldsOnNavigationStarting + ShieldsBlocks: a main-frame request sets the page's
    // host/exemption (never blocked itself); every other request is judged by the filter engine against that page.
    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        val url = request.url.toString()
        if (request.isForMainFrame) {
            onMainFrameRequest(url)
            return null
        }
        if (!isAdBlockEnabled() || isPageExempt()) return null
        val type = RequestTypes.of(request)
        return if (adBlockEngine.shouldBlock(url, topHost(), type)) {
            onBlocked()
            WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
        } else {
            null
        }
    }

    // Links to other apps (mailto:, tel:, intent:, market:, whatsapp:…) are handed to the OS.
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val scheme = request.url.scheme?.lowercase() ?: return false
        if (scheme == "http" || scheme == "https" || scheme == "about" || scheme == "file" || scheme == "data" || scheme == "blob" || scheme == "javascript") return false
        return runCatching {
            val intent = if (scheme == "intent") Intent.parseUri(request.url.toString(), Intent.URI_INTENT_SCHEME)
            else Intent(Intent.ACTION_VIEW, request.url)
            intent.addCategory(Intent.CATEGORY_BROWSABLE)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
            view.context.startActivity(intent)
            true
        }.getOrDefault(true)
    }

    // Certificate problems: refuse the load (no "continue anyway") and let the address bar show it.
    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        handler.cancel()
        onSslError(true)
    }

    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        onSslError(false)
        injectFallbackScript?.let { provider -> view.evaluateJavascript(provider(), null) }
        onNavigationStateChanged(url, null, true, view.canGoBack(), view.canGoForward())
    }

    override fun onPageFinished(view: WebView, url: String?) {
        super.onPageFinished(view, url)
        onNavigationStateChanged(url, view.title, false, view.canGoBack(), view.canGoForward())
        onPageDone(url, view.title)
    }
}
