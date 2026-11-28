package com.uscbrowser.app.feature.visualizer.domain

import android.webkit.WebView
import kotlinx.coroutines.flow.StateFlow

/**
 * Drives an audio-reactive spectrum straight from the page's own Web Audio graph — no
 * MediaProjection screen-share consent needed, since it only reads audio the page itself already
 * has access to via <video>/<audio> elements. The tradeoff: cross-origin media without permissive
 * CORS (YouTube, Netflix, Spotify Web...) yields silent analyser data by browser design, which
 * surfaces via captureError instead of leaving flat bars looking like a bug.
 */
interface AudioCaptureController {
    val isCapturing: StateFlow<Boolean>
    val frame: StateFlow<VisualizerFrame?>
    val captureError: StateFlow<String?>

    /**
     * Called by WebViewContainer whenever the on-screen WebView changes (tab switch, first
     * mount). Only the most recently reported WebView's frames are surfaced; the rest are
     * ignored even though every pooled WebView keeps its own bridge installed.
     */
    fun setActiveWebView(webView: WebView?)

    /** A page (re)loaded in [webView]: its JS state is fresh, so a running capture must be started again there. */
    fun onPageFinished(webView: WebView) {}

    fun start()
    fun stop()

    /** Nobody can see the bars while the app is in the background: pause the page-side loop, keeping [isCapturing]. */
    fun setAppForeground(foreground: Boolean)

    /**
     * One bridge object per WebView, bound as "UscBrowserVisualizerBridge" by WebViewPool — see
     * VisualizerScript for the JS side of this contract.
     */
    fun createJsBridge(webView: WebView): Any
}
