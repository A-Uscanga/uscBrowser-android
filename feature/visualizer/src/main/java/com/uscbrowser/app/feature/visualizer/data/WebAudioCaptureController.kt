package com.uscbrowser.app.feature.visualizer.data

import android.webkit.JavascriptInterface
import android.webkit.WebView
import com.uscbrowser.app.feature.visualizer.domain.AudioCaptureController
import com.uscbrowser.app.feature.visualizer.domain.VisualizerFrame
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WebAudioCaptureController @Inject constructor() : AudioCaptureController {

    private val _isCapturing = MutableStateFlow(false)
    override val isCapturing: StateFlow<Boolean> = _isCapturing

    private val _frame = MutableStateFlow<VisualizerFrame?>(null)
    override val frame: StateFlow<VisualizerFrame?> = _frame

    private val _captureError = MutableStateFlow<String?>(null)
    override val captureError: StateFlow<String?> = _captureError

    private val barShaper = BarShaper()
    private var activeWebView: WebView? = null
    private var appInForeground = true

    override fun setActiveWebView(webView: WebView?) {
        if (activeWebView === webView) return
        if (_isCapturing.value) activeWebView?.evaluateJavascript(VisualizerScript.STOP_CALL, null)
        activeWebView = webView
        barShaper.reset()
        _frame.value = null
        _captureError.value = null
        startPageLoop()
    }

    override fun onPageFinished(webView: WebView) {
        if (webView === activeWebView) startPageLoop()
    }

    override fun start() {
        _isCapturing.value = true
        _captureError.value = null
        startPageLoop()
    }

    override fun setAppForeground(foreground: Boolean) {
        if (appInForeground == foreground) return
        appInForeground = foreground
        if (foreground) startPageLoop()
        else if (_isCapturing.value) activeWebView?.evaluateJavascript(VisualizerScript.STOP_CALL, null)
    }

    private fun startPageLoop() {
        if (_isCapturing.value && appInForeground) activeWebView?.evaluateJavascript(VisualizerScript.START_CALL, null)
    }

    override fun stop() {
        _isCapturing.value = false
        activeWebView?.evaluateJavascript(VisualizerScript.STOP_CALL, null)
        _frame.value = null
    }

    override fun createJsBridge(webView: WebView): Any = object {
        @JavascriptInterface
        fun onFrame(csv: String) {
            if (activeWebView !== webView || !_isCapturing.value) return
            val raw = csv.split(',').let { parts ->
                FloatArray(parts.size) { i -> parts[i].toFloatOrNull() ?: 0f }
            }
            _captureError.value = null
            _frame.value = barShaper.shape(raw)
        }

        @JavascriptInterface
        fun onIdle() {
            if (activeWebView !== webView || !_isCapturing.value) return
            _captureError.value = null
            _frame.value = barShaper.shape(FloatArray(BarShaper.BAR_COUNT))
        }

        @JavascriptInterface
        fun onBlocked() {
            if (activeWebView !== webView || !_isCapturing.value) return
            _captureError.value = "Este sitio no permite analizar su audio (restricción de origen cruzado)"
        }
    }
}
